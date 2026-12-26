package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.dto.SensorRequests.*;
import com.linyi.pighealth.farm.service.SensorService;
import com.linyi.pighealth.farm.vo.SensorView;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/farms/{farm}/sensors")
public class SensorController {
    private final SensorService service;
    public SensorController(SensorService service) { this.service = service; }

    @GetMapping
    public List<SensorView> list(@PathVariable UUID farm) { return service.list(farm); }

    @PostMapping
    public UUID register(@PathVariable UUID farm, @RequestBody Register input) {
        return service.register(farm, input);
    }

    @PostMapping("/{id}/samples")
    public UUID recordSample(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Import input) {
        return service.recordSample(farm, id, input);
    }
}
