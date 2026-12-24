package com.linyi.pighealth.system;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
class HandoverController {
    private final HandoverService service;

    HandoverController(HandoverService service) {
        this.service = service;
    }

    record Proposal(String targetIdentity, String reason) {}

    @GetMapping("/me/handovers")
    Object mine() {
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
    Object respond(@PathVariable String space, @PathVariable UUID id, @PathVariable String action) {
        return service.respond(id, action, space.equals("platform"));
    }
}
