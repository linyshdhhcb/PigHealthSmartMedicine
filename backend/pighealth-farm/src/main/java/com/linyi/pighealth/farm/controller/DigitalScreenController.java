package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.service.DigitalScreenService;
import com.linyi.pighealth.farm.vo.DigitalScreenSnapshot;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class DigitalScreenController {
    private final DigitalScreenService service;
    public DigitalScreenController(DigitalScreenService service) {this.service=service;}

    @GetMapping("/digital-screen")
    public ResponseEntity<DigitalScreenSnapshot> snapshot(@PathVariable UUID farm,
            @RequestParam(defaultValue="7") int days) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.snapshot(farm,days));
    }
}
