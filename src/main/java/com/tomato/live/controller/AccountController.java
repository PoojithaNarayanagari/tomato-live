package com.tomato.live.controller;

import com.tomato.live.exception.ApiException;
import com.tomato.live.model.Rider;
import com.tomato.live.repository.InMemoryStore;
import com.tomato.live.security.JwtService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AccountController {

    public static class RegisterRequest {
        @NotBlank @Email public String email;
        @NotBlank @Size(min = 8, max = 72) public String password;
        /** ADMIN cannot be self-registered. */
        @NotBlank @Pattern(regexp = "CUSTOMER|RESTAURANT|RIDER") public String role;
        public Double lat;
        public Double lng;
    }

    public static class LoginRequest {
        @NotBlank public String email;
        @NotBlank public String password;
    }

    private final InMemoryStore store;
    private final JwtService jwtService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String adminEmail;
    private final String adminPassword;

    public AccountController(InMemoryStore store, JwtService jwtService,
                             @Value("${app.admin.email:}") String adminEmail,
                             @Value("${app.admin.password:}") String adminPassword) {
        this.store = store;
        this.jwtService = jwtService;
        this.adminEmail = adminEmail.toLowerCase();
        this.adminPassword = adminPassword;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> register(@Valid @RequestBody RegisterRequest req) {
        String email = req.email.toLowerCase();
        boolean restaurant = req.role.equals("RESTAURANT");
        if (restaurant && (req.lat == null || req.lng == null
                || Math.abs(req.lat) > 85 || Math.abs(req.lng) > 180)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Restaurants need a valid lat and lng");
        }
        String id = req.role.toLowerCase() + "-" + UUID.randomUUID();
        InMemoryStore.User user = new InMemoryStore.User(id, req.role, encoder.encode(req.password));
        if (email.equals(adminEmail) || store.users.putIfAbsent(email, user) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "Email is already registered");
        }
        if (restaurant) store.restaurants.put(id, new double[] { req.lat, req.lng });
        if (req.role.equals("RIDER")) store.riders.put(id, new Rider(id, "", 2));
        return session(id, req.role);
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest req) {
        String email = req.email.toLowerCase();
        if (!adminPassword.isBlank() && email.equals(adminEmail) && req.password.equals(adminPassword)) {
            return session("admin", "ADMIN");
        }
        InMemoryStore.User user = store.users.get(email);
        if (user == null || !encoder.matches(req.password, user.passwordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Wrong email or password");
        }
        return session(user.id(), user.role());
    }

    private Map<String, Object> session(String id, String role) {
        return Map.of("userId", id, "role", role, "token", jwtService.generate(id, role));
    }
}
