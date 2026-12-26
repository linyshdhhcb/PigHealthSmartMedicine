package com.linyi.pighealth.knowledge.service;

import static com.linyi.pighealth.system.exception.ApiError.require;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.knowledge.vo.PublicCatalogEntry;
import java.io.IOException;
import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Publishing a revision to farm members never makes it a visitor resource. */
@Service
public class PublicCatalog {
    private static final Set<String> KINDS = Set.of("DISEASE", "MEDICINE");
    private final List<PublicCatalogEntry> entries;

    public PublicCatalog(ObjectMapper mapper) throws IOException {
        try (var stream = PublicCatalog.class.getResourceAsStream("/portal/catalog.json")) {
            if (stream == null) throw new IllegalStateException("Missing public catalog");
            PublicCatalogEntry[] cards = mapper.readerFor(PublicCatalogEntry[].class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readValue(stream);
            entries = List.of(cards);
        }
        var slugs = new HashSet<String>();
        for (var card : entries) {
            var source = URI.create(card.sourceUrl());
            if (!KINDS.contains(card.kind()) || !card.slug().matches("[a-z0-9]+(-[a-z0-9]+)*")
                    || !slugs.add(card.slug()) || card.title().isBlank() || card.category().isBlank()
                    || card.summary().isBlank() || card.cautions().isBlank() || card.source().isBlank()
                    || card.aliases().stream().anyMatch(String::isBlank)
                    || !"https".equals(source.getScheme()) || source.getHost() == null
                    || source.getUserInfo() != null) {
                throw new IllegalStateException("Invalid public catalog entry");
            }
        }
    }

    public List<PublicCatalogEntry> entries() {
        return entries;
    }

    public List<PublicCatalogEntry> list(String kind) {
        require(kind != null && KINDS.contains(kind), 422, "INVALID_CODE");
        return entries.stream().filter(entry -> entry.kind().equals(kind)).toList();
    }
}
