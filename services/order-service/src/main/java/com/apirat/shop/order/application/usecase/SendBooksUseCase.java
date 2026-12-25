package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.order.application.port.OrderBooks;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Tells the services that hold money and stock what they should have recorded, so that they can compare. Every
 * checkout of the last weeks is sent every night: a difference then goes away by itself once it is corrected.
 */
public class SendBooksUseCase {

    private static final ZoneId BANGKOK = ZoneId.of("Asia/Bangkok");
    /** Far below the largest message that Kafka accepts, also when every checkout has many items. */
    private static final int PER_EVENT = 100;

    private final OrderBooks books;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final Duration lookBack;
    private final Duration settleWithin;

    public SendBooksUseCase(
            OrderBooks books,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            Duration lookBack,
            Duration settleWithin) {
        this.books = books;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
        this.lookBack = lookBack;
        this.settleWithin = settleWithin;
    }

    /** Once a day, whichever instance is first. Returns how many checkouts were sent. */
    public int sendDaily() {
        Instant now = Instant.now(clock);
        boolean first = transactions.inTransaction(() -> books.claim(LocalDate.ofInstant(now, BANGKOK), now));
        return first ? send() : 0;
    }

    public int send() {
        Instant now = Instant.now(clock);
        // Events may still be on their way for what changed just now
        Instant until = now.minus(settleWithin);
        List<UUID> finished = books.findFinished(now.minus(lookBack), until);
        // Also without any checkout, so that the others know they were asked
        for (int from = 0; from == 0 || from < finished.size(); from += PER_EVENT) {
            List<UUID> some = finished.subList(from, Math.min(from + PER_EVENT, finished.size()));
            transactions.inTransaction(() -> {
                List<OrderBooksEvent.Checkout> checkouts = some.isEmpty() ? List.of() : books.read(some);
                outbox.append(
                        OrderBooksEvent.TOPIC,
                        "books",
                        UUID.randomUUID().toString(),
                        now,
                        new OrderBooksEvent(until, checkouts));
                return null;
            });
        }
        return finished.size();
    }
}
