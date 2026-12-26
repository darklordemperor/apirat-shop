package com.apirat.shop.user.presentation;

import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.IdentityProvider.Authenticator;
import com.apirat.shop.user.application.usecase.DeleteAccountUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** How users protect their own account, and how they leave. */
@RestController
@RequestMapping("/api/v1/users/me")
public class AccountController {

    private final IdentityProvider identityProvider;
    private final DeleteAccountUseCase deleteAccount;
    private final CurrentUserResolver currentUser;

    public AccountController(
            IdentityProvider identityProvider, DeleteAccountUseCase deleteAccount, CurrentUserResolver currentUser) {
        this.identityProvider = identityProvider;
        this.deleteAccount = deleteAccount;
        this.currentUser = currentUser;
    }

    /** They are added and removed on the pages of Keycloak, which asks for the password first. */
    @GetMapping("/authenticators")
    public List<Authenticator> listAuthenticators(@AuthenticationPrincipal Jwt jwt) {
        return identityProvider.findAuthenticators(
                currentUser.requireActive(jwt).keycloakSub());
    }

    /** Not a DELETE, because it needs a body. */
    @PostMapping("/deletion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DeletionRequest request) {
        deleteAccount.delete(
                currentUser.requireActive(jwt), request.username(), Boolean.TRUE.equals(request.giveUpBalance()));
    }

    /** {@code giveUpBalance} is only needed with money in the wallet. */
    public record DeletionRequest(@NotBlank String username, Boolean giveUpBalance) {}
}
