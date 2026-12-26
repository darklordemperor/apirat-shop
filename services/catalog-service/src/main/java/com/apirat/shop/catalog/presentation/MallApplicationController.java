package com.apirat.shop.catalog.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.catalog.application.port.MallApplicationRepository.ApplicationWithShop;
import com.apirat.shop.catalog.application.usecase.ManageMallUseCase;
import com.apirat.shop.catalog.domain.model.MallApplication;
import com.apirat.shop.catalog.domain.model.MallApplicationStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MallApplicationController {

    private final ManageMallUseCase mall;

    public MallApplicationController(ManageMallUseCase mall) {
        this.mall = mall;
    }

    /** Latest application of the caller's shop, or 204 when it never applied. */
    @GetMapping("/api/v1/seller/shop/mall-application")
    @PreAuthorize("hasRole('SELLER')")
    public ResponseEntity<MallApplicationResponse> getMine(@AuthenticationPrincipal Jwt jwt) {
        return mall.findLatest(jwt.getSubject())
                .map(MallApplicationResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/api/v1/seller/shop/mall-application")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('SELLER')")
    public MallApplicationResponse apply(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ApplyRequest request) {
        return MallApplicationResponse.from(mall.apply(jwt.getSubject(), request.statement()));
    }

    @GetMapping("/api/v1/admin/mall-applications")
    @PreAuthorize("hasRole('ADMIN')")
    public List<AdminMallApplicationResponse> list(
            @RequestParam(defaultValue = "PENDING") MallApplicationStatus status,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return mall.list(status, limit, offset).stream()
                .map(AdminMallApplicationResponse::from)
                .toList();
    }

    @PostMapping("/api/v1/admin/mall-applications/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public MallApplicationResponse approve(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return MallApplicationResponse.from(mall.approve(id, adminOf(jwt)));
    }

    @PostMapping("/api/v1/admin/mall-applications/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    public MallApplicationResponse reject(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReasonRequest request) {
        return MallApplicationResponse.from(
                mall.reject(id, adminOf(jwt), request.reason().strip()));
    }

    /** Takes an approved shop out of Apirat Mall. */
    @PostMapping("/api/v1/admin/mall-applications/{id}/revoke")
    @PreAuthorize("hasRole('ADMIN')")
    public MallApplicationResponse revoke(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReasonRequest request) {
        return MallApplicationResponse.from(
                mall.revoke(id, adminOf(jwt), request.reason().strip()));
    }

    public record ApplyRequest(@NotBlank @Size(max = 1000) String statement) {}

    public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {}

    /** {@code decisionReason} is set when the application was rejected or revoked. */
    public record MallApplicationResponse(
            UUID id,
            String statement,
            MallApplicationStatus status,
            String decisionReason,
            Instant decidedAt,
            Instant createdAt) {
        static MallApplicationResponse from(MallApplication application) {
            return new MallApplicationResponse(
                    application.id(),
                    application.statement(),
                    application.status(),
                    application.decisionReason(),
                    application.decidedAt(),
                    application.createdAt());
        }
    }

    public record AdminMallApplicationResponse(
            UUID shopId, String shopName, String shopDescription, MallApplicationResponse application) {
        static AdminMallApplicationResponse from(ApplicationWithShop row) {
            return new AdminMallApplicationResponse(
                    row.application().shopId(),
                    row.shopName(),
                    row.shopDescription(),
                    MallApplicationResponse.from(row.application()));
        }
    }
}
