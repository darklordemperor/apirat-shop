package com.apirat.shop.user.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.contracts.validation.ThaiPhoneNumber;
import com.apirat.shop.user.application.port.SellerApplicationRepository.ApplicationWithApplicant;
import com.apirat.shop.user.application.usecase.SellerApplicationUseCase;
import com.apirat.shop.user.domain.model.SellerApplication;
import com.apirat.shop.user.domain.model.SellerApplicationStatus;
import com.apirat.shop.user.domain.model.UserAccount;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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
public class SellerApplicationController {

    private final SellerApplicationUseCase sellerApplications;
    private final CurrentUserResolver currentUserResolver;

    public SellerApplicationController(
            SellerApplicationUseCase sellerApplications,
            CurrentUserResolver currentUserResolver
    ) {
        this.sellerApplications = sellerApplications;
        this.currentUserResolver = currentUserResolver;
    }

    @PostMapping("/api/v1/seller-applications")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CUSTOMER')")
    public SellerApplicationResponse submit(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SubmitSellerApplicationRequest request
    ) {
        UserAccount applicant = currentUserResolver.requireActive(jwt);
        return SellerApplicationResponse.from(sellerApplications.submit(
                applicant.id(),
                request.shopName(),
                request.description(),
                request.phone(),
                request.pickupAddress()));
    }

    /** Latest application of the caller, or 204 when the caller never applied. */
    @GetMapping("/api/v1/seller-applications/me")
    public ResponseEntity<SellerApplicationResponse> getMine(@AuthenticationPrincipal Jwt jwt) {
        UserAccount applicant = currentUserResolver.requireActive(jwt);
        return sellerApplications.findLatest(applicant.id())
                .map(SellerApplicationResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/api/v1/admin/seller-applications")
    @PreAuthorize("hasRole('ADMIN')")
    public List<AdminSellerApplicationResponse> list(
            @RequestParam(required = false) SellerApplicationStatus status,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        return sellerApplications.list(status, limit, offset).stream()
                .map(AdminSellerApplicationResponse::from)
                .toList();
    }

    @PostMapping("/api/v1/admin/seller-applications/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public SellerApplicationResponse approve(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return SellerApplicationResponse.from(sellerApplications.approve(id, adminOf(jwt)));
    }

    @PostMapping("/api/v1/admin/seller-applications/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    public SellerApplicationResponse reject(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RejectSellerApplicationRequest request
    ) {
        return SellerApplicationResponse.from(
                sellerApplications.reject(id, adminOf(jwt), request.reason().strip()));
    }

    public record SubmitSellerApplicationRequest(
            @NotBlank @Size(max = 100) String shopName,
            @NotBlank @Size(max = 1000) String description,
            @NotBlank @Pattern(regexp = ThaiPhoneNumber.PATTERN, message = ThaiPhoneNumber.MESSAGE) String phone,
            @NotBlank @Size(max = 500) String pickupAddress
    ) {
    }

    public record RejectSellerApplicationRequest(@NotBlank @Size(max = 500) String reason) {
    }

    public record SellerApplicationResponse(
            UUID id,
            String shopName,
            String description,
            String phone,
            String pickupAddress,
            SellerApplicationStatus status,
            String rejectionReason,
            Instant reviewedAt,
            Instant createdAt
    ) {
        static SellerApplicationResponse from(SellerApplication application) {
            return new SellerApplicationResponse(
                    application.id(),
                    application.shopName(),
                    application.description(),
                    application.phone(),
                    application.pickupAddress(),
                    application.status(),
                    application.rejectionReason(),
                    application.reviewedAt(),
                    application.createdAt());
        }
    }

    public record AdminSellerApplicationResponse(
            UUID userId,
            String username,
            String email,
            SellerApplicationResponse application
    ) {
        static AdminSellerApplicationResponse from(ApplicationWithApplicant row) {
            return new AdminSellerApplicationResponse(
                    row.application().userId(),
                    row.username(),
                    row.email(),
                    SellerApplicationResponse.from(row.application()));
        }
    }
}
