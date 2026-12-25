package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.farm.dto.AdvancedAnalyticsRequests.Filter;
import com.linyi.pighealth.farm.mapper.AdvancedAnalyticsMapper;
import com.linyi.pighealth.farm.mapper.DashboardMapper;
import com.linyi.pighealth.farm.vo.AdvancedAnalyticsSnapshot;
import com.linyi.pighealth.system.security.Access;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import static com.linyi.pighealth.system.exception.ApiError.*;

@Service
@Transactional(isolation=Isolation.REPEATABLE_READ)
public class AdvancedAnalyticsService {
    private final Access access;
    private final AdvancedAnalyticsMapper mapper;
    private final DashboardMapper dashboard;
    public AdvancedAnalyticsService(Access access,AdvancedAnalyticsMapper mapper,DashboardMapper dashboard) {
        this.access=access; this.mapper=mapper; this.dashboard=dashboard;
    }
    public AdvancedAnalyticsSnapshot load(UUID farm,Filter filter) {
        var scope=access.farm(farm,false);
        scope.manage();
        access.requireWeb(scope.user());
        ZoneId zone=ZoneId.of(dashboard.timezone(farm));
        OffsetDateTime now=dashboard.statementTime();
        LocalDate today=now.atZoneSameInstant(zone).toLocalDate(),
            to=filter.to()==null?today:filter.to(), from=filter.from()==null?to.minusDays(6):filter.from();
        require(!from.isAfter(to)&&!to.isAfter(today)&&from.getYear()>=1970&&ChronoUnit.DAYS.between(from,to)<366,
            422,"INVALID_PERIOD");
        require(filter.houseId()==null||mapper.houseExists(farm,filter.houseId()),404,"NOT_FOUND");
        var pens=mapper.pens(farm,filter.houseId());
        require(filter.penId()==null||pens.stream().anyMatch(p->p.id().equals(filter.penId())),404,"NOT_FOUND");
        var q=new AdvancedAnalyticsMapper.Query(farm,filter.houseId(),filter.penId(),from,to,
          from.atStartOfDay(zone).toOffsetDateTime(),to.plusDays(1).atStartOfDay(zone).toOffsetDateTime(),now,zone.getId());
        return new AdvancedAnalyticsSnapshot(from,to,zone.getId(),now,filter.houseId(),filter.penId(),pens,
            mapper.daily(q),mapper.diseases(q),mapper.efficiency(q));
    }
}
