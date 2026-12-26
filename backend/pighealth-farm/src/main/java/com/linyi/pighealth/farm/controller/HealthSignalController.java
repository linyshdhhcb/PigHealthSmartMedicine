package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.dto.HealthSignalRequests.*;
import com.linyi.pighealth.farm.service.HealthSignalService;
import com.linyi.pighealth.farm.vo.HealthSignalBoard;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/farms/{farm}/health-signals")
public class HealthSignalController {
    private final HealthSignalService service;

    public HealthSignalController(HealthSignalService service) {
        this.service = service;
    }

    @GetMapping
    public HealthSignalBoard read(@PathVariable UUID farm) {
        return service.read(farm);
    }

    @PostMapping("/rule")
    public UUID configure(@PathVariable UUID farm, @RequestBody Rule rule) {
        return service.configure(farm, rule);
    }

    @PostMapping("/{id}/transfer")
    public UUID transfer(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Transfer transfer) {
        return service.transfer(farm, id, transfer);
    }

    @PostMapping("/{id}/resolve")
    public UUID resolve(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Decision decision) {
        return service.resolve(farm, id, decision);
    }
}
