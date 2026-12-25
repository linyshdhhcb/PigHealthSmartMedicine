package com.linyi.pighealth.medicine.controller;

import com.linyi.pighealth.medicine.service.InventoryOverviewService;
import com.linyi.pighealth.medicine.dto.InventoryRequests.Threshold;
import com.linyi.pighealth.medicine.vo.InventoryOverview;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/farms/{farm}/medicine-stock")
public class InventoryOverviewController {
    private final InventoryOverviewService service;
    public InventoryOverviewController(InventoryOverviewService service){this.service=service;}
    @GetMapping("/overview")
    public ResponseEntity<InventoryOverview> overview(@PathVariable UUID farm,@RequestParam(defaultValue="7") int days){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.overview(farm,days));
    }
    @PutMapping("/thresholds")
    public UUID threshold(@PathVariable UUID farm,@RequestBody Threshold body){return service.threshold(farm,body);}
}
