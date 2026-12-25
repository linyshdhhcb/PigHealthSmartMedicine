package com.linyi.pighealth.clinical.controller;

import com.linyi.pighealth.clinical.dto.CaseRequests;
import com.linyi.pighealth.clinical.dto.FollowUpRequests;

import com.linyi.pighealth.clinical.service.CaseService;
import com.linyi.pighealth.clinical.service.FollowUpService;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class CaseController {
    private final CaseService cases;

    private final FollowUpService reviews;

    public CaseController(CaseService cases, FollowUpService reviews) {
        this.reviews = reviews;
        this.cases = cases;
    }

    @PostMapping("/cases/{id}/adoptions")
    UUID adopt(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody CaseRequests.Adoption input) {
        return cases.adopt(farm, id, input);
    }

    @GetMapping("/casebook")
    public Object list(@PathVariable UUID farm) {
        return cases.list(farm);
    }

    @GetMapping("/cases/{id}/owner-access")
    Object ownerAccess(@PathVariable UUID farm, @PathVariable UUID id) {
        return cases.ownerAccess(farm, id);
    }

    @GetMapping("/cases/{id}/consultations/{invitation}/access")
    Object consultationAccess(
            @PathVariable UUID farm, @PathVariable UUID id, @PathVariable UUID invitation) {
        return cases.consultationAccess(farm, id, invitation);
    }

    @GetMapping("/cases/{id}")
    public Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return cases.detail(farm, id);
    }

    @PostMapping("/cases/{id}/{action:consultations|revoke|notes|plans}")
    public UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody CaseRequests.Input input) {
        return cases.change(farm, id, action, input);
    }

    @PostMapping("/cases/{id}/{action:follow-ups|close|reopen}")
    UUID review(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody FollowUpRequests.Review body) {
        return reviews.apply(farm, id, action, body);
    }

    @PostMapping("/plans/{id}/{action:sign|pause|supersede|resume|discard}")
    UUID transition(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody CaseRequests.Input input) {
        return cases.transition(farm, id, action, input);
    }
}
