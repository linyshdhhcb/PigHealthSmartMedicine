package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.dto.HandoverRequests.Proposal;

import com.linyi.pighealth.system.service.HandoverService;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class HandoverController {
    private final HandoverService service;

    public HandoverController(HandoverService service) {
        this.service = service;
    }


    @GetMapping("/me/handovers")
    public Object mine() {
        return service.list(false);
    }

    @GetMapping("/platform/handovers")
    Object review() {
        return service.list(true);
    }

    @PostMapping("/farms/{farm}/handovers")
    Object propose(@PathVariable UUID farm, @RequestBody Proposal body) {
        return service.propose(farm, body.targetIdentity(), body.reason(), false);
    }

    @PostMapping("/platform/farms/{farm}/handovers")
    Object rescue(@PathVariable UUID farm, @RequestBody Proposal body) {
        return service.propose(farm, body.targetIdentity(), body.reason(), true);
    }

    @PostMapping("/{space:me|platform}/handovers/{id}/{action:accept|confirm|cancel}")
    public Object respond(@PathVariable String space, @PathVariable UUID id, @PathVariable String action) {
        return service.respond(id, action, space.equals("platform"));
    }
}
