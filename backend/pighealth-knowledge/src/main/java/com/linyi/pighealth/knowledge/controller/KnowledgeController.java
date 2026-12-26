package com.linyi.pighealth.knowledge.controller;

import com.linyi.pighealth.knowledge.storage.KnowledgeFormats;
import com.linyi.pighealth.knowledge.dto.KnowledgeRequests;

import com.linyi.pighealth.knowledge.service.KnowledgeService;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/platform", "/api/v1/farms/{farm}"})
public class KnowledgeController {
    private final KnowledgeService service;

    public KnowledgeController(KnowledgeService service) {
        this.service = service;
    }

    @PostMapping(value = "/files", params = "knowledge")
    public Object upload(@PathVariable(required = false) UUID farm, @RequestParam MultipartFile file)
            throws java.io.IOException {
        return service.upload(farm, file);
    }

    @GetMapping("/knowledge-files/{id}/content")
    public ResponseEntity<?> content(
            @PathVariable(required = false) UUID farm, @PathVariable UUID id,
            @RequestParam(defaultValue = "false") boolean preview,
            @RequestParam(defaultValue = "binary") String encoding) {
        return service.download(farm, id, preview, encoding);
    }

    @GetMapping("/knowledge-formats")
    public KnowledgeFormats.Manifest formats(
            @PathVariable(required = false) UUID farm) {
        return service.formats(farm);
    }

    @GetMapping("/knowledge-bases")
    public Object list(@PathVariable(required = false) UUID farm) {
        return service.bases(farm);
    }

    @PostMapping("/knowledge-bases")
    public UUID create(
            @PathVariable(required = false) UUID farm, @RequestBody KnowledgeRequests.Base body) {
        return service.create(farm, body);
    }

    @PostMapping("/knowledge-revisions/{id}/metadata")
    public UUID metadata(@PathVariable(required=false) UUID farm, @PathVariable UUID id,
            @RequestBody KnowledgeRequests.Metadata input) {
        return service.metadata(farm, id, input);
    }

    @GetMapping("/knowledge-bases/{id}/revisions")
    public Object list(@PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        return service.revisions(farm, id);
    }

    @PostMapping("/knowledge-bases/{id}/revisions")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Object register(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID id,
            @RequestBody KnowledgeRequests.Revision body) {
        return service.register(farm, id, body);
    }

    @GetMapping("/index-jobs/{id}")
    Object job(@PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        return service.job(farm, id);
    }

    @PostMapping("/index-jobs/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Object retry(@PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        return service.retry(farm, id);
    }
}
