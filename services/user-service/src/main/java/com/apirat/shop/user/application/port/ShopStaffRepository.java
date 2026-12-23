package com.apirat.shop.user.application.port;

import com.apirat.shop.contracts.security.ShopPermission;
import com.apirat.shop.user.domain.model.ShopStaffMember;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface ShopStaffRepository {

    /** False when the person was already invited by this owner. */
    boolean insert(ShopStaffMember member);

    /** Oldest first. */
    List<StaffRow> findByOwner(String ownerKeycloakSub);

    /** The shops that somebody works for or was invited by, without those of blocked owners. */
    List<ShopRow> findByStaff(String staffKeycloakSub);

    /** Of the owner or of the person who works there, whoever {@code keycloakSub} is. */
    Optional<ShopStaffMember> findForUpdate(UUID id, String keycloakSub);

    /** Who really has access when {@code keycloakSub} is the owner or the one who works there. */
    List<Access> findAccess(String keycloakSub);

    void updatePermissions(UUID id, Set<ShopPermission> permissions);

    /** False when the person works for another shop. */
    boolean accept(UUID id, Instant now);

    void delete(UUID id);

    /** Everywhere, invitations too. */
    List<ShopStaffMember> deleteByStaff(String staffKeycloakSub);

    /** Empty without an approved application. */
    Optional<String> findShopName(String ownerKeycloakSub);

    /** The accepted staff with the permission, without blocked ones. */
    List<String> findStaffWith(String ownerKeycloakSub, ShopPermission permission);

    record StaffRow(ShopStaffMember member, String username, String displayName) {
    }

    record ShopRow(ShopStaffMember member, String shopName, String ownerName) {
    }

    /** {@code active} is false while the owner or the person is blocked. */
    record Access(ShopStaffMember member, boolean active) {
    }
}
