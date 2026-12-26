package com.apirat.shop.catalog.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.catalog.application.port.ContentReportRepository.ReportPage;
import com.apirat.shop.catalog.application.usecase.ReportContentUseCase;
import com.apirat.shop.catalog.domain.model.ContentReport;
import com.apirat.shop.catalog.domain.model.ContentReport.Category;
import com.apirat.shop.catalog.domain.model.ContentReport.Complaint;
import com.apirat.shop.catalog.domain.model.ContentReport.Target;
import com.apirat.shop.catalog.presentation.QuestionController.QuestionResponse;
import com.apirat.shop.catalog.presentation.ReviewController.ReviewResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ContentReportController {

    private static final String FOR_ADMINS = "/api/v1/admin/content-reports";

    private final ReportContentUseCase reports;

    public ContentReportController(ReportContentUseCase reports) {
        this.reports = reports;
    }

    /** Of the product itself, or of the review or question with the given id. */
    @PostMapping("/api/v1/products/{productId}/reports")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'SELLER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId, @Valid @RequestBody ReportRequest request) {
        reports.report(
                jwt.getSubject(),
                new Target(productId, request.reviewId(), request.questionId()),
                new Complaint(
                        request.category(),
                        request.text() == null ? "" : request.text().strip()));
    }

    @GetMapping(FOR_ADMINS)
    @PreAuthorize("hasRole('ADMIN')")
    public ReportPageResponse list(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ReportPageResponse.from(reports.list(page, size));
    }

    @PostMapping(FOR_ADMINS + "/decision")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DecisionRequest request) {
        reports.decide(
                new Target(request.productId(), request.reviewId(), request.questionId()),
                request.remove(),
                request.reason().strip(),
                adminOf(jwt));
    }

    public record ReportRequest(
            UUID reviewId,
            UUID questionId,
            @NotNull Category category,
            @Size(max = 500) String text) {}

    public record DecisionRequest(
            @NotNull UUID productId,
            UUID reviewId,
            UUID questionId,
            @NotNull Boolean remove,
            @NotBlank @Size(max = 500) String reason) {}

    /**
     * {@code review} and {@code question} are null when the product itself is reported, and {@code complaints} has the
     * first ones.
     */
    public record ReportResponse(
            UUID productId,
            String productName,
            String productSlug,
            String shopName,
            ReviewResponse review,
            QuestionResponse question,
            int reports,
            List<Complaint> complaints,
            Instant firstReportedAt) {

        static ReportResponse from(ContentReport report) {
            return new ReportResponse(
                    report.productId(),
                    report.productName(),
                    report.productSlug(),
                    report.shopName(),
                    report.review() == null ? null : ReviewResponse.from(report.review()),
                    report.question() == null ? null : QuestionResponse.from(report.question()),
                    report.reports(),
                    report.complaints(),
                    report.firstReportedAt());
        }
    }

    public record ReportPageResponse(List<ReportResponse> items, int page, int size, long totalItems, long totalPages) {

        static ReportPageResponse from(ReportPage page) {
            return new ReportPageResponse(
                    page.items().stream().map(ReportResponse::from).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()));
        }
    }
}
