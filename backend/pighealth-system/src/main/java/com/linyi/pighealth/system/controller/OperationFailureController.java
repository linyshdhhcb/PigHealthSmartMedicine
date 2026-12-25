package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.service.OperationFailureService;

import static com.linyi.pighealth.system.exception.ApiError.*;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/platform/failures")
public class OperationFailureController {
    private final OperationFailureService service;

    public OperationFailureController(OperationFailureService service) { this.service = service; }

    @GetMapping
    public Object failures(
            @RequestParam String kind,
            @RequestParam(required = false) UUID id,
            @RequestParam(defaultValue = "1") int page) { return service.failures(kind, id, page); }
}
