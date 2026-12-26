package com.linyi.pighealth.medicine.service;

import com.linyi.pighealth.medicine.dto.InventoryRequests.Movement;
import com.linyi.pighealth.medicine.dto.InventoryRequests.NewLot;
import com.linyi.pighealth.medicine.vo.MedicineOptionVO;
import com.linyi.pighealth.medicine.vo.MedicineLotVO;
import com.linyi.pighealth.medicine.vo.MedicineEventVO;
import java.util.List;
import java.util.UUID;

public interface InventoryService {
    List<com.linyi.pighealth.medicine.vo.SupplyReceipt> receipts(UUID farm, UUID lot);
    UUID supply(UUID farm, UUID lot, com.linyi.pighealth.medicine.dto.InventoryRequests.Supply input);
    Object prescriptionSource(UUID farm,UUID prescription);
    UUID correctPrescription(UUID farm,UUID prescription,com.linyi.pighealth.medicine.dto.PrescriptionStockRequests.Correction input);
    List<MedicineOptionVO> medicines(UUID farm);
    List<MedicineLotVO> lots(UUID farm);
    List<MedicineEventVO> events(UUID farm, UUID lot, long before);
    UUID confirmExpiry(UUID farm,UUID lot,com.linyi.pighealth.medicine.dto.InventoryRequests.Expiry input);
    UUID receive(UUID farm, NewLot input);
    UUID move(UUID farm, UUID lot, Movement input);
}
