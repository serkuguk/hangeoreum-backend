package com.hangeoreum.api.admin.api;

import com.hangeoreum.api.learning.application.ContentReportService;
import com.hangeoreum.api.learning.application.ContentReportService.ReportRow;
import com.hangeoreum.api.learning.application.ContentReportService.Status;
import com.hangeoreum.api.learning.application.ContentReportService.StatusRequest;
import com.hangeoreum.api.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Tag(name = "Admin")
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminReportController {

    private final ContentReportService service;

    @GetMapping("/reports")
    public PageResponse<ReportRow> reports(@RequestParam(defaultValue = "OPEN") Status status,
                                           @RequestParam(defaultValue = "0") @Min(0) int page,
                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.reports(status, page, size);
    }

    @PatchMapping("/reports/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setStatus(@PathVariable UUID id, @RequestBody @Valid StatusRequest r) {
        service.setStatus(id, r.status());
    }
}
