package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.service.ReminderService;

import static com.linyi.pighealth.system.exception.ApiError.*;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ReminderController {
    private final ReminderService service;

    public ReminderController(ReminderService service) { this.service = service; }

    @GetMapping("/me/reminders")
    public Object status() { return service.status(); }

    @PostMapping("/me/reminders")
    public UUID subscribe() { return service.subscribe(); }

    @PostMapping("/me/reminders/{id}/stop")
    public UUID stop(@PathVariable UUID id) { return service.stop(id); }

    @PostMapping("/me/reminders/deliveries/{id}/retry")
    public UUID retry(@PathVariable UUID id) { return service.retry(id); }

    @PostMapping("/platform/failures/{id}/retry")
    public UUID platformRetry(@PathVariable UUID id) { return service.platformRetry(id); }
}
