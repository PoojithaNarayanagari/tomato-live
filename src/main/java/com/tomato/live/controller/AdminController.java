package com.tomato.live.controller;

import com.tomato.live.repository.InMemoryStore;
import com.tomato.live.service.SupportService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final InMemoryStore store;
    private final SupportService supportService;

    public AdminController(InMemoryStore store, SupportService supportService) {
        this.store = store;
        this.supportService = supportService;
    }

    @GetMapping("/delays")
    public List<Map<String, Object>> delays() {
        return store.orders.values().stream()
                .filter(o -> !supportService.classifyDelayReasons(o).isEmpty())
                .map(o -> Map.<String, Object>of(
                        "order_id", o.getId(),
                        "status", o.getStatus().name(),
                        "reasons", supportService.classifyDelayReasons(o)))
                .toList();
    }
}
