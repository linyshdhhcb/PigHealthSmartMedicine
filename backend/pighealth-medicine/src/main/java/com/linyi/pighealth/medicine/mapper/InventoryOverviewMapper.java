package com.linyi.pighealth.medicine.mapper;

import com.linyi.pighealth.medicine.vo.InventoryOverview.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface InventoryOverviewMapper {
    record ClockRow(OffsetDateTime asOf,String timezone){}
    record Period(UUID farm,String zone,LocalDate from,LocalDate to,OffsetDateTime start,OffsetDateTime end){}
    record GroupRow(UUID medicineEntryId,String title,String code,String unit,BigDecimal balance,BigDecimal usableBalance,BigDecimal prescriptionBalance,
        BigDecimal minimumBalance,long thresholdVersion,long lotCount,long expiredLotCount,long expiringLotCount,long unknownExpiryLotCount){}
    record LotRow(UUID id,UUID medicineEntryId,String title,String lotNo,String unit,LocalDate expiresOn,BigDecimal balance,String expiryStatus){}
    record ThresholdRow(UUID id,long rowVersion){}
    ClockRow clock(@Param("farm") UUID farm);
    List<GroupRow> groups(@Param("q") Period q);
    List<LotRow> lots(@Param("q") Period q);
    List<Trend> trend(@Param("q") Period q);
    List<UUID> medicine(@Param("entry") UUID entry);
    List<ThresholdRow> lockThreshold(@Param("farm") UUID farm,@Param("entry") UUID entry,@Param("unit") String unit);
    UUID insertThreshold(@Param("farm") UUID farm,@Param("entry") UUID entry,@Param("unit") String unit,@Param("minimum") BigDecimal minimum,@Param("actor") UUID actor);
    int updateThreshold(@Param("id") UUID id,@Param("previous") long previous,@Param("minimum") BigDecimal minimum,@Param("actor") UUID actor);
}
