package com.linyi.pighealth.system;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
class HistoryController {
    private final HistoryService history;

    HistoryController(HistoryService history) {
        this.history = history;
    }

    @GetMapping({"/platform/audit-events", "/farms/{farm}/audit-events"})
    Object list(
            @PathVariable(required = false) UUID farm,
            @ModelAttribute HistoryService.Filter filter) {
        return history.history(farm, filter);
    }
}
