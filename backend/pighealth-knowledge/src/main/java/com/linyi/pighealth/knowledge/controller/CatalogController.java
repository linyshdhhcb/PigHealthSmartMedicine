package com.linyi.pighealth.knowledge.controller;

import com.linyi.pighealth.knowledge.dto.CatalogRequests;

import com.linyi.pighealth.knowledge.service.Catalog;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {
    private final Catalog catalog;

    public CatalogController(Catalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/platform/catalog-entries")
    public Object list() {
        return catalog.list(null, null, null);
    }

    @GetMapping("/platform/catalog-reviewers")
    public Object reviewers() {
        return catalog.reviewers();
    }

    @GetMapping("/platform/catalog-evidence")
    public Object evidence(@RequestParam String query) {
        return catalog.evidence(query);
    }

    @PostMapping("/platform/catalog-entries")
    public UUID create(@RequestBody CatalogRequests.Input input) {
        return catalog.submit(null, input);
    }

    @PostMapping("/platform/catalog-entries/{entry}/revisions")
    public UUID revise(@PathVariable UUID entry, @RequestBody CatalogRequests.Input input) {
        return catalog.submit(entry, input);
    }

    @PostMapping("/platform/catalog-revisions/{id}/{action:publish|withdraw}")
    public UUID change(
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody CatalogRequests.Decision input) {
        return catalog.change(id, action, input);
    }

    @GetMapping("/catalog-reviews")
    public Object tasks() {
        return catalog.tasks();
    }

    @PostMapping("/catalog-reviews/{id}/decisions")
    public UUID decide(@PathVariable UUID id, @RequestBody CatalogRequests.Decision input) {
        return catalog.change(id, "review", input);
    }

    @GetMapping({
        "/farms/{farm}/{type:diseases|medicines}",
        "/farms/{farm}/{type:diseases|medicines}/{id}"
    })
    Object browse(
            @PathVariable UUID farm,
            @PathVariable String type,
            @PathVariable(required = false) UUID id) {
        return catalog.list(farm, type.equals("diseases") ? "DISEASE" : "MEDICINE", id);
    }
}
