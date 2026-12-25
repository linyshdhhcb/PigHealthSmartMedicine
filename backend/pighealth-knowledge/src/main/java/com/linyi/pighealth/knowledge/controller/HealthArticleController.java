package com.linyi.pighealth.knowledge.controller;

import com.linyi.pighealth.knowledge.dto.ArticleRequests.Edit;
import com.linyi.pighealth.knowledge.dto.ArticleRequests.Transition;
import com.linyi.pighealth.knowledge.service.HealthArticleService;
import com.linyi.pighealth.knowledge.vo.ArticleViews.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class HealthArticleController {
    private final HealthArticleService service;

    public HealthArticleController(HealthArticleService service) { this.service = service; }

    @PostMapping(value="/platform/articles/images", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public HealthArticleService.Upload upload(@RequestParam("file") MultipartFile file) { return service.upload(file); }

    @GetMapping("/platform/articles/images/{imageId}/content")
    public ResponseEntity<byte[]> platformImage(@PathVariable UUID imageId) { return media(service.platformImage(imageId)); }

    @GetMapping("/farms/{farm}/articles/{id}/images/{imageId}/content")
    public ResponseEntity<byte[]> farmImage(@PathVariable UUID farm, @PathVariable UUID id, @PathVariable UUID imageId) {
        return media(service.farmImage(farm,id,imageId));
    }

    private ResponseEntity<byte[]> media(HealthArticleService.Media media) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(media.contentType()))
                .header("Cache-Control","private, no-store").header("X-Content-Type-Options","nosniff")
                .header("Content-Security-Policy","default-src 'none'; sandbox").body(media.bytes());
    }

    @GetMapping("/platform/articles")
    public Page platform(@RequestParam(defaultValue="") String query, @RequestParam(defaultValue="") String category,
                         @RequestParam(defaultValue="") String status, @RequestParam(defaultValue="1") int page,
                         @RequestParam(defaultValue="20") int size) {
        return service.platformList(query, category, status, page, size);
    }

    @GetMapping("/platform/articles/{id}")
    public Detail platformDetail(@PathVariable UUID id) { return service.platformDetail(id); }

    @PostMapping("/platform/articles")
    @ResponseStatus(HttpStatus.CREATED)
    public UUID create(@RequestBody Edit edit) { return service.create(edit); }

    @PutMapping("/platform/articles/{id}")
    public UUID edit(@PathVariable UUID id, @RequestBody Edit edit) { return service.edit(id, edit); }

    @PostMapping("/platform/articles/{id}/{action:publish|withdraw|archive|restore}")
    public UUID transition(@PathVariable UUID id, @PathVariable String action, @RequestBody Transition transition) {
        return service.transition(id, action, transition.reason());
    }

    @GetMapping("/farms/{farm}/articles")
    public Page published(@PathVariable UUID farm, @RequestParam(defaultValue="") String query,
                          @RequestParam(defaultValue="") String category, @RequestParam(defaultValue="1") int page,
                          @RequestParam(defaultValue="20") int size) {
        return service.farmList(farm, query, category, page, size);
    }

    @GetMapping("/farms/{farm}/articles/{id}")
    public Detail publishedDetail(@PathVariable UUID farm, @PathVariable UUID id) { return service.farmDetail(farm, id); }
}
