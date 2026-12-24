package com.linyi.pighealth.knowledge;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
class DocumentReviewController {
    private final DocumentReviews service;

    DocumentReviewController(DocumentReviews service) {
        this.service = service;
    }

    @GetMapping({"/platform/revisions/{id}/reviewers", "/farms/{farm}/revisions/{id}/reviewers"})
    Object reviewers(@PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        return service.reviewers(farm, id);
    }

    @PostMapping({
        "/platform/revisions/{id}/review-assignments",
        "/farms/{farm}/revisions/{id}/review-assignments"
    })
    UUID assign(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID id,
            @RequestBody DocumentReviews.Assignment input) {
        return service.assign(farm, id, input);
    }

    @GetMapping("/review-assignments")
    Object mine() {
        return service.mine();
    }

    @GetMapping("/review-assignments/{id}/materials")
    Object read(@PathVariable UUID id) {
        return service.materials(id);
    }

    @GetMapping("/review-assignments/{id}/original")
    ResponseEntity<byte[]> original(@PathVariable UUID id) {
        return service.original(id);
    }

    @PostMapping("/review-assignments/{id}/decisions")
    UUID decide(@PathVariable UUID id, @RequestBody DocumentReviews.Decision input) {
        return service.decide(id, input);
    }
}
