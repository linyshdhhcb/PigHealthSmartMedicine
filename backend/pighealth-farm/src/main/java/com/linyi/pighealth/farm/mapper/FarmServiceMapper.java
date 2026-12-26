package com.linyi.pighealth.farm.mapper;

import com.linyi.pighealth.farm.vo.HouseVO;
import com.linyi.pighealth.farm.vo.StockLedger;

import com.linyi.pighealth.farm.entity.BatchBalanceEntity;

import java.util.*;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FarmServiceMapper {
    List<HouseVO> findHouses(@Param("farm") UUID farm);
    List<Map<String,Object>> findPens(@Param("farm") UUID farm);
    List<Map<String,Object>> findBalances(@Param("farm") UUID farm);
    List<Map<String,Object>> findBatches(@Param("farm") UUID farm);
    List<UUID> findBatch(@Param("farm") UUID farm, @Param("batch") UUID batch);
    List<OffsetDateTime> findCursorTime(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("cursor") UUID cursor);
    List<StockLedger.Entry> findLedger(@Param("farm") UUID farm, @Param("cursor") UUID cursor,
            @Param("event") UUID event, @Param("limit") int limit);
    List<StockLedger.ExitTotal> exitTotals(@Param("farm") UUID farm);
    List<UUID> findEnabledHouse(@Param("farm") UUID farm, @Param("id") UUID id);
    UUID insertBatch(@Param("farm") UUID farm, @Param("code") String code);
    UUID insertHouse(@Param("farm") UUID farm, @Param("code") String code, @Param("name") String name);
    UUID insertPen(@Param("farm") UUID farm, @Param("house") UUID house, @Param("code") String code, @Param("name") String name);
    List<UUID> findBlockerBatch(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Map<String,Object>> findPendingDependencies(@Param("farm") UUID farm, @Param("id") UUID id);
    List<Integer> findRemainingStock(@Param("farm") UUID farm, @Param("id") UUID id);
    int finishPausedPlans(@Param("farm") UUID farm, @Param("id") UUID id);
    int archiveBatch(@Param("id") UUID id, @Param("version") long version);
    List<Integer> findActivePens(@Param("id") UUID id);
    List<Integer> findPenStock(@Param("id") UUID id);
    UUID findParentHouse(@Param("id") UUID id);
    List<UUID> findRegisteredAnimals(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen);
    List<Integer> findCurrentCounts(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("version") long version);
    UUID insertStockEvent(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("type") String type,
            @Param("reason") String reason, @Param("occurredAt") OffsetDateTime occurredAt, @Param("category") String category);
    int closeAssignment(@Param("event") UUID event, @Param("animal") UUID animal, @Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen);
    int openAssignment(@Param("animal") UUID animal, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("event") UUID event);
    int updateAnimalStatus(@Param("status") String status, @Param("animal") UUID animal, @Param("farm") UUID farm);
    List<Map<String,Object>> lockCorrectionEntries(@Param("farm") UUID farm, @Param("original") UUID original);
    List<UUID> findDepartedAnimals(@Param("farm") UUID farm, @Param("original") UUID original);
    UUID insertCorrection(@Param("farm") UUID farm, @Param("actor") UUID actor, @Param("reason") String reason, @Param("original") UUID original, @Param("count") int count, @Param("version") long version);
    int closeCorrectedAssignment(@Param("event") UUID event, @Param("original") UUID original);
    int restoreAssignments(@Param("event") UUID event, @Param("original") UUID original);
    int restoreAnimals(@Param("original") UUID original);
    List<UUID> findValidPosition(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen);
    int initializeBalance(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen);
    BatchBalanceEntity lockBalance(@Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen);
    int updateBalance(@Param("next") long next, @Param("farm") UUID farm, @Param("batch") UUID batch, @Param("pen") UUID pen);
    int insertStockEntry(@Param("farm") UUID farm, @Param("event") UUID event, @Param("batch") UUID batch, @Param("pen") UUID pen, @Param("delta") int delta, @Param("next") long next);
    List<Map<String,Object>> findLocations(@Param("farm") UUID farm, @Param("batch") UUID batch,
            @Param("at") OffsetDateTime at, @Param("cursor") UUID cursor,
            @Param("cursorTime") OffsetDateTime cursorTime, @Param("limit") int limit);
    List<UUID> findSite(@Param("table") String table, @Param("farm") UUID farm, @Param("id") UUID id);
    int updateSiteEnabled(@Param("table") String table, @Param("enabled") boolean enabled,
            @Param("id") UUID id, @Param("version") long version);
}
