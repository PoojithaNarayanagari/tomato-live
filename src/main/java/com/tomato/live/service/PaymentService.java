package com.tomato.live.service;

import com.tomato.live.exception.ApiException;
import java.math.BigDecimal;
import java.security.MessageDigest;
import org.springframework.http.HttpStatus;
import com.tomato.live.model.Order;
import com.tomato.live.repository.InMemoryStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

@Service
public class PaymentService {

    private final StringRedisTemplate redis;
    private final InMemoryStore store;
    private final String webhookSecret;

    public PaymentService(StringRedisTemplate redis, InMemoryStore store,
                          @Value("${app.webhook.secret}") String webhookSecret) {
        this.redis = redis;
        this.store = store;
        this.webhookSecret = webhookSecret;
    }

    /** Verify X-Signature: t=<unix>,v1=<hex HMAC-SHA256(secret, "<t>.<raw body>")> */
    public boolean verifySignature(String header, String rawBody) {
        if (header == null) return false;
        String t = null, v1 = null;
        for (String part : header.split(",")) {
            String[] kv = part.split("=", 2);
            if (kv.length != 2) continue;
            if (kv[0].trim().equals("t")) t = kv[1].trim();
            if (kv[0].trim().equals("v1")) v1 = kv[1].trim();
        }
        if (t == null || v1 == null) return false;

        // Reject stale timestamps (>5 min) to prevent replay
        long ts;
        try { ts = Long.parseLong(t); } catch (Exception e) { return false; }
        if (Math.abs(Instant.now().getEpochSecond() - ts) > 300) return false;

        String expected = hmacHex(webhookSecret, t + "." + rawBody);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                v1.toLowerCase().getBytes(StandardCharsets.UTF_8));
    }

    private String hmacHex(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** Process event idempotently. Returns true if newly processed, false if ignored or duplicate. */
    public boolean processEvent(String eventId, String type, String orderId, BigDecimal amount) {
        if (!"payment.succeeded".equals(type)) return false;
        if (eventId.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Event id is required");
        }
        String key = "payment:event:" + eventId;

        synchronized (store) {
            if (Boolean.TRUE.equals(redis.hasKey(key))) return false;

            Order order = store.orders.get(orderId);
            if (order == null) {
                throw new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found");
            }
            if (amount == null || order.getTotal().compareTo(amount) != 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "AMOUNT_MISMATCH",
                        "Amount does not match order total");
            }
            order.setPaid(true);
            redis.opsForValue().set(key, "1", 24, TimeUnit.HOURS);
            return true;
        }
    }
}
