package com.linyi.pighealth.clinical.controller;

import com.linyi.pighealth.clinical.dto.ExecutionRequests;

import com.linyi.pighealth.clinical.service.ExecutionService;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}/care-tasks")
public class ExecutionController {
    private final ExecutionService execution;

    public ExecutionController(ExecutionService execution) {
        this.execution = execution;
    }

    @GetMapping
    public Object list(@PathVariable UUID farm) {
        return execution.list(farm);
    }

    @GetMapping("/{id}")
    public Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return execution.detail(farm, id);
    }

    @PostMapping("/{id}/{action:assign|start|executions|block|terminate|late-feedback|verify}")
    public UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody ExecutionRequests.Input body) {
        return execution.change(farm, id, action, body);
    }
}
