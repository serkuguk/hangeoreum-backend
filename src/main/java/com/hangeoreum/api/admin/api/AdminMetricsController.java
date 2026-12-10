package com.hangeoreum.api.admin.api;

import com.hangeoreum.api.admin.application.AdminMetricsService;
import com.hangeoreum.api.admin.application.AdminMetricsService.Metrics;
import com.hangeoreum.api.admin.application.AdminMetricsService.Overview;
import com.hangeoreum.api.admin.application.AdminMetricsService.Problems;
import com.hangeoreum.api.admin.application.AdminAuditService;
import com.hangeoreum.api.admin.application.AdminAuditService.AuditRow;
import com.hangeoreum.api.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;


@Tag(name = "Admin")
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminMetricsController {

    private final AdminMetricsService service;
    private final AdminAuditService auditService;

    @GetMapping("/metrics")
    public Metrics metrics() {
        return service.metrics();
    }

    @GetMapping("/metrics/overview")
    public Overview overview() {
        return service.overview();
    }

    @GetMapping("/audit")
    public PageResponse<AuditRow> audit(@RequestParam(defaultValue = "0") @Min(0) int page,
                                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return auditService.entries(page, size);
    }

    @GetMapping("/metrics/problems")
    public Problems problems() {
        return service.problems();
    }
}
