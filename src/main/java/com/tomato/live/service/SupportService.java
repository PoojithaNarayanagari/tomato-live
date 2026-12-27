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

    public List<String> classifyDelayReasons(Order o) {
        List<String> reasons = new ArrayList<>();
        if (o.getStatus() == OrderStatus.PLACED && Duration.between(o.getCreatedAt(), Instant.now()).toMinutes() > 5) {
            reasons.add("order_not_accepted_by_restaurant");
        }
        if (o.getStatus() == OrderStatus.ACCEPTED && Duration.between(o.getCreatedAt(), Instant.now()).toMinutes() > 10) {
            reasons.add("restaurant_preparation_slow");
        }
        if (o.getStatus() == OrderStatus.READY && o.getRiderId() == null
                && Duration.between(o.getCreatedAt(), Instant.now()).toMinutes() > 5) {
            reasons.add("no_rider_available");
        }
        if (o.getStatus() == OrderStatus.PICKED_UP
                && Duration.between(o.getCreatedAt(), Instant.now()).toMinutes() > 30) {
            reasons.add("rider_taking_too_long");
        }
        return reasons;
    }
}