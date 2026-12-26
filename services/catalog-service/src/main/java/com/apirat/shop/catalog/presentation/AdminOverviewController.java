package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.PlatformCounts.Counts;
import com.apirat.shop.catalog.application.usecase.PlatformOverviewUseCase;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Every service has a part of the first page of the admins, under its own name. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
public class AdminOverviewController {

    private final PlatformOverviewUseCase overview;

    public AdminOverviewController(PlatformOverviewUseCase overview) {
        this.overview = overview;
    }

    @GetMapping("/api/v1/admin/overview/catalog-service")
    public Counts summarize(@RequestParam(defaultValue = "30") int days) {
        return overview.summarize(days);
    }
}
