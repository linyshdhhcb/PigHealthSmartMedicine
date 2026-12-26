package com.linyi.pighealth.knowledge.controller;

import com.linyi.pighealth.knowledge.service.PublicCatalog;
import com.linyi.pighealth.knowledge.vo.PublicCatalogEntry;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PublicCatalogController {
    private final PublicCatalog catalog;

    public PublicCatalogController(PublicCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/v1/public/catalog")
    public List<PublicCatalogEntry> list(@RequestParam("kind") String kind) {
        return catalog.list(kind);
    }
}
