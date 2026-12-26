package com.linyi.pighealth.clinical.controller;

import com.linyi.pighealth.clinical.vo.ReviewCoverage;
import java.util.List;
import com.linyi.pighealth.clinical.dto.PrescriptionRequests;

import com.linyi.pighealth.clinical.service.PrescriptionService;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class PrescriptionController {
    private final PrescriptionService service;

    public PrescriptionController(PrescriptionService service) {
        this.service = service;
    }

    @GetMapping("/prescriptions/review-coverage")
    public List<ReviewCoverage> coverage(@PathVariable UUID farm) {
        return service.reviewCoverage(farm);
    }

    @GetMapping("/prescriptions")
    public Object list(@PathVariable UUID farm) {
        return service.list(farm, null);
    }

    @GetMapping("/prescriptions/{id}")
    public Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.list(farm, id);
    }

    @GetMapping("/prescriptions/{id}/stock-options")
    public Object stockOptions(@PathVariable UUID farm,@PathVariable UUID id) {
        return service.stockOptions(farm,id);
    }

    @PostMapping("/cases/{id}/prescriptions")
    UUID draft(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody PrescriptionRequests.Draft draft) {
        return service.create(farm, id, draft);
    }

    @PostMapping(
            "/prescriptions/{id}/{action:submit|assign-reviewer|approve|return|withdraw|execute|block|release}")
    UUID act(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody PrescriptionRequests.Change input) {
        return service.change(farm, id, action, input);
    }
}
