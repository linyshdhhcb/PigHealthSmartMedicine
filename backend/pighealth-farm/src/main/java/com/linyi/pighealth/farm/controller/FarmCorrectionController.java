package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.dto.CorrectionRequest;
import com.linyi.pighealth.farm.service.FarmCorrectionService;
import com.linyi.pighealth.farm.vo.CorrectionView;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/farms/{farm}/corrections/{kind:HOUSE|PEN|TAG|WEIGHT|CASE}/{target}")
public class FarmCorrectionController {
    private final FarmCorrectionService service;

    public FarmCorrectionController(FarmCorrectionService service) {
        this.service = service;
    }

    @GetMapping
    public CorrectionView history(@PathVariable UUID farm, @PathVariable String kind, @PathVariable UUID target) {
        return service.history(farm, kind, target);
    }

    @PostMapping
    public UUID correct(@PathVariable UUID farm, @PathVariable String kind, @PathVariable UUID target,
                        @RequestBody CorrectionRequest request) {
        return service.correct(farm, kind, target, request);
    }
}
