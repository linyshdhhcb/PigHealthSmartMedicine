package com.linyi.pighealth.farm;

import com.linyi.pighealth.farm.FarmService.*;

import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
class FarmController {
    private final FarmService service;

    private final StockReviews reviews;

    FarmController(FarmService service, StockReviews reviews) {
        this.reviews = reviews;
        this.service = service;
    }

    record Reason(String reason) {}

    @GetMapping("/directory")
    Object directory(@PathVariable UUID farm) {
        return service.directory(farm);
    }

    @GetMapping("/batches/{id}/blockers")
    Object blockers(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.blockers(farm, id);
    }

    @GetMapping("/batches/{id}/locations")
    Object locations(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestParam(required = false) OffsetDateTime at,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "30") int limit) {
        return service.locations(farm, id, at, cursor, limit);
    }

    @GetMapping("/stock-events")
    Object ledger(@PathVariable UUID farm) {
        return service.ledger(farm);
    }

    @PostMapping("/{kind:houses|pens|batches}")
    UUID create(@PathVariable UUID farm, @PathVariable String kind, @RequestBody Site body) {
        return service.create(farm, kind, body);
    }

    @PostMapping("/{kind:houses|pens|batches}/{id}/{action:enable|disable|archive}")
    UUID state(
            @PathVariable UUID farm,
            @PathVariable String kind,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody Reason body) {
        return service.state(farm, kind, id, action, body.reason());
    }

    @PostMapping("/stock-events/{id}/corrections")
    UUID correct(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Correction input) {
        return service.correct(farm, id, input);
    }

    @GetMapping("/stock-reviews")
    Object reviews(@PathVariable UUID farm) {
        return reviews.list(farm);
    }

    @PostMapping("/stock-events/{id}/reviews")
    UUID request(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Correction input) {
        return reviews.request(farm, id, input);
    }

    @PostMapping("/stock-reviews/{id}/resolve")
    UUID resolve(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody StockReviews.Decision input) {
        return reviews.resolve(farm, id, input);
    }

    @PostMapping("/stock-events")
    UUID move(@PathVariable UUID farm, @RequestBody Movement body) {
        return service.move(farm, body);
    }
}
