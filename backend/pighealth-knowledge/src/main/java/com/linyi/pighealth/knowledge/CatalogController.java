package com.linyi.pighealth.knowledge;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
class CatalogController {
    private final Catalog catalog;

    CatalogController(Catalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/platform/catalog-entries")
    Object list() {
        return catalog.list(null, null, null);
    }

    @GetMapping("/platform/catalog-reviewers")
    Object reviewers() {
        return catalog.reviewers();
    }

    @GetMapping("/platform/catalog-evidence")
    Object evidence(@RequestParam String query) {
        return catalog.evidence(query);
    }

    @PostMapping("/platform/catalog-entries")
    UUID create(@RequestBody Catalog.Input input) {
        return catalog.submit(null, input);
    }

    @PostMapping("/platform/catalog-entries/{entry}/revisions")
    UUID revise(@PathVariable UUID entry, @RequestBody Catalog.Input input) {
        return catalog.submit(entry, input);
    }

    @PostMapping("/platform/catalog-revisions/{id}/{action:publish|withdraw}")
    UUID change(
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody Catalog.Decision input) {
        return catalog.change(id, action, input);
    }

    @GetMapping("/catalog-reviews")
    Object tasks() {
        return catalog.tasks();
    }

    @PostMapping("/catalog-reviews/{id}/decisions")
    UUID decide(@PathVariable UUID id, @RequestBody Catalog.Decision input) {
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
