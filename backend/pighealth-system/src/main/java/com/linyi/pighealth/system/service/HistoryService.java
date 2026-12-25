package com.linyi.pighealth.system.service;

import com.linyi.pighealth.system.dto.HistoryRequests.Filter;

import com.linyi.pighealth.system.security.Access;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.mapper.HistoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Transactional
public class HistoryService {
    private final HistoryMapper mapper;
    private final Access access;

    public HistoryService(HistoryMapper mapper, Access access) {
        this.mapper = mapper;
        this.access = access;
    }


    public Object history(UUID farm, Filter filter) {
        if (farm == null) access.platform();
        else access.farm(farm, false).manage();
        int limit = filter.limit() == null ? 20 : filter.limit();
        require(limit > 0 && limit <= 100, 400, "INVALID_REQUEST");
        var rows = mapper.findHistory(farm, filter, limit + 1);
        for (var row : rows) {
            row.put("reason", safeReason((String) row.get("reason")));
        }
        return page(rows, limit);
    }

    public static String safeReason(String reason) {
        if (reason != null
                && reason.matches(
                        "(?is).*(password|token|secret|bearer|密码|口令|邀请码|验证码|[A-Za-z0-9_-]{32,}).*"))
            return "[已隐藏]";
        return reason;
    }

    public static Object page(List<Map<String, Object>> rows, int limit) {
        boolean more = rows.size() > limit;
        if (more) rows.removeLast();
        Map<String, Object> result = new HashMap<>();
        result.put("items", rows);
        result.put("hasMore", more);
        result.put("nextCursor", more ? rows.getLast().get("id") : null);
        return result;
    }

    public List<Map<String, Object>> summary(Filter filter) {
        access.platform();
        return mapper.summarize(null, filter);
    }

}
