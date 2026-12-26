package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.dto.CoordinationRequest;
import com.linyi.pighealth.system.service.CoordinationService;
import com.linyi.pighealth.system.vo.CoordinationViews.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class CoordinationController {
    private final CoordinationService service;

    public CoordinationController(CoordinationService service) {
        this.service = service;
    }

    @GetMapping("/me/managed-farms")
    public List<Managed> managed() {
        return service.managed();
    }

    @GetMapping("/{space:me|platform}/farm-changes")
    public List<Change> changes(@PathVariable String space) {
        return service.changes(space.equals("platform"));
    }

    @PostMapping("/me/farm-changes/{farm}/{action:freeze|restore}")
    public UUID request(@PathVariable UUID farm, @PathVariable String action, @RequestBody CoordinationRequest request) {
        return service.request(farm, action, request);
    }

    @PostMapping("/platform/farm-changes/{id}/{action:approve|decline}")
    public UUID decide(@PathVariable UUID id, @PathVariable String action, @RequestBody CoordinationRequest request) {
        return service.decide(id, action.equals("approve"), request);
    }

    @GetMapping("/farms/{farm}/members/{id}/impact")
    public List<Impact> impact(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.impact(farm, id);
    }

    @GetMapping("/farms/{farm}/work-items/{id}/steps")
    public List<Step> timeline(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.steps(farm, id);
    }

    @GetMapping("/farms/{farm}/work-transfers")
    public List<Transfer> transfers(@PathVariable UUID farm) {
        return service.transfers(farm);
    }

    @PostMapping("/farms/{farm}/work-items/{id}/{action:nudge|follow-up|offer}")
    public UUID initiate(@PathVariable UUID farm, @PathVariable UUID id, @PathVariable String action,
                         @RequestBody CoordinationRequest request) {
        return service.initiate(farm, id, action, request);
    }

    @PostMapping("/farms/{farm}/work-transfers/{id}/{action:accept|decline|cancel}")
    public UUID respond(@PathVariable UUID farm, @PathVariable UUID id, @PathVariable String action) {
        return service.respond(farm, id, action);
    }
}
