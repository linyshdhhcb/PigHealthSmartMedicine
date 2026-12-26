package com.linyi.pighealth.knowledge.vo;

import java.util.List;

/** Explicit public projection shared by the visitor directory and the signed-in guide. */
public record PublicCatalogEntry(
        String kind,
        String slug,
        String title,
        String category,
        List<String> aliases,
        String summary,
        String cautions,
        String source,
        String sourceUrl) {
    public PublicCatalogEntry {
        aliases = List.copyOf(aliases);
    }
}
