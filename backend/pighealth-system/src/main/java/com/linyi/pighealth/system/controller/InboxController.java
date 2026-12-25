package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.dto.InboxRequests.Duty;
import com.linyi.pighealth.system.dto.InboxRequests.Query;

import com.linyi.pighealth.system.service.InboxService;

import com.linyi.pighealth.system.service.InboxService.*;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class InboxController {
    private final InboxService inbox;

    public InboxController(InboxService inbox) {
        this.inbox = inbox;
    }

    @GetMapping({"/{space:me|platform}/inbox-counts", "/farms/{farm}/inbox-counts"})
    public Object counts(
            @PathVariable(required = false) UUID farm,
            @PathVariable(required = false) String space) {
        return inbox.counts(farm, space);
    }

    @GetMapping({
        "/{space:me|platform}/{kind:work-items|notifications}",
        "/farms/{farm}/{kind:work-items|notifications}",
        "/{space:me|platform}/{kind:work-items|notifications}/{id}",
        "/farms/{farm}/{kind:work-items|notifications}/{id}"
    })
    public Object list(
            @PathVariable(required = false) UUID farm,
            @PathVariable(required = false) String space,
            @PathVariable String kind,
            @PathVariable(required = false) UUID id,
            @ModelAttribute Query query) {
        return inbox.list(farm, space, kind.equals("notifications"), id, query);
    }

    @PutMapping({
        "/{space:me|platform}/notifications/{id}/read",
        "/farms/{farm}/notifications/{id}/read"
    })
    public void read(
            @PathVariable(required = false) UUID farm,
            @PathVariable(required = false) String space,
            @PathVariable UUID id) {
        inbox.read(farm, space, id);
    }

    @GetMapping("/farms/{farm}/work-items/{id}/successors")
    Object successors(@PathVariable UUID farm, @PathVariable UUID id) {
        return inbox.successors(farm, id);
    }

    @GetMapping("/farms/{farm}/duty-candidates")
    Object candidates(@PathVariable UUID farm) {
        return inbox.candidates(farm);
    }

    @PostMapping("/farms/{farm}/work-items")
    public UUID create(@PathVariable UUID farm, @RequestBody Duty body) {
        return inbox.create(farm, body);
    }

    @PostMapping("/farms/{farm}/work-items/{id}/{action:complete|cancel|reassign}")
    UUID action(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody Duty body) {
        return inbox.change(farm, id, action, body);
    }
}
