package com.tomato.live.model;

public class Rider {
    private String id;
    private String token;
    private int capacity;
    private int activeOrders = 0;   // how many orders currently assigned
    private boolean online = true;

    private volatile long lastSeenMillis;
    private volatile Double lat;
    private volatile Double lng;

    public Double getLat() { return lat; }
    public Double getLng() { return lng; }
    public void setLocation(double lat, double lng) {
        this.lat = lat;
        this.lng = lng;
        this.lastSeenMillis = System.currentTimeMillis();
    }
    public boolean seenWithin(long millis) { return System.currentTimeMillis() - lastSeenMillis < millis; }

    public Rider() {}
    public Rider(String id, String token, int capacity) {
        this.id = id;
        this.token = token;
        this.capacity = capacity;
    }

    public boolean hasCapacity() {
        return activeOrders < capacity;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public int getActiveOrders() { return activeOrders; }
    public void setActiveOrders(int activeOrders) { this.activeOrders = activeOrders; }
    public boolean isOnline() { return online; }
    public void setOnline(boolean online) { this.online = online; }
}