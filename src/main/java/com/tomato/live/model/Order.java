package com.tomato.live.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class Order {
    private String id;
    private String customerId;
    private String restaurantId;
    private String riderId;          // assigned rider, null until accepted
    private OrderStatus status;
    private BigDecimal total;
    private double deliveryLat;
    private double deliveryLng;
    private double pickupLat;
    private double pickupLng;
    private boolean paid;
    private final java.util.Set<String> triedRiders = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    // history for delay classification (M7)
    private final List<StatusChange> history = new CopyOnWriteArrayList<>();

    public static class StatusChange {
        public OrderStatus status;
        public Instant at;
        public StatusChange(OrderStatus s, Instant t) { this.status = s; this.at = t; }
    }

    public void addHistory(OrderStatus s) {
        history.add(new StatusChange(s, Instant.now()));
        this.updatedAt = Instant.now();
    }

    // getters and setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getCustomerId() { return customerId; }
    public void setCustomerId(String customerId) { this.customerId = customerId; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getRiderId() { return riderId; }
    public void setRiderId(String riderId) { this.riderId = riderId; }
    public OrderStatus getStatus() { return status; }
    public void setStatus(OrderStatus status) { this.status = status; }
    public BigDecimal getTotal() { return total; }
    public void setTotal(BigDecimal total) { this.total = total; }
    public double getDeliveryLat() { return deliveryLat; }
    public void setDeliveryLat(double deliveryLat) { this.deliveryLat = deliveryLat; }
    public double getDeliveryLng() { return deliveryLng; }
    public void setDeliveryLng(double deliveryLng) { this.deliveryLng = deliveryLng; }
    public double getPickupLat() { return pickupLat; }
    public double getPickupLng() { return pickupLng; }
    public void setPickup(double lat, double lng) { this.pickupLat = lat; this.pickupLng = lng; }
    public boolean isPaid() { return paid; }
    public void setPaid(boolean paid) { this.paid = paid; }
    public java.util.Set<String> getTriedRiders() { return triedRiders; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<StatusChange> getHistory() { return history; }
}