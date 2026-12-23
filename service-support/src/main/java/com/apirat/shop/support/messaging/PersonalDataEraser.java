package com.apirat.shop.support.messaging;

import com.apirat.shop.support.port.PersonalData;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** For services that hear from another one that somebody deleted their account. They import it. */
@Component
public class PersonalDataEraser {

    private final PersonalData personalData;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public PersonalDataEraser(
            PersonalData personalData, ProcessedEvents processedEvents, TransactionRunner transactions, Clock clock) {
        this.personalData = personalData;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void erase(UUID eventId, String eventType, String keycloakSub) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, eventType, Instant.now(clock))) {
                personalData.erase(keycloakSub);
            }
            return null;
        });
    }
}
