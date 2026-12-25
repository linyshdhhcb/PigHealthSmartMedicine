package com.linyi.pighealth.farm.mapper;
import com.linyi.pighealth.farm.vo.AdvancedAnalyticsSnapshot.*;
import java.time.*;
import java.util.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AdvancedAnalyticsMapper {
    record Query(UUID farm, UUID house, UUID pen, LocalDate first, LocalDate last,
       OffsetDateTime start, OffsetDateTime end, OffsetDateTime now, String zone) {}
    List<Pen> pens(@Param("farm") UUID farm,@Param("house") UUID house);
    boolean houseExists(@Param("farm") UUID farm,@Param("house") UUID house);
    List<Day> daily(@Param("q") Query query);
    List<Disease> diseases(@Param("q") Query query);
    List<Efficiency> efficiency(@Param("q") Query query);
}
