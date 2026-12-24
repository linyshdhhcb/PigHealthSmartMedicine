package com.linyi.pighealth.ai;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
class ModelController {
    private final ModelRegistry service;

    ModelController(ModelRegistry service) {
        this.service = service;
    }

    @GetMapping("/platform/model-endpoints")
    Object endpoints() {
        return service.endpoints();
    }

    @GetMapping("/platform/model-profiles")
    Object profiles() {
        return service.profiles();
    }

    @GetMapping("/farms/{farm}/model-profiles")
    Object available(@PathVariable UUID farm) {
        return service.availableProfiles(farm);
    }

    @PostMapping("/platform/model-profiles")
    UUID create(@RequestBody ModelRegistry.Profile input) {
        return service.register(input);
    }

    @PostMapping("/platform/model-profiles/{id}/{action:probe|enable|disable}")
    Object change(@PathVariable UUID id, @PathVariable String action) {
        return service.change(id, action);
    }

    @GetMapping("/platform/model-profiles/{id}/calls")
    Object calls(@PathVariable UUID id) {
        return service.calls(id);
    }
}
