package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.AutoReplyRepository;
import com.apirat.shop.catalog.application.port.AutoReplyRepository.ResponseTime;
import com.apirat.shop.catalog.domain.model.AutoReply;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** What a shop answers while it is closed, and how fast it answers otherwise. */
public class AutoReplyUseCase {

    private static final Duration COUNTED = Duration.ofDays(30);
    /** Fewer say nothing about a shop. */
    private static final int MIN_QUESTIONS = 5;

    private final AutoReplyRepository replies;
    private final ManageSellerCatalogUseCase sellerCatalog;
    private final Clock clock;

    public AutoReplyUseCase(AutoReplyRepository replies, ManageSellerCatalogUseCase sellerCatalog, Clock clock) {
        this.replies = replies;
        this.sellerCatalog = sellerCatalog;
        this.clock = clock;
    }

    public Optional<AutoReply> get(String sellerSub) {
        return replies.find(sellerCatalog.getShop(sellerSub).id());
    }

    /** {@code reply} is null to answer nothing. */
    public void save(String sellerSub, AutoReply reply) {
        replies.save(sellerCatalog.requireActiveShop(sellerSub).id(), reply);
    }

    public Optional<ResponseTime> responseTime(UUID shopId) {
        return replies.findResponseTime(shopId);
    }

    public void countResponseTimes() {
        Instant now = Instant.now(clock);
        replies.countResponseTimes(now.minus(COUNTED), now, MIN_QUESTIONS);
    }
}
