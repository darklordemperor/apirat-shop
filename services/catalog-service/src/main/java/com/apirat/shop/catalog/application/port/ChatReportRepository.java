package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.ChatReport;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Only knows the reports that wait for a decision. */
public interface ChatReportRepository {

    /** Returns false when this side has reported the conversation already. */
    boolean add(UUID conversationId, boolean byShop, String reason, Instant now);

    boolean isReported(UUID conversationId, boolean byShop);

    Optional<ChatReport> find(UUID id);

    /** Longest waiting first. */
    ReportPage findAll(int page, int size);

    /** Returns false when it was decided already. */
    boolean dismiss(UUID id, Instant now);

    /** Decides all reports of the conversation. Returns false when there was none. */
    boolean closeChat(UUID conversationId, Instant now);

    record ReportPage(List<ChatReport> items, int page, int size, long totalItems) {
    }
}
