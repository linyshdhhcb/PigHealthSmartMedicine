package com.linyi.pighealth.medicine.mapper;

import com.linyi.pighealth.medicine.entity.MedicineStockLotEntity;

import com.linyi.pighealth.medicine.vo.OriginalStockEventVO;

import com.linyi.pighealth.medicine.vo.MedicineEventVO;

import com.linyi.pighealth.medicine.vo.MedicineLotVO;

import com.linyi.pighealth.medicine.vo.MedicineOptionVO;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Farm-scoped inventory persistence; business authorization remains in InventoryService. */
@Mapper
public interface InventoryMapper {
    List<com.linyi.pighealth.medicine.vo.SupplyReceipt> receipts(@Param("farm") UUID farm, @Param("lot") UUID lot);
    int supply(@Param("farm") UUID farm, @Param("lot") UUID lot, @Param("event") UUID event,
            @Param("receipt") UUID receipt, @Param("actor") UUID actor,
            @Param("supplier") String supplier, @Param("reference") String reference);
    int recall(@Param("farm") UUID farm, @Param("lot") UUID lot, @Param("reason") String reason);
    List<MedicineOptionVO> findMedicines();
    List<MedicineLotVO> findLots(@Param("farm") UUID farm);
    List<UUID> findLot(@Param("farm") UUID farm, @Param("lot") UUID lot);
    List<MedicineEventVO> findEvents(@Param("farm") UUID farm, @Param("lot") UUID lot, @Param("before") long before);
    List<UUID> findPublishedEntry(@Param("revision") UUID revision);
    List<UUID> findLotByNaturalKey(@Param("farm") UUID farm, @Param("entry") UUID entry, @Param("lotNo") String lotNo);
    UUID insertLot(@Param("farm") UUID farm, @Param("entry") UUID entry, @Param("revision") UUID revision,
            @Param("lotNo") String lotNo, @Param("unit") String unit, @Param("expiresOn") LocalDate expiresOn);
    List<MedicineStockLotEntity> lockLot(@Param("farm") UUID farm, @Param("lot") UUID lot);
    List<OriginalStockEventVO> findOriginalEvent(@Param("farm") UUID farm, @Param("lot") UUID lot, @Param("event") UUID event);
    UUID insertEvent(@Param("farm") UUID farm, @Param("lot") UUID lot, @Param("actor") UUID actor,
            @Param("kind") String kind, @Param("delta") BigDecimal delta, @Param("balance") BigDecimal balance,
            @Param("version") long version, @Param("reason") String reason, @Param("reversed") UUID reversed);
    int confirmExpiry(@Param("farm") UUID farm,@Param("lot") UUID lot,@Param("expiry") LocalDate expiry,@Param("version") long version);
    int updateBalance(@Param("balance") BigDecimal balance, @Param("version") long version,
            @Param("farm") UUID farm, @Param("lot") UUID lot, @Param("previousVersion") long previousVersion);
}
