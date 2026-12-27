package com.tomato.live.service;

import java.util.HashMap;
import com.tomato.live.model.OrderStatus;
import com.tomato.live.model.Order;
import com.tomato.live.repository.InMemoryStore;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class TrackingService {

    private static final double AVG_SPEED_MPS = 8.0; // ~28.8 km/h

    private final InMemoryStore store;
    private final RiderLocationService locationService;
    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public TrackingService(InMemoryStore store, RiderLocationService locationService) {
        this.store = store;
        this.locationService = locationService;
    }

    public SseEmitter subscribe(String orderId) {
        SseEmitter emitter = new SseEmitter(0L); // no timeout
        emitters.computeIfAbsent(orderId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        emitter.onCompletion(() -> remove(orderId, emitter));
        emitter.onTimeout(() -> remove(orderId, emitter));
        emitter.onError(e -> remove(orderId, emitter));

        // Send initial snapshot immediately
        try {
            Order o = store.orders.get(orderId);
            if (o != null) {
                emitter.send(SseEmitter.event().name("status").data(statusData(o)));
            }
        } catch (IOException | IllegalStateException ignored) {}

        return emitter;
    }

    private void remove(String orderId, SseEmitter emitter) {
        List<SseEmitter> list = emitters.get(orderId);
        if (list != null) list.remove(emitter);
    }

    /** Push an event to all subscribers of an order. */
    public void publish(String orderId, String eventName, Object data) {
        List<SseEmitter> list = emitters.get(orderId);
        if (list == null) return;
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(data));
            } catch (IOException | IllegalStateException e) {
                remove(orderId, emitter);
            }
        }
    }

    public void publishStatus(Order o) {
        publish(o.getId(), "status", statusData(o));
    }

    private Map<String, Object> statusData(Order o) {
        Map<String, Object> data = new HashMap<>();
        data.put("orderId", o.getId());
        data.put("status", o.getStatus().name());
        data.put("riderId", o.getRiderId() == null ? "" : o.getRiderId());
        Long eta = currentEtaSeconds(o);
        if (eta != null) data.put("etaSeconds", eta);
        return data;
    }

    /** Null until a rider with a known position is assigned, and after the order ends. */
    public Long currentEtaSeconds(Order o) {
        if (o.getRiderId() == null || o.getStatus() == OrderStatus.DELIVERED
                || o.getStatus() == OrderStatus.CANCELLED) return null;
        var rider = store.riders.get(o.getRiderId());
        if (rider == null || rider.getLat() == null) return null;
        return etaSeconds(o, rider.getLat(), rider.getLng());
    }

    /** Called when rider pings location. Pushes location + ETA to order subscribers. */
    public void onRiderLocation(String riderId, double lat, double lng) {
        for (Order o : store.orders.values()) {
            if (riderId.equals(o.getRiderId()) && o.getStatus() != OrderStatus.DELIVERED
                    && o.getStatus() != OrderStatus.CANCELLED) {
                publish(o.getId(), "rider_location", Map.of(
                        "riderId", riderId,
                        "lat", lat,
                        "lng", lng,
                        "etaSeconds", etaSeconds(o, lat, lng),
                        "status", o.getStatus().name()
                ));
            }
        }
    }

    /** Before pickup the route goes via the restaurant. */
    public long etaSeconds(Order o, double lat, double lng) {
        double km = o.getStatus() == OrderStatus.PICKED_UP
                ? haversine(lat, lng, o.getDeliveryLat(), o.getDeliveryLng())
                : haversine(lat, lng, o.getPickupLat(), o.getPickupLng())
                    + haversine(o.getPickupLat(), o.getPickupLng(), o.getDeliveryLat(), o.getDeliveryLng());
        return Math.round(km * 1000 / AVG_SPEED_MPS);
    }

    public static double haversine(double lat1, double lng1, double lat2, double lng2) {
        double R = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}