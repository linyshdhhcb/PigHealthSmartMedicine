package com.linyi.pighealth.ai;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.Access;
import com.linyi.pighealth.system.ApiError;

import com.linyi.pighealth.ai.mapper.BusinessFactsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
class BusinessFacts {
    private final BusinessFactsMapper mapper;
    private final Access access;

    BusinessFacts(BusinessFactsMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }

    @Transactional
    public Object houses(UUID farm) {
        var u = access.farm(farm, false);
        return mapper.findHouses(farm, u.manager(), u.user().id());
    }

    void capture(UUID conversation, UUID message, boolean clinical) {
        int n = mapper.capture(conversation, message, clinical);
        require(n == 1, 409, "FACTS_UNAVAILABLE");
    }

    record Evidence(boolean clinical, String json) {}

    Evidence read(UUID message, boolean live) {
        var list =
                mapper.findLiveFacts(message, live);
        if (!list.isEmpty()) { var row = list.getFirst(); return new Evidence((boolean)row.get("clinical"), (String)row.get("json")); }
        require(
                mapper.findEvidence(message)
                        .isEmpty(),
                409,
                "FACTS_CHANGED");
        return null;
    }

    Object citation(UUID message, UUID farm, UUID user) {
        return mapper.findCitation(message, farm, user)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }
}
