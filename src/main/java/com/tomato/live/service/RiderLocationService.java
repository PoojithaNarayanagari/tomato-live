package com.tomato.live.service;

import jakarta.annotation.PostConstruct;
import com.tomato.live.model.Rider;
import com.tomato.live.repository.InMemoryStore;
import org.springframework.data.geo.Metrics;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class RiderLocationService {

    private static final String GEO_KEY = "riders:geo";
    private static final long OFFLINE_AFTER_MILLIS = 60_000;

    private final StringRedisTemplate redis;
    private final GeoOperations<String, String> geo;
    private final InMemoryStore store;

    public RiderLocationService(StringRedisTemplate redis, InMemoryStore store) {
        this.redis = redis;
        this.geo = redis.opsForGeo();
        this.store = store;
    }

    /** Riders live in memory, so positions left in Redis by an earlier run are stale. */
    @PostConstruct
    void clearStalePositions() {
        try {
            redis.delete(GEO_KEY);
        } catch (RuntimeException e) {
            System.err.println("Could not clear rider positions: " + e.getMessage());
        }
    }

    /** Called on every ping (every ~5s). Costs one Redis command. */
    public void updateLocation(String riderId, double lat, double lng) {
        Rider rider = store.riders.computeIfAbsent(riderId, id -> new Rider(id, "tok", 2));
        rider.setOnline(true);
        rider.setLocation(lat, lng);
        // Redis GEO uses (longitude, latitude)
        geo.add(GEO_KEY, new Point(lng, lat), riderId);
    }

    /** Returns nearest online riders within radiusKm, with distance. */
    public List<RiderDistance> findNearest(double lat, double lng, double radiusKm, int limit) {
        RedisGeoCommands.GeoSearchCommandArgs args = RedisGeoCommands.GeoSearchCommandArgs
                .newGeoSearchArgs()
                .includeDistance()
                .sortAscending()
                .limit(limit);

        GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                geo.search(GEO_KEY, GeoReference.fromCoordinate(lng, lat),
                        new Distance(radiusKm, Metrics.KILOMETERS), args);

        List<RiderDistance> list = new ArrayList<>();
        if (results == null) return list;

        for (GeoResult<RedisGeoCommands.GeoLocation<String>> r : results) {
            String riderId = r.getContent().getName();
            if (r.getDistance() == null) continue;
            double km = r.getDistance().getValue();
            list.add(new RiderDistance(riderId, km));
        }
        return list;
    }

    /** Last ping is kept in memory, so dispatch needs no Redis call per candidate. */
    public boolean isOnline(String riderId) {
        Rider rider = store.riders.get(riderId);
        return rider != null && rider.seenWithin(OFFLINE_AFTER_MILLIS);
    }

    /** Remove silent riders from the GEO set. */
    @Scheduled(fixedDelay = 10000)
    public void cleanupOfflineRiders() {
        for (Rider rider : store.riders.values()) {
            if (rider.isOnline() && !rider.seenWithin(OFFLINE_AFTER_MILLIS)) {
                rider.setOnline(false);
                geo.remove(GEO_KEY, rider.getId());
            }
        }
    }

    public record RiderDistance(String riderId, double distanceKm) {}
}