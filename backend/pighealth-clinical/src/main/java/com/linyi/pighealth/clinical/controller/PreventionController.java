package com.linyi.pighealth.clinical.controller;

import com.linyi.pighealth.clinical.dto.PreventionRequests;

import com.linyi.pighealth.clinical.service.PreventionService;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class PreventionController {
    private final PreventionService service;

    public PreventionController(PreventionService service) {
        this.service = service;
    }

    @GetMapping("/prevention-targets")
    public Object list(@PathVariable UUID farm) {
        return service.list(farm, null);
    }

    @GetMapping("/prevention-targets/{id}")
    public Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.list(farm, id);
    }

    @PostMapping("/prevention-plans")
    public UUID create(@PathVariable UUID farm, @RequestBody PreventionRequests.Plan input) {
        return service.create(farm, input);
    }

    @PostMapping("/prevention-plans/{id}/handover")
    UUID handover(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody PreventionRequests.Handover input) {
        return service.handover(farm, id, input);
    }

    @PostMapping("/prevention-plans/{id}/{action:confirm|discard}")
    UUID confirm(@PathVariable UUID farm, @PathVariable UUID id, @PathVariable String action) {
        return service.confirm(farm, id, action.equals("discard"));
    }

    @PostMapping("/prevention-targets/{id}/{action:assign|feedback|reschedule|cancel|review}")
    public UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody PreventionRequests.Action input) {
        return service.change(farm, id, action, input);
    }
}
