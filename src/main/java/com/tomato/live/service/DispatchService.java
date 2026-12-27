package com.tomato.live.service;

import com.tomato.live.model.Offer;
import com.tomato.live.model.Order;
import com.tomato.live.model.OrderStatus;
import com.tomato.live.model.Rider;
import com.tomato.live.repository.InMemoryStore;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Async dispatch worker. Jobs queue on a single-threaded executor, never on the HTTP thread.
 * All assignment state changes happen inside synchronized (store), so one application
 * instance can never double-assign an order or exceed a rider's capacity.
 */
@Service
public class DispatchService {

    private static final double RADIUS_KM = 5.0;
    private static final int OFFER_TIMEOUT_SECONDS = 30;
    private static final int RETRY_SECONDS = 3;

    private final InMemoryStore store;
    private final RiderLocationService locationService;
    private final TrackingService trackingService;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();

    public DispatchService(InMemoryStore store, RiderLocationService locationService,
                           TrackingService trackingService) {
        this.store = store;
        this.locationService = locationService;
        this.trackingService = trackingService;
    }

    public void enqueueDispatch(String orderId) {
        worker.execute(() -> run(orderId));
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    private void run(String orderId) {
        try {
            dispatchOrder(orderId);
        } catch (Exception e) {
            e.printStackTrace();
            retry(orderId);
        }
    }

    private void retry(String orderId) {
        worker.schedule(() -> run(orderId), RETRY_SECONDS, TimeUnit.SECONDS);
    }

    private void dispatchOrder(String orderId) {
        Order order = store.orders.get(orderId);
        if (order == null || !needsRider(order)) return;

        // Redis calls stay outside the lock
        List<String> nearby = locationService
                .findNearest(order.getPickupLat(), order.getPickupLng(), RADIUS_KM, 200)
                .stream()
                .map(RiderLocationService.RiderDistance::riderId)
                .filter(locationService::isOnline)
                .toList();

        synchronized (store) {
            if (!needsRider(order) || hasLiveOffer(orderId)) return;

            for (String riderId : nearby) {
                Rider rider = store.riders.get(riderId);
                if (rider == null || order.getTriedRiders().contains(riderId)) continue;
                if (rider.getActiveOrders() + pendingOffers(riderId) >= rider.getCapacity()) continue;

                String offerId = UUID.randomUUID().toString();
                store.offers.put(offerId, new Offer(offerId, orderId, riderId,
                        Instant.now().plusSeconds(OFFER_TIMEOUT_SECONDS)));
                order.getTriedRiders().add(riderId);
                worker.schedule(() -> expire(offerId), OFFER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return;
            }
            // Nobody free: start the list again shortly
            order.getTriedRiders().clear();
        }
        retry(orderId);
    }

    private boolean needsRider(Order o) {
        return o.getStatus() == OrderStatus.READY && o.getRiderId() == null;
    }

    private boolean hasLiveOffer(String orderId) {
        return store.offers.values().stream().anyMatch(o -> o.getOrderId().equals(orderId)
                && o.getStatus() == Offer.Status.PENDING && !o.isExpired());
    }

    private long pendingOffers(String riderId) {
        return store.offers.values().stream().filter(o -> o.getRiderId().equals(riderId)
                && o.getStatus() == Offer.Status.PENDING && !o.isExpired()).count();
    }

    private void expire(String offerId) {
        String orderId;
        synchronized (store) {
            Offer offer = store.offers.get(offerId);
            if (offer == null || offer.getStatus() != Offer.Status.PENDING) return;
            offer.setStatus(Offer.Status.EXPIRED);
            orderId = offer.getOrderId();
        }
        run(orderId);
    }

    public List<Map<String, String>> pendingFor(String riderId) {
        synchronized (store) {
            return store.offers.values().stream()
                    .filter(o -> o.getRiderId().equals(riderId)
                            && o.getStatus() == Offer.Status.PENDING && !o.isExpired())
                    .map(o -> Map.of("offer_id", o.getOfferId(), "order_id", o.getOrderId()))
                    .toList();
        }
    }

    /** Atomic accept. Returns false for late, foreign, taken or over-capacity offers. */
    public boolean acceptOffer(String riderId, String offerId) {
        Order order;
        synchronized (store) {
            Offer offer = store.offers.get(offerId);
            if (offer == null || !offer.getRiderId().equals(riderId)) return false;
            if (offer.getStatus() != Offer.Status.PENDING || offer.isExpired()) return false;

            order = store.orders.get(offer.getOrderId());
            Rider rider = store.riders.get(riderId);
            if (order == null || !needsRider(order)) return false;
            if (rider == null || !rider.hasCapacity()) return false;

            offer.setStatus(Offer.Status.ACCEPTED);
            order.setRiderId(riderId);
            rider.setActiveOrders(rider.getActiveOrders() + 1);
        }
        trackingService.publishStatus(order);
        return true;
    }
}
