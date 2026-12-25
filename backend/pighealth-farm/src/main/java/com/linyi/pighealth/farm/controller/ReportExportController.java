package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.dto.ReportExportRequests;

import com.linyi.pighealth.farm.service.ReportExportService;

import static com.linyi.pighealth.system.exception.ApiError.*;



import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ReportExportController {
    private final ReportExportService service;

    public ReportExportController(ReportExportService service) { this.service = service; }

    private static final String FARM = "/farms/{farm}/exports", PLATFORM = "/platform/exports";

    @GetMapping("/platform/report-permissions")
    public Object permissions() { return service.permissions(); }

    @PostMapping("/platform/report-permissions")
    public UUID permission(@RequestBody ReportExportRequests.Permit in) { return service.permission(in); }

    @GetMapping({FARM, PLATFORM})
    public Object list(@PathVariable(required = false) UUID farm) { return service.list(farm); }

    @PostMapping({FARM, PLATFORM})
    public UUID submit(@PathVariable(required = false) UUID farm, @RequestBody ReportExportRequests.Request input) { return service.submit(farm, input); }

    @PostMapping({FARM + "/{id}/generate", PLATFORM + "/{id}/generate"})
    public UUID generate(@PathVariable(required = false) UUID farm, @PathVariable UUID id) { return service.generate(farm, id); }

    @GetMapping({FARM + "/{id}/content", PLATFORM + "/{id}/content"})
    public ResponseEntity<byte[]> download(
            @PathVariable(required = false) UUID farm, @PathVariable UUID id,
            @RequestParam(defaultValue = "false") boolean blob) { return service.download(farm, id, blob); }
}
