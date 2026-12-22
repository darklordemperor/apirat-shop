package com.apirat.shop.user.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A customer's request to open a shop. Its id becomes the shop id once approved.
 */
public record SellerApplication(
        UUID id,
        UUID userId,
        String shopName,
        String description,
        String phone,
        String pickupAddress,
        SellerApplicationStatus status,
        String rejectionReason,
        String reviewedBy,
        Instant reviewedAt,
        Instant createdAt
) {
    public SellerApplication {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(shopName, "shopName must not be null");
        Objects.requireNonNull(description, "description must not be null");
        Objects.requireNonNull(phone, "phone must not be null");
        Objects.requireNonNull(pickupAddress, "pickupAddress must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public static SellerApplication submit(
            UUID userId,
            String shopName,
            String description,
            String phone,
            String pickupAddress,
            Instant now
    ) {
        return new SellerApplication(
                UUID.randomUUID(),
                userId,
                shopName.strip(),
                description.strip(),
                phone.strip(),
                pickupAddress.strip(),
                SellerApplicationStatus.PENDING,
                null,
                null,
                null,
                now
        );
    }
}
