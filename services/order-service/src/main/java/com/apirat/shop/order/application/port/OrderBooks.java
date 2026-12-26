package com.apirat.shop.order.application.port;

import com.apirat.shop.contracts.events.OrderBooksEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What other services should have recorded about the checkouts. */
public interface OrderBooks {

    /** False when another instance already takes care of that day. */
    boolean claim(LocalDate day, Instant now);

    /** Paid and cancelled checkouts that changed after {@code since}, together with their orders, but not after {@code until}. */
    List<UUID> findFinished(Instant since, Instant until);

    List<OrderBooksEvent.Checkout> read(List<UUID> checkoutIds);
}
