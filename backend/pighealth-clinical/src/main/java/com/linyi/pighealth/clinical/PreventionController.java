package com.linyi.pighealth.clinical;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
class PreventionController {
    private final PreventionService service;

    PreventionController(PreventionService service) {
        this.service = service;
    }

    @GetMapping("/prevention-targets")
    Object list(@PathVariable UUID farm) {
        return service.list(farm, null);
    }

    @GetMapping("/prevention-targets/{id}")
    Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.list(farm, id);
    }

    @PostMapping("/prevention-plans")
    UUID create(@PathVariable UUID farm, @RequestBody PreventionService.Plan input) {
        return service.create(farm, input);
    }

    @PostMapping("/prevention-plans/{id}/handover")
    UUID handover(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody PreventionService.Handover input) {
        return service.handover(farm, id, input);
    }

    @PostMapping("/prevention-plans/{id}/{action:confirm|discard}")
    UUID confirm(@PathVariable UUID farm, @PathVariable UUID id, @PathVariable String action) {
        return service.confirm(farm, id, action.equals("discard"));
    }

    @PostMapping("/prevention-targets/{id}/{action:assign|feedback|reschedule|cancel|review}")
    UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody PreventionService.Action input) {
        return service.change(farm, id, action, input);
    }
}
