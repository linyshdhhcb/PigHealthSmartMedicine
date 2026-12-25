package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.service.ReminderService;
import com.linyi.pighealth.system.dto.ReminderRequests.Subscribe;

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
    public UUID subscribe(@RequestBody(required=false) Subscribe request) {
        return service.subscribe(request == null || request.channel() == null ? "GATEWAY" : request.channel());
    }

    @PostMapping("/me/reminders/{id}/stop")
    public UUID stop(@PathVariable UUID id) { return service.stop(id); }

    @PostMapping("/me/reminders/deliveries/{id}/retry")
    public UUID retry(@PathVariable UUID id) { return service.retry(id); }

    @PostMapping("/platform/failures/{id}/retry")
    public UUID platformRetry(@PathVariable UUID id) { return service.platformRetry(id); }
}
