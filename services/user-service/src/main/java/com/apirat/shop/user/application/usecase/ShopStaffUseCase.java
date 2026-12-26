package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.security.ShopPermission;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.application.port.ShopStaffRepository;
import com.apirat.shop.user.application.port.ShopStaffRepository.ShopRow;
import com.apirat.shop.user.application.port.ShopStaffRepository.StaffRow;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.exception.ResourceNotFoundException;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
import com.apirat.shop.user.domain.model.ShopStaffMember;
import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Sellers let others work for their shop. Nobody has access before accepting the invitation. The other services hear
 * about it and decide with their own copy, see {@link ShopStaffChangedEvent}.
 */
public class ShopStaffUseCase {

    private static final int MAX_STAFF = 20;

    private final ShopStaffRepository staff;
    private final UserAccountRepository users;
    private final IdentityProvider identityProvider;
    private final NotificationRepository notifications;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ShopStaffUseCase(
            ShopStaffRepository staff,
            UserAccountRepository users,
            IdentityProvider identityProvider,
            NotificationRepository notifications,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.staff = staff;
        this.users = users;
        this.identityProvider = identityProvider;
        this.notifications = notifications;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<StaffRow> listStaff(String ownerSub) {
        return staff.findByOwner(ownerSub);
    }

    public List<ShopRow> listShops(String staffSub) {
        return staff.findByStaff(staffSub);
    }

    public void invite(UserAccount owner, String username, Set<ShopPermission> permissions) {
        transactions.inTransaction(() -> {
            // Locked, so that two requests cannot pass the limit together
            users.findByIdForUpdate(owner.id()).orElseThrow(() -> new ResourceNotFoundException("User not found"));
            String shopName = staff.findShopName(owner.keycloakSub())
                    .orElseThrow(() -> new ResourceNotFoundException("Shop not found"));
            UserAccount person = users.findActiveByUsername(username)
                    .orElseThrow(() -> new BusinessConflictException("staff-unknown", "No such username"));
            requireNoDuties(person);
            if (staff.findByOwner(owner.keycloakSub()).size() >= MAX_STAFF) {
                throw new BusinessConflictException("staff-limit", "A shop has %d staff at most".formatted(MAX_STAFF));
            }
            Instant now = Instant.now(clock);
            if (!staff.insert(new ShopStaffMember(
                    UUID.randomUUID(), owner.keycloakSub(), person.keycloakSub(), permissions, now, null))) {
                throw new BusinessConflictException("staff-already-invited", "Already works here or was invited");
            }
            notifications.insert(
                    Notification.aboutShop(person.keycloakSub(), NotificationKind.STAFF_INVITED, shopName, now));
            return null;
        });
    }

    public void changePermissions(String ownerSub, UUID id, Set<ShopPermission> permissions) {
        transactions.inTransaction(() -> {
            ShopStaffMember member = ofOwner(id, ownerSub);
            staff.updatePermissions(id, permissions);
            publishAccess(member.staffKeycloakSub(), Instant.now(clock));
            return null;
        });
    }

    public void remove(String ownerSub, UUID id) {
        transactions.inTransaction(() -> {
            end(ofOwner(id, ownerSub), Instant.now(clock));
            return null;
        });
    }

    public void accept(UserAccount person, UUID id) {
        transactions.inTransaction(() -> {
            // Locked, so that nobody approves a shop for this account meanwhile
            users.findByIdForUpdate(person.id()).orElseThrow(() -> new ResourceNotFoundException("User not found"));
            ShopStaffMember member = ofStaff(id, person.keycloakSub());
            if (member.accepted()) {
                return null;
            }
            requireNoDuties(person);
            Instant now = Instant.now(clock);
            if (!staff.accept(id, now)) {
                throw new BusinessConflictException("staff-elsewhere", "Already works for another shop");
            }
            publishAccess(person.keycloakSub(), now);
            return null;
        });
    }

    /** Declines the invitation or stops working there. */
    public void leave(String staffSub, UUID id) {
        transactions.inTransaction(() -> {
            end(ofStaff(id, staffSub), Instant.now(clock));
            return null;
        });
    }

    /** In the transaction that blocks or unblocks somebody, who can be an owner or work for one. */
    void onBlockedChanged(String keycloakSub, Instant now) {
        publishAccess(keycloakSub, now);
    }

    /** In the transaction in which somebody gets an own shop or deletes the account. */
    void leaveAll(String staffSub, Instant now) {
        staff.deleteByStaff(staffSub).forEach(member -> publishEnd(member, now));
    }

    private void publishAccess(String keycloakSub, Instant now) {
        staff.findAccess(keycloakSub)
                .forEach(access -> publish(
                        access.member(), access.active() ? access.member().permissions() : Set.of(), now));
    }

    private void end(ShopStaffMember member, Instant now) {
        staff.delete(member.id());
        publishEnd(member, now);
    }

    private void publishEnd(ShopStaffMember member, Instant now) {
        if (member.accepted()) {
            publish(member, Set.of(), now);
        }
    }

    private void publish(ShopStaffMember member, Set<ShopPermission> permissions, Instant now) {
        outbox.append(
                ShopStaffChangedEvent.TOPIC,
                "shop-staff",
                member.staffKeycloakSub(),
                now,
                new ShopStaffChangedEvent(member.staffKeycloakSub(), member.ownerKeycloakSub(), permissions, now));
    }

    private ShopStaffMember ofOwner(UUID id, String ownerSub) {
        return staff.findForUpdate(id, ownerSub)
                .filter(member -> member.ownerKeycloakSub().equals(ownerSub))
                .orElseThrow(() -> new ResourceNotFoundException("Staff not found"));
    }

    private ShopStaffMember ofStaff(UUID id, String staffSub) {
        return staff.findForUpdate(id, staffSub)
                .filter(member -> member.staffKeycloakSub().equals(staffSub))
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
    }

    /** Sellers have a shop of their own, and admins decide about shops. */
    private void requireNoDuties(UserAccount person) {
        if (identityProvider.isSeller(person.keycloakSub()) || identityProvider.isAdmin(person.keycloakSub())) {
            throw new BusinessConflictException("staff-has-duties", "Sellers and admins cannot work for a shop");
        }
    }
}
