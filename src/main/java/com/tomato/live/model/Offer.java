package com.tomato.live.model;

import java.time.Instant;

public class Offer {
    public enum Status { PENDING, ACCEPTED, EXPIRED, CANCELLED }

    private String offerId;
    private String orderId;
    private String riderId;
    private Status status = Status.PENDING;
    private Instant createdAt = Instant.now();
    private Instant expiresAt;

    public Offer(String offerId, String orderId, String riderId, Instant expiresAt) {
        this.offerId = offerId;
        this.orderId = orderId;
        this.riderId = riderId;
        this.expiresAt = expiresAt;
    }

    public String getOfferId() { return offerId; }
    public String getOrderId() { return orderId; }
    public String getRiderId() { return riderId; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public Instant getExpiresAt() { return expiresAt; }

    public boolean isExpired() {
        return Instant.now().isAfter(expiresAt);
    }
}