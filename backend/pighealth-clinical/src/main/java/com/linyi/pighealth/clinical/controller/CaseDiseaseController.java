package com.linyi.pighealth.clinical.controller;
import com.linyi.pighealth.clinical.dto.CaseDiseaseRequests;
import com.linyi.pighealth.clinical.service.CaseDiseaseService;
import com.linyi.pighealth.clinical.vo.CaseDiseaseView;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}/cases/{id}/disease-assessments")
public class CaseDiseaseController {
    private final CaseDiseaseService service;
    public CaseDiseaseController(CaseDiseaseService service) { this.service=service; }
    @GetMapping public CaseDiseaseView read(@PathVariable UUID farm,@PathVariable UUID id) {
        return service.read(farm,id);
    }
    @PostMapping public UUID register(@PathVariable UUID farm,@PathVariable UUID id,@RequestBody CaseDiseaseRequests.Register input) {
        return service.register(farm,id,input);
    }
}
