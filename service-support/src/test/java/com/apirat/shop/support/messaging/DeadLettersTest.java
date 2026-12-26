package com.apirat.shop.support.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.BackOffExecution;

class DeadLettersTest {

    @Test
    void waitsForTheDatabaseHoweverLongItIsAway() {
        assertNotEquals(
                BackOffExecution.STOP,
                pauseAfterManyAttempts(new CannotCreateTransactionException(
                        "x", new SQLTransientConnectionException("no connection in time"))));
        // PostgreSQL is starting, or ended the connection
        assertNotEquals(BackOffExecution.STOP, pauseAfterManyAttempts(new SQLException("x", "57P03")));
        assertNotEquals(BackOffExecution.STOP, pauseAfterManyAttempts(new SQLException("x", "08006")));
    }

    @Test
    void givesUpAfterAMinuteWhenTheEventItselfMayBeTheReason() {
        assertEquals(BackOffExecution.STOP, pauseAfterManyAttempts(new IllegalStateException("x")));
        // Too slow, or never gets its row
        assertEquals(BackOffExecution.STOP, pauseAfterManyAttempts(new SQLException("x", "57014")));
        assertEquals(BackOffExecution.STOP, pauseAfterManyAttempts(new SQLException("x", "55P03")));
    }

    private static long pauseAfterManyAttempts(Exception exception) {
        BackOffExecution pauses = DeadLetters.pausesAfter(exception).start();
        long last = 0;
        for (int attempt = 0; attempt < 1_000; attempt++) {
            last = pauses.nextBackOff();
        }
        return last;
    }
}
