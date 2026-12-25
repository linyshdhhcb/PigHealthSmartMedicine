package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.dto.HistoryRequests;

import com.linyi.pighealth.system.service.HistoryService;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class HistoryController {
    private final HistoryService history;

    public HistoryController(HistoryService history) {
        this.history = history;
    }

    @GetMapping({"/platform/audit-events", "/farms/{farm}/audit-events"})
    public Object list(
            @PathVariable(required = false) UUID farm,
            @ModelAttribute HistoryRequests.Filter filter) {
        return history.history(farm, filter);
    }
}
