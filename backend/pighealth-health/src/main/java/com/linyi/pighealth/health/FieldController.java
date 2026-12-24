package com.linyi.pighealth.health;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
class FieldController {
    private final RecordService records;
    private final IncidentService incidents;
    private final EvidenceStore files;

    FieldController(RecordService records, IncidentService incidents, EvidenceStore files) {
        this.records = records;
        this.incidents = incidents;
        this.files = files;
    }

    @GetMapping("/inspection-records")
    Object list(@PathVariable UUID farm) {
        return records.records(farm);
    }

    @PostMapping("/inspection-tasks/{id}/submit")
    Object submit(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody RecordService.Submission body) {
        return records.submit(farm, id, body);
    }

    @PostMapping("/inspection-records/{id}/corrections")
    UUID correct(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody RecordService.Correction body) {
        return records.correct(farm, id, body);
    }

    @GetMapping("/submissions/{id}")
    Object result(@PathVariable UUID farm, @PathVariable UUID id) {
        return records.result(farm, id);
    }

    @GetMapping("/incidents")
    Object incidents(@PathVariable UUID farm) {
        return incidents.list(farm);
    }

    @GetMapping("/incidents/{id}")
    Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return incidents.detail(farm, id);
    }

    @PostMapping("/incidents")
    Object report(@PathVariable UUID farm, @RequestBody IncidentService.Report body) {
        var row = incidents.report(farm, body);
        return ResponseEntity.created(
                        java.net.URI.create(
                                "/api/v1/farms/" + farm + "/incidents/" + row.get("id")))
                .eTag(row.get("rowVersion").toString())
                .body(row);
    }

    @PostMapping("/incidents/{id}/{action:assign|supplements}")
    UUID change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody IncidentService.Change body) {
        return incidents.change(farm, id, action, body);
    }

    @GetMapping("/vet-shifts")
    Object shifts(@PathVariable UUID farm) {
        return incidents.shifts(farm);
    }

    @PostMapping("/vet-shifts")
    UUID shift(@PathVariable UUID farm, @RequestBody IncidentService.Shift body) {
        return incidents.schedule(farm, body);
    }

    @PostMapping("/vet-shifts/{id}/cancel")
    UUID cancel(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestBody InspectionService.Action body) {
        return incidents.cancel(farm, id, body.reason());
    }

    @PostMapping(value = "/files", params = "!knowledge")
    Object upload(@PathVariable UUID farm, @RequestParam("file") MultipartFile file)
            throws IOException, NoSuchAlgorithmException {
        return files.upload(farm, file);
    }

    @GetMapping("/files/{id}/content")
    ResponseEntity<byte[]> content(@PathVariable UUID farm, @PathVariable UUID id) {
        return files.content(farm, id);
    }
}
