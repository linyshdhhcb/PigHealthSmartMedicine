package com.linyi.pighealth.farm.service.impl;

import com.linyi.pighealth.farm.service.DashboardService;


import com.linyi.pighealth.farm.dto.DashboardRequests.Filter;
import com.linyi.pighealth.system.dto.InboxRequests;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.service.InboxService;

import com.linyi.pighealth.farm.mapper.DashboardMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class DashboardServiceImpl implements DashboardService {

    private final DashboardMapper mapper;
    private final Access access;
    private final InboxService inbox;

    private record Inspections(long total, long timely) {}
    private record Incidents(long total, long unassigned, long supplements) {}
    private record Acceptance(long total, long pending, Double median) {}
    private record Reviews(long total, long overdue) {}

    public DashboardServiceImpl(DashboardMapper mapper, Access access, InboxService inbox) {
        this.mapper = mapper;
        this.access = access;
        this.inbox = inbox;
    }

    @Override
    public Object platform() {
        access.platform();
        return Map.of(
                "tasks",
                inbox.list(null, "platform", false, null, new InboxRequests.Query("PENDING", null, null, 8)),
                "farms",
                mapper.farmStatuses(),
                "jobs",
                mapper.latestJobs());
    }

    @Override
    public Object load(UUID farm, Filter filter, String report, int page) {
        // Only the main dashboard needs pending tasks. Detailed reports authorize
        // directly and do not fetch the inbox.
        var home = report == null ? inbox.dashboard(farm) : null;
        var s = home == null ? access.farm(farm, false) : home.scope();
        // Restrict only this report transaction: the expanded readable-incident views
        // otherwise spend most of their latency searching equivalent join orders.
        mapper.constrainReadPlanning();
        require(page > 0 && page <= 1000000, 422, "INVALID_PAGE");
        ZoneId zone = ZoneId.of(mapper.timezone(farm));
        OffsetDateTime now = mapper.statementTime();
        LocalDate today = now.atZoneSameInstant(zone).toLocalDate(),
                to = filter.to() == null ? today : filter.to(),
                from = filter.from() == null ? to.minusDays(6) : filter.from();
        require(
                !from.isAfter(to)
                        && ChronoUnit.DAYS.between(from, to) < 366
                        && from.getYear() >= 1970
                        && to.getYear() < 9999,
                422,
                "INVALID_PERIOD");
        var start = from.atStartOfDay(zone).toOffsetDateTime();
        var end = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        var q = new DashboardMapper.Parameters(farm, s.user().id(), s.manager(), filter.houseId(),
                start, end, now, zone.getId(), from, to);
        var houses = mapper.houses(q);
        require(
                filter.houseId() == null
                        || houses.stream().anyMatch(h -> filter.houseId().equals(h.get("id"))),
                404,
                "NOT_FOUND");
        var response = new LinkedHashMap<String, Object>();
        response.put("from", from);
        response.put("to", to);
        response.put("timezone", zone.getId());
        response.put("start", start);
        response.put("end", end);
        response.put("asOf", now);
        response.put("houseId", filter.houseId());
        if ("trends".equals(report)) {
            s.manage();
            access.requireWeb(s.user());
            response.put("items", mapper.trends(q));
            return response;
        }
        if (report != null) {
            switch (report) {
                case "inspections", "incidents", "acceptance", "reviews" -> {}
                case "review-dates" -> {
                    s.manage();
                    access.requireWeb(s.user());
                }
                default -> throw new IllegalArgumentException();
            }
            response.put("total", mapper.reportCount(q, report));
            response.put("items", mapper.reportItems(q, report, (page - 1) * 20));
            return response;
        }
        var links = new LinkedHashMap<String, String>();
        String query =
                "?from="
                        + from
                        + "&to="
                        + to
                        + (filter.houseId() == null ? "" : "&houseId=" + filter.houseId());
        for (String name : List.of("inspections", "incidents", "acceptance", "reviews")) {
            links.put(name, "/api/v1/farms/" + farm + "/reports/" + name + query);
        }
        response.put("details", links);
        response.put("houses", houses);
        response.put("tasks", home.tasks());
        var metrics = mapper.summary(q);
        response.put("inspections", new Inspections(metrics.inspections(), metrics.timely()));
        response.put("incidents", new Incidents(metrics.waiting(), metrics.unassigned(), metrics.supplements()));
        response.put("acceptance", new Acceptance(metrics.accepted(), metrics.pending(), metrics.median()));
        response.put("reviews", new Reviews(metrics.reviews(), metrics.overdue()));
        return response;
    }
}
