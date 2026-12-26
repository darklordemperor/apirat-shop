package com.apirat.shop.user.presentation;

import com.apirat.shop.user.application.usecase.OrderEmailUseCase;
import com.apirat.shop.user.domain.model.Language;
import com.apirat.shop.user.domain.model.MessageSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What users are told outside of the shop. */
@RestController
@RequestMapping("/api/v1/users/me/message-settings")
public class MessageSettingsController {

    private final OrderEmailUseCase emails;
    private final CurrentUserResolver currentUser;

    public MessageSettingsController(OrderEmailUseCase emails, CurrentUserResolver currentUser) {
        this.emails = emails;
        this.currentUser = currentUser;
    }

    @GetMapping
    public MessageSettingsDto get(@AuthenticationPrincipal Jwt jwt) {
        MessageSettings settings = emails.getSettings(currentUser.requireActive(jwt));
        return new MessageSettingsDto(
                settings.orderEmails(), settings.language().name().toLowerCase(Locale.ROOT));
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MessageSettingsDto request) {
        emails.changeSettings(
                currentUser.requireActive(jwt),
                new MessageSettings(
                        request.orderEmails(),
                        Language.valueOf(request.language().toUpperCase(Locale.ROOT))));
    }

    /** {@code language} is one of the website. */
    public record MessageSettingsDto(
            @NotNull Boolean orderEmails,
            @NotNull @Pattern(regexp = "th|en") String language) {}
}
