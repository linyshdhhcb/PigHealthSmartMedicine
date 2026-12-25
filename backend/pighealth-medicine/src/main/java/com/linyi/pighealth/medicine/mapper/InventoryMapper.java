package com.linyi.pighealth.medicine.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Farm-scoped inventory persistence; business authorization remains in InventoryService. */
@Mapper
public interface InventoryMapper {
    List<Map<String,Object>> findMedicines();
    List<Map<String,Object>> findLots(@Param("farm") UUID farm);
    List<Map<String,Object>> findLot(@Param("farm") UUID farm, @Param("lot") UUID lot);
    List<Map<String,Object>> findEvents(@Param("farm") UUID farm, @Param("lot") UUID lot, @Param("before") long before);
    List<Map<String,Object>> findPublishedEntry(@Param("revision") UUID revision);
    List<Map<String,Object>> findLotByNaturalKey(@Param("farm") UUID farm, @Param("entry") UUID entry, @Param("lotNo") String lotNo);
    UUID insertLot(@Param("farm") UUID farm, @Param("entry") UUID entry, @Param("revision") UUID revision,
            @Param("lotNo") String lotNo, @Param("unit") String unit, @Param("expiresOn") LocalDate expiresOn);
    List<Map<String,Object>> lockLot(@Param("farm") UUID farm, @Param("lot") UUID lot);
    List<Map<String,Object>> findOriginalEvent(@Param("farm") UUID farm, @Param("lot") UUID lot, @Param("event") UUID event);
    UUID insertEvent(@Param("farm") UUID farm, @Param("lot") UUID lot, @Param("actor") UUID actor,
            @Param("kind") String kind, @Param("delta") BigDecimal delta, @Param("balance") BigDecimal balance,
            @Param("version") long version, @Param("reason") String reason, @Param("reversed") UUID reversed);
    int updateBalance(@Param("balance") BigDecimal balance, @Param("version") long version,
            @Param("farm") UUID farm, @Param("lot") UUID lot, @Param("previousVersion") long previousVersion);
}
