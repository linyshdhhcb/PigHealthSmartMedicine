package com.linyi.pighealth.ai.service;

import com.linyi.pighealth.ai.vo.PortalAnswer;
import com.linyi.pighealth.knowledge.vo.PublicCatalogEntry;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import com.linyi.pighealth.system.security.Access;
import java.util.List;
import java.util.stream.Stream;

/** History only supplies links to public sources. No historical text is a model message. */
record PortalSources(List<PublicCatalogEntry> cards, List<PublicPassage> passages) {
    static final PortalSources EMPTY = new PortalSources(List.of(), List.of());
    record Stamp(String kind, String slug, String digest) {}

    PortalEvidence evidence() {
        return PortalEvidence.collect(cards, passages);
    }

    List<Stamp> stamps() {
        return evidence().sources().stream().map(s -> new Stamp(s.reference().kind(),
                s.reference().slug(), Access.digest(s.text()))).toList();
    }

    PortalSources citedBy(PortalAnswer answer) {
        var slugs = answer.references().stream().map(PortalAnswer.Reference::slug).toList();
        return new PortalSources(cards.stream().filter(c -> slugs.contains(c.slug())).toList(),
                passages.stream().filter(p -> slugs.contains(p.buildId() + "/" + p.chunkId())).toList());
    }

    PortalSources with(PortalSources other) {
        return new PortalSources(Stream.concat(cards.stream(), other.cards.stream()).distinct().limit(3).toList(),
                Stream.concat(passages.stream(), other.passages.stream()).distinct().limit(3).toList());
    }
}
