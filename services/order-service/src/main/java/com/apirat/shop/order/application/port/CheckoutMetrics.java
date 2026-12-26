package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.Checkout;
import java.time.Instant;

/** Counts how checkouts move on, and how long that takes. */
public interface CheckoutMetrics {

    void changed(Checkout checkout, Instant now);
}
