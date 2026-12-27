package com.tomato.live.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.service.PaymentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;
    private final ObjectMapper mapper = new ObjectMapper();

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/webhook")
    public ResponseEntity<?> webhook(
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody String rawBody) {

        if (!paymentService.verifySignature(signature, rawBody)) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", Map.of("code", "INVALID_SIGNATURE", "message", "Signature verification failed")));
        }

        JsonNode root;
        try {
            root = mapper.readTree(rawBody);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", Map.of("code", "BAD_REQUEST", "message", "Invalid JSON")));
        }
        JsonNode data = root.path("data");
        paymentService.processEvent(
                root.path("id").asText(),
                root.path("type").asText(),
                data.path("order_id").asText(),
                data.path("amount").isNumber() ? data.path("amount").decimalValue() : null);
        return ResponseEntity.ok(Map.of("received", true));
    }
}