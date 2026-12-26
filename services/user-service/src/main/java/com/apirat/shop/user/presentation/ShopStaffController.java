package com.apirat.shop.user.presentation;

import com.apirat.shop.contracts.security.ShopPermission;
import com.apirat.shop.user.application.port.ShopStaffRepository.ShopRow;
import com.apirat.shop.user.application.port.ShopStaffRepository.StaffRow;
import com.apirat.shop.user.application.usecase.ShopStaffUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The first half is for the owner of a shop, the second for whoever is invited or works there. */
@RestController
public class ShopStaffController {

    private static final String OF_OWNER = "/api/v1/seller/staff";
    private static final String OF_STAFF = "/api/v1/staff-memberships";

    private final ShopStaffUseCase staff;
    private final CurrentUserResolver currentUserResolver;

    public ShopStaffController(ShopStaffUseCase staff, CurrentUserResolver currentUserResolver) {
        this.staff = staff;
        this.currentUserResolver = currentUserResolver;
    }

    @GetMapping(OF_OWNER)
    @PreAuthorize("hasRole('SELLER')")
    public List<StaffResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return staff.listStaff(jwt.getSubject()).stream()
                .map(StaffResponse::from)
                .toList();
    }

    @PostMapping(OF_OWNER)
    @PreAuthorize("hasRole('SELLER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void invite(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody InviteRequest request) {
        staff.invite(currentUserResolver.requireActive(jwt), request.username().strip(), request.permissions());
    }

    @PutMapping(OF_OWNER + "/{id}")
    @PreAuthorize("hasRole('SELLER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePermissions(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody PermissionsRequest request) {
        staff.changePermissions(jwt.getSubject(), id, request.permissions());
    }

    @DeleteMapping(OF_OWNER + "/{id}")
    @PreAuthorize("hasRole('SELLER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        staff.remove(jwt.getSubject(), id);
    }

    @GetMapping(OF_STAFF)
    public List<MembershipResponse> listMemberships(@AuthenticationPrincipal Jwt jwt) {
        return staff.listShops(jwt.getSubject()).stream()
                .map(MembershipResponse::from)
                .toList();
    }

    @PostMapping(OF_STAFF + "/{id}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        staff.accept(currentUserResolver.requireActive(jwt), id);
    }

    @DeleteMapping(OF_STAFF + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        staff.leave(jwt.getSubject(), id);
    }

    public record InviteRequest(
            @NotBlank @Size(max = 255) String username,
            @NotEmpty Set<@NotNull ShopPermission> permissions) {}

    public record PermissionsRequest(@NotEmpty Set<@NotNull ShopPermission> permissions) {}

    public record StaffResponse(
            UUID id, String username, String displayName, Set<ShopPermission> permissions, boolean accepted) {
        static StaffResponse from(StaffRow row) {
            return new StaffResponse(
                    row.member().id(),
                    row.username(),
                    row.displayName(),
                    row.member().permissions(),
                    row.member().accepted());
        }
    }

    public record MembershipResponse(
            UUID id, String shopName, String ownerName, Set<ShopPermission> permissions, boolean accepted) {
        static MembershipResponse from(ShopRow row) {
            return new MembershipResponse(
                    row.member().id(),
                    row.shopName(),
                    row.ownerName(),
                    row.member().permissions(),
                    row.member().accepted());
        }
    }
}
