package com.linyi.pighealth.system;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.servlet.HandlerMapping;

@Service
public class FailureAudit {
    private final JdbcTemplate db;

    FailureAudit(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(HttpServletRequest req, int status, String code) {
        Object route = req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (route == null || !route.toString().startsWith("/api/v1/")) return;
        // Never trust path ids or request bodies as evidence of identity or space.
        db.update(
                """
                insert into audit_event(actor,farm_id,action,reason,request_id,outcome)
                values ((select id from account where id=?),(select id from farm where id=?),?,?,?,?)
                """,
                req.getAttribute("verifiedActor"),
                req.getAttribute("verifiedFarm"),
                req.getMethod() + " " + route,
                code,
                req.getAttribute("requestId"),
                status == 401 || status == 403 || status == 404 ? "DENIED" : "FAILED");
    }
}
