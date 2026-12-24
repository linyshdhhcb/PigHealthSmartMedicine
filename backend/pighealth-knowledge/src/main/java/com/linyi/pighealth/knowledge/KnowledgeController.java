package com.linyi.pighealth.knowledge;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/platform", "/api/v1/farms/{farm}"})
class KnowledgeController {
    private final KnowledgeService service;

    KnowledgeController(KnowledgeService service) {
        this.service = service;
    }

    @PostMapping(value = "/files", params = "knowledge")
    Object upload(@PathVariable(required = false) UUID farm, @RequestParam MultipartFile file)
            throws java.io.IOException {
        return service.upload(farm, file);
    }

    @GetMapping("/knowledge-files/{id}/content")
    ResponseEntity<byte[]> content(
            @PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        return service.download(farm, id);
    }

    @GetMapping("/knowledge-bases")
    Object list(@PathVariable(required = false) UUID farm) {
        return service.bases(farm);
    }

    @PostMapping("/knowledge-bases")
    UUID create(
            @PathVariable(required = false) UUID farm, @RequestBody KnowledgeService.Base body) {
        return service.create(farm, body);
    }

    @GetMapping("/knowledge-bases/{id}/revisions")
    Object list(@PathVariable(required = false) UUID farm, @PathVariable UUID id) {
        return service.revisions(farm, id);
    }

    @PostMapping("/knowledge-bases/{id}/revisions")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Object register(
            @PathVariable(required = false) UUID farm,
            @PathVariable UUID id,
            @RequestBody KnowledgeService.Revision body) {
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
