package com.linyi.pighealth.clinical;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
class CaseController {
    private final CaseService cases;

    CaseController(CaseService cases) {
        this.cases = cases;
    }

    @GetMapping("/casebook")
    Object list(@PathVariable UUID farm) {
        return cases.list(farm);
    }

    @GetMapping("/cases/{id}")
    Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return cases.detail(farm, id);
    }

    @PostMapping("/cases/{id}/{action:consultations|revoke|notes|plans}")
    UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody CaseService.Input input) {
        return cases.change(farm, id, action, input);
    }

    @PostMapping("/plans/{id}/{action:sign|pause|supersede|resume}")
    UUID transition(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody CaseService.Input input) {
        return cases.transition(farm, id, action, input);
    }
}
