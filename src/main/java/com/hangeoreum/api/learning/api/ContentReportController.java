package com.hangeoreum.api.learning.api;

import com.hangeoreum.api.learning.application.ContentReportService;
import com.hangeoreum.api.learning.application.ContentReportService.CreateReportRequest;
import com.hangeoreum.api.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Tag(name = "Learning")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ContentReportController {

    private final ContentReportService service;

    @PostMapping("/lessons/{id}/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public void report(@PathVariable UUID id, @RequestBody @Valid CreateReportRequest r) {
        service.create(CurrentUser.id(), id, r);
    }
}
