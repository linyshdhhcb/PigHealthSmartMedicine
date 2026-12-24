package com.linyi.pighealth.farm;

import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
class DashboardController {
    private final DashboardService reports;

    DashboardController(DashboardService reports) {
        this.reports = reports;
    }

    @GetMapping("/platform/dashboard")
    Object platform() {
        return reports.platform();
    }

    @GetMapping({
        "/farms/{farm}/dashboard",
        "/farms/{farm}/reports/{report:inspections|incidents|acceptance|reviews|review-dates|trends}"
    })
    Object report(
            @PathVariable UUID farm,
            @PathVariable(required = false) String report,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID houseId,
            @RequestParam(defaultValue = "1") int page) {
        return reports.load(farm, new DashboardService.Filter(from, to, houseId), report, page);
    }
}
