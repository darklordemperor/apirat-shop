package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.DeliveryAddress;
import java.util.List;
import java.util.UUID;

public interface DeliveryAddressRepository {

    /** The default first, then the newest. */
    List<DeliveryAddress> findByUserId(UUID userId);

    void insert(DeliveryAddress address);

    /** Changes everything but the default mark. */
    void update(DeliveryAddress address);

    void delete(UUID id);

    void setDefault(UUID userId, UUID id);
}
