package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.dto.FarmControllerRequests.Reason;
import com.linyi.pighealth.farm.dto.FarmRequests.Correction;
import com.linyi.pighealth.farm.dto.FarmRequests.Movement;
import com.linyi.pighealth.farm.dto.FarmRequests.Site;
import com.linyi.pighealth.farm.dto.StockReviewRequests;

import com.linyi.pighealth.farm.service.FarmService;
import com.linyi.pighealth.farm.service.StockReviews;
import com.linyi.pighealth.farm.vo.StockLedger;

import com.linyi.pighealth.farm.service.FarmService.*;

import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class FarmController {
    private final FarmService service;

    private final StockReviews reviews;

    public FarmController(FarmService service, StockReviews reviews) {
        this.reviews = reviews;
        this.service = service;
    }


    @GetMapping("/directory")
    public Object directory(@PathVariable UUID farm) {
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

    @GetMapping("/stock-events/page")
    StockLedger ledgerPage(
            @PathVariable UUID farm, @RequestParam(required = false) UUID cursor,
            @RequestParam(required = false) UUID eventId, @RequestParam(defaultValue = "30") int limit) {
        return service.ledgerPage(farm, cursor, eventId, limit);
    }

    @PostMapping("/{kind:houses|pens|batches}")
    public UUID create(@PathVariable UUID farm, @PathVariable String kind, @RequestBody Site body) {
        return service.create(farm, kind, body);
    }

    @PostMapping("/{kind:houses|pens|batches}/{id}/{action:enable|disable|archive}")
    public UUID state(
            @PathVariable UUID farm,
            @PathVariable String kind,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody Reason body) {
        return service.state(farm, kind, id, action, body.reason());
    }

    @PostMapping("/stock-events/{id}/corrections")
    public UUID correct(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Correction input) {
        return service.correct(farm, id, input);
    }

    @GetMapping("/stock-reviews")
    Object reviews(@PathVariable UUID farm) {
        return reviews.list(farm);
    }

    @PostMapping("/stock-events/{id}/reviews")
    public UUID request(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Correction input) {
        return reviews.request(farm, id, input);
    }

    @PostMapping("/stock-reviews/{id}/resolve")
    public UUID resolve(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody StockReviewRequests.Decision input) {
        return reviews.resolve(farm, id, input);
    }

    @PostMapping("/stock-events")
    public UUID move(@PathVariable UUID farm, @RequestBody Movement body) {
        return service.move(farm, body);
    }
}
