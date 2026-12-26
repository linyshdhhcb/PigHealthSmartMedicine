package com.linyi.pighealth.medicine.mapper;

import com.linyi.pighealth.medicine.vo.PrescriptionStockVO.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PrescriptionStockMapper {
    record RxRow(UUID id,boolean inventoryRequired,UUID workerId,boolean workerOk,String status,String blocked) {}
    record LotRow(UUID id,UUID medicineRevisionId,String lotNo,String unit,BigDecimal balance,LocalDate expiresOn,long rowVersion,boolean recalled) {}
    List<RxRow> prescription(@Param("farm") UUID farm,@Param("rx") UUID rx);
    List<UUID> lockPrescription(@Param("farm") UUID farm,@Param("rx") UUID rx);
    List<UUID> expectedMedicines(@Param("farm") UUID farm,@Param("rx") UUID rx);
    List<Option> options(@Param("farm") UUID farm,@Param("rx") UUID rx);
    LocalDate today(@Param("farm") UUID farm);
    List<LotRow> lockLots(@Param("farm") UUID farm,@Param("ids") List<UUID> ids);
    UUID executionEvent(@Param("farm") UUID farm,@Param("rx") UUID rx);
    UUID insertAction(@Param("farm") UUID farm,@Param("rx") UUID rx,@Param("execution") UUID execution,
        @Param("actor") UUID actor,@Param("kind") String kind,@Param("reason") String reason);
    List<Action> actions(@Param("farm") UUID farm,@Param("rx") UUID rx);
    List<Used> active(@Param("farm") UUID farm,@Param("rx") UUID rx);
    UUID insertLinkedEvent(@Param("farm") UUID farm,@Param("rx") UUID rx,@Param("source") UUID source,
        @Param("lot") UUID lot,@Param("actor") UUID actor,@Param("kind") String kind,
        @Param("sourceType") String sourceType,@Param("delta") BigDecimal delta,@Param("balance") BigDecimal balance,
        @Param("version") long version,@Param("reason") String reason,@Param("reversed") UUID reversed);
    int updateBalance(@Param("farm") UUID farm,@Param("lot") UUID lot,@Param("balance") BigDecimal balance,
        @Param("version") long version,@Param("previousVersion") long previousVersion);
}
