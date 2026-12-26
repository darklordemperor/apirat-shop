package com.apirat.shop.catalog.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.catalog.application.port.ChatReportRepository.ReportPage;
import com.apirat.shop.catalog.application.usecase.ReportChatUseCase;
import com.apirat.shop.catalog.domain.model.ChatMessage;
import com.apirat.shop.catalog.domain.model.ChatReport;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The only way for admins to read chats: by the reports about them that wait for a decision. */
@RestController
@RequestMapping("/api/v1/admin/chat-reports")
@PreAuthorize("hasRole('ADMIN')")
public class ChatReportController {

    private final ReportChatUseCase reports;

    public ChatReportController(ReportChatUseCase reports) {
        this.reports = reports;
    }

    @GetMapping
    public ReportPageResponse list(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ReportPageResponse.from(reports.list(page, size));
    }

    @GetMapping("/{id}/messages")
    public List<ChatMessage> read(@PathVariable UUID id, @RequestParam(required = false) Long before) {
        return reports.read(id, before);
    }

    @GetMapping("/{id}/pictures/{pictureId}")
    public ResponseEntity<byte[]> picture(@PathVariable UUID id, @PathVariable UUID pictureId) {
        return ChatController.picture(reports.picture(id, pictureId));
    }

    @PostMapping("/{id}/decision")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DecisionRequest request) {
        reports.decide(id, request.closeChat(), request.reason().strip(), adminOf(jwt));
    }

    public record DecisionRequest(
            @NotNull Boolean closeChat,
            @NotBlank @Size(max = 500) String reason) {}

    public record ReportResponse(
            UUID id, String shopName, String customerName, boolean byShop, String reason, Instant createdAt) {
        static ReportResponse from(ChatReport report) {
            return new ReportResponse(
                    report.id(),
                    report.shopName(),
                    report.customerName(),
                    report.byShop(),
                    report.reason(),
                    report.createdAt());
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
