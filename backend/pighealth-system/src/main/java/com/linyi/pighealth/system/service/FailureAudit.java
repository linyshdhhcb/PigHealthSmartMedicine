package com.linyi.pighealth.system.service;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

import com.linyi.pighealth.system.mapper.FailureAuditMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.servlet.HandlerMapping;

@Service
public class FailureAudit {
    private final FailureAuditMapper mapper;

    public FailureAudit(FailureAuditMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(HttpServletRequest req, int status, String code) {
        Object route = req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (route == null || !route.toString().startsWith("/api/v1/")) return;
        // Never trust path ids or request bodies as evidence of identity or space.
        mapper.recordFailure((UUID) req.getAttribute("verifiedActor"), (UUID) req.getAttribute("verifiedFarm"), req.getMethod() + " " + route, code, (UUID) req.getAttribute("requestId"), status == 401 || status == 403 || status == 404 ? "DENIED" : "FAILED");
    }
}
