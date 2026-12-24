package com.linyi.pighealth.knowledge;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/platform", "/api/v1/farms/{farm}"})
class PublicationController {
    private final Publications service;

    PublicationController(Publications service) {
        this.service = service;
    }

    @PostMapping("/retrieval-tests")
    Object test(@PathVariable(required = false) UUID farm, @RequestBody Publications.Probe input) {
        return service.test(farm, input);
    }

    @PostMapping("/sources/{source}/{action:publish|withdraw|rollback|reindex}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    UUID change(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID source,
            @PathVariable String action,
            @RequestBody Publications.Change input) {
        return service.change(farm, source, action, input);
    }

    @GetMapping("/sources/{source}/history")
    Object history(@PathVariable(required = false) UUID farm, @PathVariable UUID source) {
        return service.history(farm, source);
    }
}
