package com.apirat.shop.user.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.contracts.user.UserProfileDto;
import com.apirat.shop.user.application.port.UserAccountRepository.UserFilter;
import com.apirat.shop.user.application.port.UserAccountRepository.UserPage;
import com.apirat.shop.user.application.usecase.ModerateUserUseCase;
import com.apirat.shop.user.application.usecase.SyncCurrentUserUseCase;
import com.apirat.shop.user.domain.model.UserAccount;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController {

    private final SyncCurrentUserUseCase syncCurrentUserUseCase;
    private final ModerateUserUseCase moderateUserUseCase;
    private final CurrentUserResolver currentUserResolver;

    public UserController(
            SyncCurrentUserUseCase syncCurrentUserUseCase,
            ModerateUserUseCase moderateUserUseCase,
            CurrentUserResolver currentUserResolver
    ) {
        this.syncCurrentUserUseCase = syncCurrentUserUseCase;
        this.moderateUserUseCase = moderateUserUseCase;
        this.currentUserResolver = currentUserResolver;
    }

    @GetMapping("/api/v1/users/me")
    public UserProfileDto getCurrentUser(
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        UserAccount account = currentUserResolver.requireActive(jwt);
        Set<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(auth -> auth.startsWith("ROLE_"))
                .map(auth -> auth.substring("ROLE_".length()))
                .collect(Collectors.toCollection(LinkedHashSet::new));

        return toDto(account, roles);
    }

    @GetMapping("/api/v1/admin/users")
    @PreAuthorize("hasRole('ADMIN')")
    public UserPageResponse listUsers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean blocked,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UserPage found = syncCurrentUserUseCase.searchUsers(new UserFilter(q, blocked), page, size);
        return new UserPageResponse(
                found.items().stream().map(account -> toDto(account, Set.of())).toList(),
                found.page(),
                found.size(),
                found.totalItems(),
                Math.ceilDiv(found.totalItems(), found.size()));
    }

    @PatchMapping("/api/v1/admin/users/{id}/block")
    @PreAuthorize("hasRole('ADMIN')")
    public UserProfileDto setUserBlocked(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody BlockRequest request
    ) {
        return toDto(moderateUserUseCase.setBlocked(id, request.blocked(), adminOf(jwt), request.reason()), Set.of());
    }

    @DeleteMapping("/api/v1/admin/users/{id}/authenticators")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeAuthenticators(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        moderateUserUseCase.removeAuthenticators(id, adminOf(jwt));
    }

    public record UserPageResponse(
            List<UserProfileDto> items, int page, int size, long totalItems, long totalPages) {
    }

    /** Unblocking needs no reason. */
    public record BlockRequest(@NotNull Boolean blocked, @Size(max = 500) String reason) {

        @AssertTrue(message = "is required to block a user")
        boolean isReasonGiven() {
            return !Boolean.TRUE.equals(blocked) || reason != null && !reason.isBlank();
        }
    }

    private UserProfileDto toDto(UserAccount account, Set<String> roles) {
        return new UserProfileDto(
                account.id(),
                account.keycloakSub(),
                account.username(),
                account.email(),
                account.displayName(),
                account.blocked(),
                roles,
                account.createdAt()
        );
    }
}
