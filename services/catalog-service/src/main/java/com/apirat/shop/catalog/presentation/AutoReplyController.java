package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.AutoReplyRepository.ResponseTime;
import com.apirat.shop.catalog.application.usecase.AutoReplyUseCase;
import com.apirat.shop.catalog.domain.model.AutoReply;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What a shop answers in its chats while it is closed. */
@RestController
public class AutoReplyController {

    private static final String AUTO_REPLY = "/api/v1/seller/conversations/auto-reply";

    private final AutoReplyUseCase replies;

    public AutoReplyController(AutoReplyUseCase replies) {
        this.replies = replies;
    }

    /** Public. */
    @GetMapping("/api/v1/shops/{id}/response-time")
    public ResponseTimeResponse responseTime(@PathVariable UUID id) {
        return new ResponseTimeResponse(replies.responseTime(id).orElse(null));
    }

    @GetMapping(AUTO_REPLY)
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    public AutoReplyResponse get(@AuthenticationPrincipal Jwt jwt) {
        return new AutoReplyResponse(
                replies.get(jwt.getSubject()).map(AutoReplySetting::from).orElse(null));
    }

    @PutMapping(AUTO_REPLY)
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AutoReplySetting request) {
        replies.save(
                jwt.getSubject(),
                new AutoReply(
                        request.text().strip(), Set.copyOf(request.openDays()), request.opensAt(), request.closesAt()));
    }

    @DeleteMapping(AUTO_REPLY)
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Jwt jwt) {
        replies.save(jwt.getSubject(), null);
    }

    /** {@code responseTime} is null when too few customers asked. */
    public record ResponseTimeResponse(ResponseTime responseTime) {}

    /** {@code setting} is null when the shop answers nothing by itself. */
    public record AutoReplyResponse(AutoReplySetting setting) {}

    /** Hours in Thailand. The shop closes on the next day when {@code closesAt} is not after {@code opensAt}. */
    public record AutoReplySetting(
            @NotBlank @Size(max = 500) String text,
            @NotEmpty @Size(max = 7) List<@NotNull DayOfWeek> openDays,
            @NotNull LocalTime opensAt,
            @NotNull LocalTime closesAt) {

        static AutoReplySetting from(AutoReply reply) {
            return new AutoReplySetting(
                    reply.text(), reply.openDays().stream().sorted().toList(), reply.opensAt(), reply.closesAt());
        }
    }
}
