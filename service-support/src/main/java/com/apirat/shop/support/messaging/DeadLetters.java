package com.apirat.shop.support.messaging;

import com.apirat.shop.support.persistence.DatabaseFailure;
import org.apache.kafka.common.TopicPartition;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;

/** Where events go that a consumer cannot process. */
public final class DeadLetters {

    public static final String SUFFIX = "-dlt";

    private DeadLetters() {}

    /**
     * Transient failures are retried for about a minute; malformed or inconsistent events go straight
     * to the dead-letter topic so they never block the partition. While the database is away nothing could be
     * processed, so events wait for it, however long that takes.
     */
    static DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate, (record, exception) -> new TopicPartition(record.topic() + SUFFIX, -1));
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, pausesAfter(null));
        errorHandler.setBackOffFunction((record, exception) -> pausesAfter(exception));
        errorHandler.addNotRetryableExceptions(
                JacksonException.class, IllegalArgumentException.class, DataIntegrityViolationException.class);
        return errorHandler;
    }

    static BackOff pausesAfter(Exception exception) {
        ExponentialBackOff backOff = new ExponentialBackOff(500, 2);
        backOff.setMaxInterval(10_000);
        if (!DatabaseFailure.isUnreachable(exception)) {
            backOff.setMaxElapsedTime(60_000);
        }
        return backOff;
    }
}
