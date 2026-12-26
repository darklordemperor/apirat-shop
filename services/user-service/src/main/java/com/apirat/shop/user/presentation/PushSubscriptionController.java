package com.apirat.shop.user.presentation;

import com.apirat.shop.user.application.usecase.PushUseCase;
import com.apirat.shop.user.domain.model.Language;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Browsers that show news while the website is closed. They end that themselves, and the push service tells us. */
@RestController
@RequestMapping("/api/v1/users/me/push-subscriptions")
public class PushSubscriptionController {

    private final PushUseCase pushes;
    private final CurrentUserResolver currentUser;

    public PushSubscriptionController(PushUseCase pushes, CurrentUserResolver currentUser) {
        this.pushes = pushes;
        this.currentUser = currentUser;
    }

    @GetMapping
    public PushSettings get(@AuthenticationPrincipal Jwt jwt) {
        currentUser.requireActive(jwt);
        return new PushSettings(pushes.publicKey(), pushes.findEndpoints(jwt.getSubject()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void subscribe(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SubscribeRequest request) {
        currentUser.requireActive(jwt);
        pushes.subscribe(
                jwt.getSubject(),
                request.endpoint(),
                request.keys().p256dh(),
                request.keys().auth(),
                Language.valueOf(request.language().toUpperCase(Locale.ROOT)));
    }

    /** With {@code endpoints}, a browser knows whether its own subscription is one of this user. */
    public record PushSettings(String publicKey, List<String> endpoints) {}

    /** As browsers write a subscription, and the language of the website. */
    public record SubscribeRequest(
            @NotBlank @Size(max = 1000) String endpoint,
            @NotNull @Valid Keys keys,
            @NotNull @Pattern(regexp = "th|en") String language) {

        public record Keys(
                @NotBlank @Size(max = 100) String p256dh,
                @NotBlank @Size(max = 50) String auth) {}
    }
}
