package com.linyi.pighealth.medicine;

import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}/medicine-stock")
class InventoryController {
    private final InventoryService inventory;

    InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/medicines")
    Object medicines(@PathVariable UUID farm) {
        return inventory.medicines(farm);
    }

    @GetMapping("/lots")
    Object lots(@PathVariable UUID farm) {
        return inventory.lots(farm);
    }

    @GetMapping("/lots/{lot}/events")
    Object events(@PathVariable UUID farm, @PathVariable UUID lot,
            @RequestParam(defaultValue = "0") long before) {
        return inventory.events(farm, lot, before);
    }

    @PostMapping("/lots")
    UUID receive(@PathVariable UUID farm, @RequestBody InventoryService.NewLot input) {
        return inventory.receive(farm, input);
    }

    @PostMapping("/lots/{lot}/events")
    UUID move(@PathVariable UUID farm, @PathVariable UUID lot,
            @RequestBody InventoryService.Movement input) {
        return inventory.move(farm, lot, input);
    }
}