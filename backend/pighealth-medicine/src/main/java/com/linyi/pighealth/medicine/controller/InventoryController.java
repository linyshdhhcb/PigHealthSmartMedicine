package com.linyi.pighealth.medicine.controller;

import com.linyi.pighealth.medicine.dto.InventoryRequests;

import com.linyi.pighealth.medicine.service.InventoryService;

import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}/medicine-stock")
public class InventoryController {
    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/prescriptions/{id}/source")
    public Object prescriptionSource(@PathVariable UUID farm,@PathVariable UUID id){return inventory.prescriptionSource(farm,id);}
    @PostMapping("/prescriptions/{id}/corrections")
    public UUID correctPrescription(@PathVariable UUID farm,@PathVariable UUID id,
        @RequestBody com.linyi.pighealth.medicine.dto.PrescriptionStockRequests.Correction input){return inventory.correctPrescription(farm,id,input);}

    @GetMapping("/medicines")
    Object medicines(@PathVariable UUID farm) {
        return inventory.medicines(farm);
    }

    @GetMapping("/lots/{id}/supply")
    public java.util.List<com.linyi.pighealth.medicine.vo.SupplyReceipt> receipts(
            @PathVariable UUID farm, @PathVariable UUID id) {
        return inventory.receipts(farm, id);
    }

    @PostMapping("/lots/{id}/supply")
    public UUID supply(@PathVariable UUID farm, @PathVariable UUID id,
            @RequestBody InventoryRequests.Supply input) {
        return inventory.supply(farm, id, input);
    }

    @GetMapping("/lots")
    public Object lots(@PathVariable UUID farm) {
        return inventory.lots(farm);
    }

    @GetMapping("/lots/{lot}/events")
    Object events(@PathVariable UUID farm, @PathVariable UUID lot,
            @RequestParam(defaultValue = "0") long before) {
        return inventory.events(farm, lot, before);
    }

    @PutMapping("/lots/{lot}/expiry")
    public UUID confirmExpiry(@PathVariable UUID farm,@PathVariable UUID lot,@RequestBody InventoryRequests.Expiry input){return inventory.confirmExpiry(farm,lot,input);}

    @PostMapping("/lots")
    UUID receive(@PathVariable UUID farm, @RequestBody InventoryRequests.NewLot input) {
        return inventory.receive(farm, input);
    }

    @PostMapping("/lots/{lot}/events")
    public UUID move(@PathVariable UUID farm, @PathVariable UUID lot,
            @RequestBody InventoryRequests.Movement input) {
        return inventory.move(farm, lot, input);
    }
}
