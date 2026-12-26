package com.linyi.pighealth.farm.controller;

import com.linyi.pighealth.farm.dto.AnimalRequests;

import com.linyi.pighealth.farm.service.AnimalService;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}/animals")
public class AnimalController {
    private final AnimalService animals;

    public AnimalController(AnimalService animals) {
        this.animals = animals;
    }

    @GetMapping
    public Object list(@PathVariable UUID farm) {
        return animals.read(farm, null);
    }

    @GetMapping("/{id}")
    public Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return animals.read(farm, id);
    }

    @PostMapping
    public UUID register(@PathVariable UUID farm, @RequestBody AnimalRequests.Registration input) {
        return animals.register(farm, input);
    }

    @PostMapping("/{id}/weights")
    public UUID weigh(@PathVariable UUID farm, @PathVariable UUID id,
            @RequestBody AnimalRequests.Weight input) {
        return animals.weigh(farm, id, input);
    }

    @PostMapping("/{id}/cases")
    UUID link(
            @PathVariable UUID farm, @PathVariable UUID id, @RequestBody AnimalRequests.Link input) {
        return animals.link(farm, id, input);
    }
}
