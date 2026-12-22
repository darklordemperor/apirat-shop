package com.apirat.shop.user.presentation;

import com.apirat.shop.contracts.user.UserProfileDto;
import com.apirat.shop.user.application.usecase.SyncCurrentUserUseCase;
import com.apirat.shop.user.domain.model.UserAccount;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController {

    private final SyncCurrentUserUseCase syncCurrentUserUseCase;

    public UserController(SyncCurrentUserUseCase syncCurrentUserUseCase) {
        this.syncCurrentUserUseCase = syncCurrentUserUseCase;
    }

    @GetMapping("/api/v1/users/me")
    public UserProfileDto getCurrentUser(
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        String sub = jwt.getSubject();
        String username = firstNonBlank(jwt.getClaimAsString("preferred_username"), jwt.getClaimAsString("email"), sub);
        String email = firstNonBlank(jwt.getClaimAsString("email"), username + "@apirat.local");
        String displayName = firstNonBlank(jwt.getClaimAsString("name"), username);

        UserAccount account = syncCurrentUserUseCase.syncAndVerifyActive(sub, username, email, displayName);
        Set<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(auth -> auth.startsWith("ROLE_"))
                .map(auth -> auth.substring("ROLE_".length()))
                .collect(Collectors.toCollection(LinkedHashSet::new));

        return toDto(account, roles);
    }

    @GetMapping("/api/v1/admin/users")
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserProfileDto> listUsers(
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        return syncCurrentUserUseCase.listUsers(limit, offset).stream()
                .map(account -> toDto(account, Set.of()))
                .toList();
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

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
