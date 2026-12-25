package com.linyi.pighealth.ai.controller;

import com.linyi.pighealth.ai.dto.KnowledgeSearchRequests;
import com.linyi.pighealth.ai.vo.KnowledgeSearchResponses;

import com.linyi.pighealth.ai.service.KnowledgeSearch;

import com.linyi.pighealth.system.security.Access;

import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
public class SearchController {
    private final KnowledgeSearch search;
    private final Access access;
    private final TransactionTemplate tx;

    public SearchController(KnowledgeSearch search, Access access, TransactionTemplate tx) {
        this.search = search;
        this.access = access;
        this.tx = tx;
    }

    @PostMapping("/api/v1/farms/{farm}/knowledge-search")
    public KnowledgeSearchResponses.Result search(
            @PathVariable UUID farm, @RequestBody KnowledgeSearchRequests.Query input) {
        var reader =
                tx.execute(
                        s -> {
                            var user = access.farm(farm, false).user();
                            access.audit(user, farm, "KNOWLEDGE_SEARCH", farm, null);
                            return KnowledgeSearch.Reader.of(user, input.publicOnly());
                        });
        return search.search(reader, input);
    }
}
