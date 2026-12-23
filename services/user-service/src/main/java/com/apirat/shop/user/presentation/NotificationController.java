package com.apirat.shop.user.presentation;

import com.apirat.shop.user.application.port.NotificationRepository.NotificationPage;
import com.apirat.shop.user.application.usecase.NotificationUseCase;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("hasAnyRole('CUSTOMER', 'SELLER', 'ADMIN')")
public class NotificationController {

    private final NotificationUseCase notifications;

    public NotificationController(NotificationUseCase notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public NotificationPageResponse list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return NotificationPageResponse.from(notifications.list(jwt.getSubject(), page, size));
    }

    @GetMapping("/unread-count")
    public UnreadCount countUnread(@AuthenticationPrincipal Jwt jwt) {
        return new UnreadCount(notifications.countUnread(jwt.getSubject()));
    }

    /** {@code until} is the time of the newest one the user saw. */
    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReadRequest request) {
        notifications.markRead(jwt.getSubject(), request.until());
    }

    public record ReadRequest(@NotNull Instant until) {
    }

    public record UnreadCount(long unread) {
    }

    public record NotificationResponse(
            UUID id,
            NotificationKind kind,
            UUID orderId,
            String shopName,
            String productName,
            int otherProducts,
            String productSlug,
            BigDecimal price,
            Instant createdAt,
            boolean read
    ) {

        static NotificationResponse from(Notification notification) {
            return new NotificationResponse(
                    notification.id(),
                    notification.kind(),
                    notification.orderId(),
                    notification.shopName(),
                    notification.productName(),
                    notification.otherProducts(),
                    notification.productSlug(),
                    notification.price(),
                    notification.createdAt(),
                    notification.read());
        }
    }

    public record NotificationPageResponse(
            List<NotificationResponse> items, int page, int size, long totalItems, int totalPages) {

        static NotificationPageResponse from(NotificationPage page) {
            return new NotificationPageResponse(
                    page.items().stream().map(NotificationResponse::from).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv((int) page.totalItems(), page.size()));
        }
    }
}
