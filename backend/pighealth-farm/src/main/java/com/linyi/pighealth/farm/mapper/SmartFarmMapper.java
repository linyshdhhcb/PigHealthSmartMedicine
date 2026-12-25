package com.linyi.pighealth.farm.mapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SmartFarmMapper {
    record FarmRow(UUID id, String code, String name, String timezone, String status, OffsetDateTime asOf) {}
    record HouseRow(UUID id, String code, String name, boolean enabled) {}
    record PenRow(UUID id, UUID houseId, String code, String name, boolean enabled) {}
    record StockRow(UUID penId, UUID batchId, String batchCode, int count) {}
    record IncidentRow(UUID penId, UUID id, UUID batchId, String batchCode, String state,
                       OffsetDateTime occurredAt, OffsetDateTime receivedAt, String priority,
                       Integer affectedCount, boolean countUnknown) {}
    FarmRow farm(@Param("farm") UUID farm);
    List<HouseRow> houses(@Param("farm") UUID farm);
    List<PenRow> pens(@Param("farm") UUID farm);
    List<StockRow> stocks(@Param("farm") UUID farm);
    List<IncidentRow> activeIncidents(@Param("farm") UUID farm, @Param("actor") UUID actor);
    String constrainReadPlanning();
}
