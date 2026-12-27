package com.tomato.live.controller;

import org.springframework.web.bind.annotation.ResponseStatus;
import com.tomato.live.dto.CreateOrderRequest;
import com.tomato.live.dto.StatusUpdateRequest;
import com.tomato.live.exception.ApiException;
import com.tomato.live.model.Order;
import com.tomato.live.model.OrderStatus;
import com.tomato.live.security.Access;
import com.tomato.live.service.OrderService;
import com.tomato.live.service.TrackingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;
    private final TrackingService trackingService;

    public OrderController(OrderService orderService, TrackingService trackingService) {
        this.orderService = orderService;
        this.trackingService = trackingService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CreateOrderRequest req,
            Authentication auth) {
        return toJson(orderService.create(key, req.total, auth.getName(), req.restaurantId, req.lat, req.lng));
    }

    @PostMapping("/{id}/status")
    public Map<String, Object> status(@PathVariable("id") String id,
                                      @Valid @RequestBody StatusUpdateRequest req,
                                      Authentication auth) {
        OrderStatus next;
        try {
            next = OrderStatus.valueOf(req.status.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Unknown status");
        }
        return toJson(orderService.transition(id, next, auth));
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable("id") String id, Authentication auth) {
        Order o = orderService.get(id);
        Access.require(Access.canView(auth, o));
        Map<String, Object> json = toJson(o);
        json.put("etaSeconds", trackingService.currentEtaSeconds(o));
        return json;
    }

    @GetMapping(value = "/{id}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter track(@PathVariable("id") String id, Authentication auth) {
        Access.require(Access.canView(auth, orderService.get(id)));
        return trackingService.subscribe(id);
    }

    private Map<String, Object> toJson(Order o) {
        Map<String, Object> json = new HashMap<>();
        json.put("id", o.getId());
        json.put("status", o.getStatus().name());
        json.put("total", o.getTotal());
        json.put("paid", o.isPaid());
        json.put("riderId", o.getRiderId());
        return json;
    }
}
