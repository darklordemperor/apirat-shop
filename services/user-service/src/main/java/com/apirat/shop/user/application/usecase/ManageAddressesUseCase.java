package com.apirat.shop.user.application.usecase;

import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.DeliveryAddressRepository;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.exception.ResourceNotFoundException;
import com.apirat.shop.user.domain.model.DeliveryAddress;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** The address book of a customer. As long as it has an address, exactly one of them is the default. */
public class ManageAddressesUseCase {

    public record AddressDetails(String recipientName, String phone, String address, String postalCode) {}

    private final DeliveryAddressRepository addresses;
    private final UserAccountRepository users;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageAddressesUseCase(
            DeliveryAddressRepository addresses,
            UserAccountRepository users,
            TransactionRunner transactions,
            Clock clock) {
        this.addresses = addresses;
        this.users = users;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<DeliveryAddress> list(UUID userId) {
        return addresses.findByUserId(userId);
    }

    public DeliveryAddress add(UUID userId, AddressDetails details) {
        return change(userId, saved -> {
            if (saved.size() >= DeliveryAddress.MAX_PER_USER) {
                throw new BusinessConflictException(
                        "address-book-full",
                        "At most %d addresses can be saved".formatted(DeliveryAddress.MAX_PER_USER));
            }
            DeliveryAddress added = new DeliveryAddress(
                    UUID.randomUUID(),
                    userId,
                    details.recipientName().strip(),
                    details.phone(),
                    details.address().strip(),
                    details.postalCode(),
                    saved.isEmpty(),
                    Instant.now(clock));
            addresses.insert(added);
            return added;
        });
    }

    public DeliveryAddress update(UUID userId, UUID id, AddressDetails details) {
        return change(userId, saved -> {
            DeliveryAddress current = require(saved, id);
            DeliveryAddress updated = new DeliveryAddress(
                    id,
                    userId,
                    details.recipientName().strip(),
                    details.phone(),
                    details.address().strip(),
                    details.postalCode(),
                    current.isDefault(),
                    current.createdAt());
            addresses.update(updated);
            return updated;
        });
    }

    public void setDefault(UUID userId, UUID id) {
        change(userId, saved -> {
            require(saved, id);
            addresses.setDefault(userId, id);
            return null;
        });
    }

    /** The newest of the others takes over from a deleted default. */
    public void delete(UUID userId, UUID id) {
        change(userId, saved -> {
            DeliveryAddress deleted = require(saved, id);
            addresses.delete(id);
            if (deleted.isDefault() && saved.size() > 1) {
                addresses.setDefault(userId, saved.get(1).id());
            }
            return null;
        });
    }

    /** One change of an address book at a time: the limit and the default depend on all of its addresses. */
    private <T> T change(UUID userId, Function<List<DeliveryAddress>, T> action) {
        return transactions.inTransaction(() -> {
            users.findByIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
            return action.apply(addresses.findByUserId(userId));
        });
    }

    private static DeliveryAddress require(List<DeliveryAddress> saved, UUID id) {
        return saved.stream()
                .filter(address -> address.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Address not found"));
    }
}
