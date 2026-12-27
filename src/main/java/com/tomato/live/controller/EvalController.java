package com.tomato.live.controller;

import com.tomato.live.model.Rider;
import com.tomato.live.repository.InMemoryStore;
import com.tomato.live.security.JwtService;
import com.tomato.live.service.RiderLocationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/eval")
public class EvalController {

    private final InMemoryStore store;
    private final JwtService jwtService;
    private final RiderLocationService locationService;
    private final boolean evalEnabled;

    public EvalController(InMemoryStore store,
                          JwtService jwtService,
                          RiderLocationService locationService,
                          @Value("${app.eval.enabled:false}") boolean evalEnabled) {
        this.store = store;
        this.jwtService = jwtService;
        this.locationService = locationService;
        this.evalEnabled = evalEnabled;
    }

    @PostMapping("/actors")
    public ResponseEntity<?> createActors(@RequestBody Map<String, Object> body) {
        if (!evalEnabled) {
            return ResponseEntity.status(403)
                    .body(Map.of("error", Map.of("code", "EVAL_DISABLED", "message", "Eval endpoint disabled")));
        }

        int nRiders = ((Number) body.getOrDefault("riders", 0)).intValue();
        int nRestaurants = ((Number) body.getOrDefault("restaurants", 0)).intValue();
        int nCustomers = ((Number) body.getOrDefault("customers", 0)).intValue();
        int capacity = ((Number) body.getOrDefault("rider_capacity", 2)).intValue();

        Map<String, Object> near = (Map<String, Object>) body.getOrDefault("near", Map.of());
        double nearLat = near.get("lat") != null ? ((Number) near.get("lat")).doubleValue() : 12.9716;
        double nearLng = near.get("lng") != null ? ((Number) near.get("lng")).doubleValue() : 77.5946;

        List<Map<String, Object>> riders = new ArrayList<>();
        List<Map<String, Object>> restaurants = new ArrayList<>();
        List<Map<String, Object>> customers = new ArrayList<>();

        for (int i = 0; i < nRiders; i++) {
            String id = "eval-rider-" + UUID.randomUUID().toString().substring(0, 8);
            String token = jwtService.generate(id, "RIDER");
            Rider r = new Rider(id, token, capacity);
            store.riders.put(id, r);

            // Place rider near the given coordinates
            double lat = nearLat + (Math.random() - 0.5) * 0.01;
            double lng = nearLng + (Math.random() - 0.5) * 0.01;
            locationService.updateLocation(id, lat, lng);

            riders.add(Map.of("id", id, "token", token, "capacity", capacity));
        }

        for (int i = 0; i < nRestaurants; i++) {
            String id = "eval-rest-" + UUID.randomUUID().toString().substring(0, 8);
            String token = jwtService.generate(id, "RESTAURANT");
            store.restaurants.put(id, new double[] {
                    nearLat + (Math.random() - 0.5) * 0.01,
                    nearLng + (Math.random() - 0.5) * 0.01 });
            restaurants.add(Map.of("id", id, "token", token));
        }

        for (int i = 0; i < nCustomers; i++) {
            String id = "eval-cust-" + UUID.randomUUID().toString().substring(0, 8);
            String token = jwtService.generate(id, "CUSTOMER");
            customers.add(Map.of("id", id, "token", token));
        }

        return ResponseEntity.ok(Map.of(
                "riders", riders,
                "restaurants", restaurants,
                "customers", customers
        ));
    }
}