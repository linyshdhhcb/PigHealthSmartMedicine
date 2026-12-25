package com.linyi.pighealth.knowledge.controller;

import com.linyi.pighealth.knowledge.dto.PublicationRequests;

import com.linyi.pighealth.knowledge.service.Publications;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/platform", "/api/v1/farms/{farm}"})
public class PublicationController {
    private final Publications service;

    public PublicationController(Publications service) {
        this.service = service;
    }

    @PostMapping("/retrieval-tests")
    Object test(@PathVariable(required = false) UUID farm, @RequestBody PublicationRequests.Probe input) {
        return service.test(farm, input);
    }

    @PostMapping("/sources/{source}/{action:publish|withdraw|rollback|reindex}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public UUID change(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID source,
            @PathVariable String action,
            @RequestBody PublicationRequests.Change input) {
        return service.change(farm, source, action, input);
    }

    @GetMapping("/sources/{source}/history")
    public Object history(@PathVariable(required = false) UUID farm, @PathVariable UUID source) {
        return service.history(farm, source);
    }
}
