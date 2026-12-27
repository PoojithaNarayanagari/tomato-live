package com.tomato.live.service;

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
import java.util.concurrent.TimeUnit;

@Service
public class RiderLocationService {

    private static final String GEO_KEY = "riders:geo";
    private static final String HEARTBEAT_PREFIX = "rider:hb:";
    private static final String ONLINE_SET = "riders:online";

    private final StringRedisTemplate redis;
    private final GeoOperations<String, String> geo;
    private final InMemoryStore store;

    public RiderLocationService(StringRedisTemplate redis, InMemoryStore store) {
        this.redis = redis;
        this.geo = redis.opsForGeo();
        this.store = store;
    }

    /** Called on every ping (every ~5s). */
    public void updateLocation(String riderId, double lat, double lng) {
        // Redis GEO uses (longitude, latitude)
        geo.add(GEO_KEY, new Point(lng, lat), riderId);

        // Heartbeat TTL 60 seconds -> silent for 60s = offline
        redis.opsForValue().set(HEARTBEAT_PREFIX + riderId, "1", 60, TimeUnit.SECONDS);
        redis.opsForSet().add(ONLINE_SET, riderId);

        // Ensure rider exists in memory store (default capacity 2 until eval creates real ones)
        store.riders.computeIfAbsent(riderId, id -> new Rider(id, "tok", 2));
        Rider current = store.riders.get(riderId);
        current.setOnline(true);
        current.setLocation(lat, lng);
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

    public boolean isOnline(String riderId) {
        return Boolean.TRUE.equals(redis.hasKey(HEARTBEAT_PREFIX + riderId));
    }

    /** Remove silent riders from GEO set. Runs every 30 seconds. */
    @Scheduled(fixedDelay = 30000)
    public void cleanupOfflineRiders() {
        Set<String> known = redis.opsForSet().members(ONLINE_SET);
        if (known == null) return;

        for (String riderId : known) {
            if (!isOnline(riderId)) {
                geo.remove(GEO_KEY, riderId);
                redis.opsForSet().remove(ONLINE_SET, riderId);
                Rider rider = store.riders.get(riderId);
                if (rider != null) rider.setOnline(false);
            }
        }
    }

    public record RiderDistance(String riderId, double distanceKm) {}
}