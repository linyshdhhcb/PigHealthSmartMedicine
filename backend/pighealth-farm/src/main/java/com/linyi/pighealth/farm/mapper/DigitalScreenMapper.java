package com.linyi.pighealth.farm.mapper;

import com.linyi.pighealth.farm.vo.DigitalScreenSnapshot.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DigitalScreenMapper {
    record Period(UUID farm, String zone, LocalDate from, LocalDate to, OffsetDateTime start, OffsetDateTime end) {}
    record PreventionRow(long activePlans, long activeTargets, long overdueTargets,
        long dueTargets, long targetCount, long completedCount) {}
    record MedicineRow(long lotCount, long inStockLotCount, long emptyLotCount,
        long expiredLotCount, long expiringLotCount, long unknownExpiryLotCount, long medicineCount,
        long movementsInPeriod) {}
    List<TrendDay> trend(@Param("q") Period q);
    PreventionRow prevention(@Param("q") Period q);
    List<PhaseCount> casePhases(@Param("farm") UUID farm);
    MedicineRow medicine(@Param("q") Period q);
    List<UnitStock> medicineUnits(@Param("farm") UUID farm);
}
