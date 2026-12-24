package com.linyi.pighealth.clinical;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
class PrescriptionController {
    private final PrescriptionService service;

    PrescriptionController(PrescriptionService service) {
        this.service = service;
    }

    @GetMapping("/prescriptions")
    Object list(@PathVariable UUID farm) {
        return service.list(farm, null);
    }

    @GetMapping("/prescriptions/{id}")
    Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.list(farm, id);
    }

    @PostMapping("/cases/{id}/prescriptions")
    UUID draft(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody PrescriptionService.Draft draft) {
        return service.create(farm, id, draft);
    }

    @PostMapping(
            "/prescriptions/{id}/{action:submit|assign-reviewer|approve|return|withdraw|execute|block|release}")
    UUID act(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody PrescriptionService.Action input) {
        return service.change(farm, id, action, input);
    }
}
