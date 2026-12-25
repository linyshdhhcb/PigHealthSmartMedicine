package com.linyi.pighealth.health;

import com.linyi.pighealth.health.InspectionService.*;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
class InspectionController {
    private final InspectionService service;

    InspectionController(InspectionService service) {
        this.service = service;
    }

    @GetMapping("/inspection-plans")
    Object plans(@PathVariable UUID farm) {
        return service.plans(farm);
    }

    @PostMapping("/inspection-plans")
    UUID plan(@PathVariable UUID farm, @RequestBody Plan input) {
        return service.plan(farm, input);
    }

    @PostMapping("/inspection-plans/{id}/revisions")
    UUID revise(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Revision input) {
        return service.revise(farm, id, input);
    }

    @PostMapping("/inspection-plans/{id}/{action:pause|resume}")
    UUID state(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody Action input) {
        return service.state(farm, id, action, input);
    }

    @GetMapping("/inspection-tasks")
    Object tasks(@PathVariable UUID farm) {
        return service.tasks(farm);
    }

    @PostMapping("/inspection-tasks/{id}/{action:start|cancel|reassign}")
    UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody Action input) {
        return service.change(farm, id, action, input);
    }
}
