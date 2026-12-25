package com.linyi.pighealth.ai.controller;

import com.linyi.pighealth.ai.dto.RetrievalExperimentRequests;

import com.linyi.pighealth.ai.service.RetrievalExperimentService;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.ai.service.KnowledgeSearch.*;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping({
    "/api/v1/platform/retrieval-experiments",
    "/api/v1/farms/{farm}/retrieval-experiments"
})
public class RetrievalExperimentController {
    private final RetrievalExperimentService service;

    public RetrievalExperimentController(RetrievalExperimentService service) { this.service = service; }

    @GetMapping
    public Object list(@PathVariable(required = false) UUID farm) { return service.list(farm); }

    @GetMapping("/labels")
    public Object labels(@PathVariable(required = false) UUID farm) { return service.labels(farm); }

    @GetMapping("/{id}")
    public Object detail(@PathVariable(required = false) UUID farm, @PathVariable UUID id) { return service.detail(farm, id); }

    @PostMapping("/{id}/samples")
    public UUID sample(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID id,
            @RequestBody RetrievalExperimentRequests.Sample s) { return service.sample(farm, id, s); }

    @PostMapping
    public UUID run(@PathVariable(required = false) UUID farm, @RequestBody RetrievalExperimentRequests.Run input) { return service.run(farm, input); }

    @PostMapping("/{id}/repeat")
    public UUID repeat(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID id,
            @RequestBody RetrievalExperimentRequests.Repeat confirmation) { return service.repeat(farm, id, confirmation); }
}
