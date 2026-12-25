package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.dto.AdvancedAnalyticsRequests.Filter;
import com.linyi.pighealth.farm.service.AdvancedAnalyticsService;
import com.linyi.pighealth.farm.vo.AdvancedAnalyticsSnapshot;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}/reports/advanced")
public class AdvancedAnalyticsController {
    private final AdvancedAnalyticsService service;
    public AdvancedAnalyticsController(AdvancedAnalyticsService service) { this.service=service; }
    @GetMapping public AdvancedAnalyticsSnapshot read(@PathVariable UUID farm,
            @RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,
            @RequestParam(required=false) UUID houseId,@RequestParam(required=false) UUID penId) {
        return service.load(farm,new Filter(from,to,houseId,penId));
    }
}
