package com.tomato.live.controller;

import com.tomato.live.security.JwtService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.auth.dev-token", havingValue = "true")
@RequestMapping("/api/auth")
public class AuthController {

    private final JwtService jwtService;

    public AuthController(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    /** Simple dev helper to mint a token for a role. */
    @PostMapping("/token")
    public Map<String, Object> token(@RequestBody Map<String, String> body) {
        String role = body.getOrDefault("role", "CUSTOMER").toUpperCase();
        String userId = body.getOrDefault("userId", UUID.randomUUID().toString());
        String token = jwtService.generate(userId, role);
        return Map.of("userId", userId, "role", role, "token", token);
    }
}