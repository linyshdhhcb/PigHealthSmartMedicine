package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.service.SmartFarmService;
import com.linyi.pighealth.farm.vo.SmartFarmSnapshot;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class SmartFarmController {
    private final SmartFarmService service;

    public SmartFarmController(SmartFarmService service) { this.service = service; }

    @GetMapping("/smart-farm")
    public ResponseEntity<SmartFarmSnapshot> snapshot(@PathVariable UUID farm) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.snapshot(farm));
    }
}
