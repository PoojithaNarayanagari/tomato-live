package com.tomato.live.service;

import com.tomato.live.security.Access;
import org.springframework.security.core.Authentication;
import com.tomato.live.model.Order;
import com.tomato.live.model.OrderStatus;
import com.tomato.live.repository.InMemoryStore;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class SupportService {

    private final InMemoryStore store;
    private final TrackingService trackingService;

    public SupportService(InMemoryStore store, TrackingService trackingService) {
        this.store = store;
        this.trackingService = trackingService;
    }

    public Map<String, Object> ask(String question, String orderId, Authentication auth) {
        // If no orderId given, try to find one in the question or use the most recent
        if (orderId == null || orderId.isBlank()) {
            orderId = extractOrderId(question);
        }
        if (orderId == null || orderId.isBlank()) {
            // fallback: most recent order
            orderId = store.orders.values().stream()
                    .filter(x -> Access.canView(auth, x))
                    .max(Comparator.comparing(Order::getCreatedAt))
                    .map(Order::getId).orElse(null);
        }
        if (orderId == null || !store.orders.containsKey(orderId)
                || !Access.canView(auth, store.orders.get(orderId))) {
            return Map.of(
                    "answer", "I cannot find that order in the system.",
                    "grounded", false
            );
        }

        Order o = store.orders.get(orderId);
        StringBuilder sb = new StringBuilder();
        sb.append("Order ").append(o.getId()).append(" is currently ").append(o.getStatus()).append(". ");

        boolean finished = o.getStatus() == OrderStatus.DELIVERED || o.getStatus() == OrderStatus.CANCELLED;
        if (finished) {
            return Map.of("answer", sb.toString().trim(), "grounded", true,
                    "order_id", o.getId(), "status", o.getStatus().name());
        }

        if (o.getRiderId() != null) {
            sb.append("Rider ").append(o.getRiderId()).append(" is assigned. ");
            var rider = store.riders.get(o.getRiderId());
            if (rider != null && rider.getLat() != null && o.getStatus() != OrderStatus.DELIVERED) {
                long minutes = Math.max(1, Math.round(
                        trackingService.etaSeconds(o, rider.getLat(), rider.getLng()) / 60.0));
                sb.append("Estimated arrival in about ").append(minutes).append(" min. ");
            }
        } else {
            sb.append("No rider assigned yet. ");
        }

        // Delay reasons
        List<String> reasons = classifyDelayReasons(o);
        if (!reasons.isEmpty()) {
            sb.append("Possible delay reason: ").append(String.join(", ", reasons)).append(". ");
        } else {
            sb.append("The order data shows no delay at this stage. ");
        }

        return Map.of(
                "answer", sb.toString().trim(),
                "grounded", true,
                "order_id", o.getId(),
                "status", o.getStatus().name()
        );
    }

    private String extractOrderId(String question) {
        if (question == null) return null;
        // Match UUID-like or order-xxx patterns
        var m = java.util.regex.Pattern.compile("([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}|order-[a-zA-Z0-9-]+)")
                .matcher(question);
        if (m.find()) return m.group(1);
        return null;
    }

    /** Each reason is timed from when the order entered its current state. */
    public List<String> classifyDelayReasons(Order o) {
        List<String> reasons = new ArrayList<>();
        long minutes = Duration.between(o.getUpdatedAt(), Instant.now()).toMinutes();
        switch (o.getStatus()) {
            case PLACED -> {
                if (minutes >= 5) reasons.add(o.isPaid() ? "order_not_accepted_by_restaurant" : "payment_pending");
            }
            case ACCEPTED -> {
                if (minutes >= 15) reasons.add("restaurant_preparation_slow");
            }
            case READY -> {
                if (o.getRiderId() == null && minutes >= 2) reasons.add("no_rider_available");
                else if (o.getRiderId() != null && minutes >= 10) reasons.add("rider_slow_to_pick_up");
            }
            case PICKED_UP -> {
                if (minutes >= 30) reasons.add("rider_taking_too_long");
            }
            default -> { }
        }
        return reasons;
    }
}
