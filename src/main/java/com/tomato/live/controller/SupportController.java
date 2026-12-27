package com.tomato.live.controller;

import com.tomato.live.service.SupportService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/support")
public class SupportController {

    private final SupportService supportService;

    public SupportController(SupportService supportService) {
        this.supportService = supportService;
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody Map<String, Object> body,
                                   org.springframework.security.core.Authentication auth) {
        String question = (String) body.getOrDefault("question", "");
        String orderId = (String) body.get("order_id");
        return supportService.ask(question, orderId, auth);
    }
}