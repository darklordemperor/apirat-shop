package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.ParcelStep;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An order has at most two parcels: the one to the customer, and the one with what they return. */
public interface ParcelRepository {

    /** Does nothing when the parcel is followed already. */
    void start(UUID orderId, boolean returning, Instant now);

    void stop(UUID orderId, boolean returning);

    List<DueParcel> findDue(Instant now, int limit);

    /** {@code nextStepAt} is null after the last step. Returns false when the parcel is not where it was any more. */
    boolean reach(DueParcel parcel, Instant now, Instant nextStepAt);

    /** {@code step} is the one it reaches next. */
    record DueParcel(UUID orderId, boolean returning, ParcelStep step) {
    }
}
