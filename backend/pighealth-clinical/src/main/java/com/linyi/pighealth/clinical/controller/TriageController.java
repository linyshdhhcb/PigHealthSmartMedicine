package com.linyi.pighealth.clinical.controller;

import com.linyi.pighealth.clinical.dto.TriageRequests;

import com.linyi.pighealth.clinical.service.TriageService;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class TriageController {
    private final TriageService service;

    public TriageController(TriageService service) {
        this.service = service;
    }

    @GetMapping("/cases")
    Object cases(@PathVariable UUID farm) {
        return service.cases(farm);
    }

    @PostMapping(
            "/incidents/{id}/{action:claim|transfer|request-info|info-reassign|request-review|reopen|close|link|open-case}")
    public Object change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody TriageRequests.Decision body) {
        return service.apply(farm, id, action, body);
    }
}
