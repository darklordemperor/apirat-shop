package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.AutoReply;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Automatic answers in chats, and how fast shops answer themselves. */
public interface AutoReplyRepository {

    Optional<AutoReply> find(UUID shopId);

    /** {@code reply} is null for none. */
    void save(UUID shopId, AutoReply reply);

    /** Empty when too few customers asked. */
    Optional<ResponseTime> findResponseTime(UUID shopId);

    /**
     * Counts for every shop how it answered what customers asked since then. What is younger than a day counts only when
     * it was answered. Automatic answers are none.
     */
    void countResponseTimes(Instant since, Instant now, int minQuestions);

    /**
     * {@code answeredPercent} of the questions got an answer within a day; half of these answers came within
     * {@code typicalMinutes}, which is null when there was none.
     */
    record ResponseTime(int answeredPercent, Integer typicalMinutes) {}
}
