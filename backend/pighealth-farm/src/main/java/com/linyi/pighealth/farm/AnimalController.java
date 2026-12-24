package com.linyi.pighealth.farm;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/farms/{farm}/animals")
class AnimalController {
    private final AnimalService animals;

    AnimalController(AnimalService animals) {
        this.animals = animals;
    }

    @GetMapping
    Object list(@PathVariable UUID farm) {
        return animals.read(farm, null);
    }

    @GetMapping("/{id}")
    Object detail(@PathVariable UUID farm, @PathVariable UUID id) {
        return animals.read(farm, id);
    }

    @PostMapping
    UUID register(@PathVariable UUID farm, @RequestBody AnimalService.Registration input) {
        return animals.register(farm, input);
    }

    @PostMapping("/{id}/cases")
    UUID link(
            @PathVariable UUID farm, @PathVariable UUID id, @RequestBody AnimalService.Link input) {
        return animals.link(farm, id, input);
    }
}
