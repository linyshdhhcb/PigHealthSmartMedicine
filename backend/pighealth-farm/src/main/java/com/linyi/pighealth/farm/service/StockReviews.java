package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.farm.dto.FarmRequests;
import com.linyi.pighealth.farm.dto.StockReviewRequests.Decision;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.security.Access;

import com.linyi.pighealth.farm.mapper.StockReviewsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class StockReviews {
    private final StockReviewsMapper mapper;
    private final Access access;

    public StockReviews(StockReviewsMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }


    private Access.Scope manager(UUID farm, boolean write) {
        var s = access.farm(farm, write);
        s.manage();
        access.requireWeb(s.user());
        return s;
    }

    public Object list(UUID farm) {
        manager(farm, false);
        return mapper.findReviews(farm);
    }

    public UUID request(UUID farm, UUID event, FarmRequests.Correction body) {
        var s = manager(farm, true);
        long expected = access.version();
        String reason = field(body.reason(), 240);
        require(body.count() != null && body.count() >= 0, 422, "INVALID_MOVEMENT");
        return access.command(
                s.user(),
                farm,
                List.of(event, expected, body.count()),
                reason,
                () -> {
                    var rows =
                            mapper.findMovement(farm, event);
                    require(!rows.isEmpty(), 404, "NOT_FOUND");
                    var first = rows.getFirst();
                    require((long) first.get("version") == expected, 412, "VERSION_MISMATCH");
                    int previous = (int) first.get("effective_count");
                    require(
                            previous > 0 && previous != body.count(),
                            409,
                            "STOCK_ALREADY_CORRECTED");
                    require(
                            rows.stream().noneMatch(r -> r.get("archived_at") != null)
                                    && rows.stream().anyMatch(r -> (boolean) r.get("conflict")),
                            409,
                            "REVIEW_NOT_APPLICABLE");
                    var id =
                            mapper.insertReview(farm, event, s.user().id(), previous, body.count(), reason);
                    require(id != null, 409, "REVIEW_PENDING");
                    mapper.insertReviewWork(farm, id);
                    return id;
                });
    }

    public UUID resolve(UUID farm, UUID id, Decision body) {
        var s = manager(farm, true);
        long expected = access.version();
        String reason = field(body.reason(), 240);
        require(
                "VERIFIED".equals(body.status()) || "DISMISSED".equals(body.status()),
                422,
                "DOMAIN_VALIDATION");
        require(body.snapshot() != null, 422, "DOMAIN_VALIDATION");
        return access.command(
                s.user(),
                farm,
                List.of(id, expected, body.status(), body.snapshot()),
                reason,
                () -> {
                    var rows =
                            mapper.lockReview(farm, id);
                    require(!rows.isEmpty(), 404, "NOT_FOUND");
                    var r = rows.getFirst();
                    require(
                            (long) r.get("row_version") == expected
                                    && "OPEN".equals(r.get("status"))
                                    && body.snapshot().equals(r.get("snapshot")),
                            412,
                            "VERSION_MISMATCH");
                    mapper.resolveReview(body.status(), s.user().id(), reason, body.snapshot(), id, farm);
                    require(
                            mapper.closeReviewWork(reason, farm, id)
                                    == 1,
                            409,
                            "TASK_STATE");
                    return id;
                });
    }
}
