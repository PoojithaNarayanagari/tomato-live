package com.tomato.live.repository;

import com.tomato.live.model.Offer;
import com.tomato.live.model.Order;
import com.tomato.live.model.Rider;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;

@Component
public class InMemoryStore {
    public record User(String id, String role, String passwordHash) {}
    /** email -> account */
    public final Map<String, User> users = new ConcurrentHashMap<>();
    public final Map<String, Order> orders = new ConcurrentHashMap<>();
    public final Map<String, Rider> riders = new ConcurrentHashMap<>();
    public final Map<String, String> idempotencyOrder = new ConcurrentHashMap<>();
    public final Map<String, Offer> offers = new ConcurrentHashMap<>();
    /** restaurantId -> {lat, lng} */
    public final Map<String, double[]> restaurants = new ConcurrentHashMap<>();
}