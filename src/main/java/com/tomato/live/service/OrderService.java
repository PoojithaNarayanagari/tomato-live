package com.tomato.live.service;

import com.tomato.live.exception.ApiException;
import com.tomato.live.model.Order;
import com.tomato.live.model.OrderStatus;
import com.tomato.live.model.Rider;
import com.tomato.live.repository.InMemoryStore;
import com.tomato.live.security.Access;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class OrderService {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.of(
            OrderStatus.PLACED, Set.of(OrderStatus.ACCEPTED, OrderStatus.CANCELLED),
            OrderStatus.ACCEPTED, Set.of(OrderStatus.READY, OrderStatus.CANCELLED),
            OrderStatus.READY, Set.of(OrderStatus.PICKED_UP),
            OrderStatus.PICKED_UP, Set.of(OrderStatus.DELIVERED)
    );

    private final InMemoryStore store;
    private final DispatchService dispatchService;
    private final TrackingService trackingService;

    public OrderService(InMemoryStore store, DispatchService dispatchService,
                        TrackingService trackingService) {
        this.store = store;
        this.dispatchService = dispatchService;
        this.trackingService = trackingService;
    }

    public Order create(String idempotencyKey, BigDecimal total, String customerId,
                        String restaurantId, Double lat, Double lng) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED",
                    "Idempotency-Key header is required");
        }
        String scopedKey = customerId + ":" + idempotencyKey;

        synchronized (store) {
            String existingId = store.idempotencyOrder.get(scopedKey);
            if (existingId != null) {
                Order existing = store.orders.get(existingId);
                if (existing.getTotal().compareTo(total) != 0
                        || !existing.getRestaurantId().equals(restaurantId)) {
                    throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                            "Key was already used for a different order");
                }
                return existing;
            }

            double[] pickup = store.restaurants.get(restaurantId);
            if (pickup == null) {
                if (lat == null || lng == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                            "Unknown restaurant location: send lat and lng");
                }
                pickup = new double[] { lat, lng };
            }

            Order o = new Order();
            o.setId(UUID.randomUUID().toString());
            o.setCustomerId(customerId);
            o.setRestaurantId(restaurantId);
            o.setTotal(total);
            o.setPickup(pickup[0], pickup[1]);
            o.setDeliveryLat(lat != null ? lat : pickup[0]);
            o.setDeliveryLng(lng != null ? lng : pickup[1]);
            o.setStatus(OrderStatus.PLACED);
            o.addHistory(OrderStatus.PLACED);

            store.orders.put(o.getId(), o);
            store.idempotencyOrder.put(scopedKey, o.getId());
            return o;
        }
    }

    public Order transition(String orderId, OrderStatus next, Authentication auth) {
        Order o;
        synchronized (store) {
            o = get(orderId);
            authorize(o, next, auth);

            if (!ALLOWED.getOrDefault(o.getStatus(), Set.of()).contains(next)) {
                throw new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION",
                        "Cannot transition " + o.getStatus() + " -> " + next);
            }
            if (next == OrderStatus.ACCEPTED && !o.isPaid()) {
                throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_REQUIRED",
                        "Payment has not succeeded yet");
            }
            if (next == OrderStatus.PICKED_UP && o.getRiderId() == null) {
                throw new ApiException(HttpStatus.CONFLICT, "NO_RIDER", "No rider assigned yet");
            }

            o.setStatus(next);
            o.addHistory(next);

            if (next == OrderStatus.DELIVERED) {
                Rider rider = store.riders.get(o.getRiderId());
                if (rider != null) rider.setActiveOrders(Math.max(0, rider.getActiveOrders() - 1));
            }
        }
        if (next == OrderStatus.READY) dispatchService.enqueueDispatch(orderId);
        trackingService.publishStatus(o);
        return o;
    }

    private void authorize(Order o, OrderStatus next, Authentication auth) {
        boolean admin = Access.is(auth, "ADMIN");
        boolean restaurant = Access.is(auth, "RESTAURANT") && auth.getName().equals(o.getRestaurantId());
        boolean rider = Access.is(auth, "RIDER") && auth.getName().equals(o.getRiderId());
        boolean customer = Access.is(auth, "CUSTOMER") && auth.getName().equals(o.getCustomerId());

        boolean allowed = switch (next) {
            case ACCEPTED, READY -> admin || restaurant;
            case PICKED_UP, DELIVERED -> admin || rider;
            case CANCELLED -> admin || restaurant || customer;
            case PLACED -> admin;
        };
        Access.require(allowed);
    }

    public Order get(String orderId) {
        Order o = store.orders.get(orderId);
        if (o == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found");
        }
        return o;
    }
}
