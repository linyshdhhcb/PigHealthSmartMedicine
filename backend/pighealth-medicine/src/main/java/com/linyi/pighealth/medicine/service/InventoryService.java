package com.linyi.pighealth.medicine.service;

import com.linyi.pighealth.medicine.dto.InventoryRequests.Movement;
import com.linyi.pighealth.medicine.dto.InventoryRequests.NewLot;
import com.linyi.pighealth.medicine.vo.MedicineOptionVO;
import com.linyi.pighealth.medicine.vo.MedicineLotVO;
import com.linyi.pighealth.medicine.vo.MedicineEventVO;
import java.util.List;
import java.util.UUID;

public interface InventoryService {
    List<MedicineOptionVO> medicines(UUID farm);
    List<MedicineLotVO> lots(UUID farm);
    List<MedicineEventVO> events(UUID farm, UUID lot, long before);
    UUID receive(UUID farm, NewLot input);
    UUID move(UUID farm, UUID lot, Movement input);
}
