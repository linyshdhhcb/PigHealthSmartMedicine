package com.linyi.pighealth.knowledge.controller;

import com.linyi.pighealth.knowledge.dto.DocumentReviewRequests;

import com.linyi.pighealth.knowledge.service.DocumentReviews;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DocumentReviewController {
    private final DocumentReviews service;

    public DocumentReviewController(DocumentReviews service) {
        this.service = service;
    }

    @GetMapping({"/platform/revisions/{id}/reviewers", "/farms/{farm}/revisions/{id}/reviewers"})
    public Object reviewers(@PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        return service.reviewers(farm, id);
    }

    @PostMapping({
        "/platform/revisions/{id}/review-assignments",
        "/farms/{farm}/revisions/{id}/review-assignments"
    })
    UUID assign(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID id,
            @RequestBody DocumentReviewRequests.Assignment input) {
        return service.assign(farm, id, input);
    }

    @GetMapping("/review-assignments")
    Object mine() {
        return service.mine();
    }

    @GetMapping("/review-assignments/{id}/materials")
    public Object read(@PathVariable UUID id) {
        return service.materials(id);
    }

    @GetMapping("/review-assignments/{id}/original")
    public ResponseEntity<?> original(@PathVariable UUID id,
            @RequestParam(defaultValue = "false") boolean preview,
            @RequestParam(defaultValue = "binary") String encoding) {
        return service.original(id, preview, encoding);
    }

    @PostMapping("/review-assignments/{id}/decisions")
    UUID decide(@PathVariable UUID id, @RequestBody DocumentReviewRequests.Decision input) {
        return service.decide(id, input);
    }
}
