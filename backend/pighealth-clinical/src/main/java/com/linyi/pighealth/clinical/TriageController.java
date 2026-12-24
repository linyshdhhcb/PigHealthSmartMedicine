package com.linyi.pighealth.clinical;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
class TriageController {
    private final TriageService service;

    TriageController(TriageService service) {
        this.service = service;
    }

    @GetMapping("/cases")
    Object cases(@PathVariable UUID farm) {
        return service.cases(farm);
    }

    @PostMapping(
            "/incidents/{id}/{action:claim|transfer|request-info|info-reassign|request-review|reopen|close|link|open-case}")
    Object change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody TriageService.Decision body) {
        return service.apply(farm, id, action, body);
    }
}
