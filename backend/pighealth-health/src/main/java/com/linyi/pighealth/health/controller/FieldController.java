package com.linyi.pighealth.health.controller;

import com.linyi.pighealth.health.dto.IncidentRequests;
import com.linyi.pighealth.health.dto.InspectionRequests;
import com.linyi.pighealth.health.dto.RecordRequests;

import com.linyi.pighealth.health.service.EvidenceStore;
import com.linyi.pighealth.health.service.IncidentService;
import com.linyi.pighealth.health.service.RecordService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class FieldController {
    private final RecordService records;
    private final IncidentService incidents;
    private final EvidenceStore files;

    public FieldController(RecordService records, IncidentService incidents, EvidenceStore files) {
        this.records = records;
        this.incidents = incidents;
        this.files = files;
    }

    @GetMapping("/inspection-records")
    public Object list(@PathVariable UUID farm) {
        return records.records(farm);
    }

    @PostMapping("/inspection-tasks/{id}/submit")
    public Object submit(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody RecordRequests.Submission body) {
        return records.submit(farm, id, body);
    }

    @PostMapping("/inspection-records/{id}/corrections")
    public UUID correct(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody RecordRequests.Correction body) {
        return records.correct(farm, id, body);
    }

    @GetMapping("/submissions/{id}")
    public Object result(@PathVariable UUID farm, @PathVariable UUID id) {
        return records.result(farm, id);
    }

    @GetMapping("/incidents")
    public Object incidents(@PathVariable UUID farm) {
        return incidents.list(farm);
    }

    @GetMapping("/incidents/{id}")
    public Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return incidents.detail(farm, id);
    }

    @PostMapping("/incidents")
    public Object report(@PathVariable UUID farm, @RequestBody IncidentRequests.Report body) {
        var row = incidents.report(farm, body);
        return ResponseEntity.created(
                        java.net.URI.create(
                                "/api/v1/farms/" + farm + "/incidents/" + row.get("id")))
                .eTag(row.get("rowVersion").toString())
                .body(row);
    }

    @PostMapping("/incidents/{id}/withdraw")
    public UUID withdraw(@PathVariable UUID farm, @PathVariable UUID id,
            @RequestBody IncidentRequests.Change body) {
        return incidents.withdraw(farm, id, body.reason());
    }

    @PostMapping("/incidents/{id}/{action:assign|supplements}")
    public UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody IncidentRequests.Change body) {
        return incidents.change(farm, id, action, body);
    }

    @GetMapping("/vet-shifts")
    Object shifts(@PathVariable UUID farm) {
        return incidents.shifts(farm);
    }

    @PostMapping("/vet-shifts")
    UUID shift(@PathVariable UUID farm, @RequestBody IncidentRequests.Shift body) {
        return incidents.schedule(farm, body);
    }

    @PostMapping("/vet-shifts/{id}/cancel")
    public UUID cancel(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody InspectionRequests.Action body) {
        return incidents.cancel(farm, id, body.reason());
    }

    @PostMapping(value = "/files", params = "!knowledge")
    public Object upload(@PathVariable UUID farm, @RequestParam("file") MultipartFile file)
            throws IOException, NoSuchAlgorithmException {
        return files.upload(farm, file);
    }

    @GetMapping("/files/{id}/content")
    public ResponseEntity<byte[]> content(@PathVariable UUID farm, @PathVariable UUID id) {
        return files.content(farm, id);
    }
}
