package com.linyi.pighealth.clinical;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}/care-tasks")
class ExecutionController {
    private final ExecutionService execution;

    ExecutionController(ExecutionService execution) {
        this.execution = execution;
    }

    @GetMapping
    Object list(@PathVariable UUID farm) {
        return execution.list(farm);
    }

    @GetMapping("/{id}")
    Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return execution.detail(farm, id);
    }

    @PostMapping("/{id}/{action:assign|start|executions|block|terminate|late-feedback|verify}")
    UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody ExecutionService.Input body) {
        return execution.change(farm, id, action, body);
    }
}
