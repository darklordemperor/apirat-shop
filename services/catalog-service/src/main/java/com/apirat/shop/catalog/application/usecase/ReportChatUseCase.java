package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ChatReportRepository;
import com.apirat.shop.catalog.application.port.ChatReportRepository.ReportPage;
import com.apirat.shop.catalog.application.port.ConversationRepository;
import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.ChatMessage;
import com.apirat.shop.catalog.domain.model.ChatReport;
import com.apirat.shop.catalog.domain.model.Conversation;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Admins see what customers and shops write to each other only when one of them reports it. */
public class ReportChatUseCase {

    private static final int MESSAGES_AT_ONCE = 50;

    private final ChatReportRepository reports;
    private final ConversationRepository conversations;
    private final ChatUseCase chat;
    private final PictureStorage storage;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReportChatUseCase(
            ChatReportRepository reports,
            ConversationRepository conversations,
            ChatUseCase chat,
            PictureStorage storage,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        this.reports = reports;
        this.conversations = conversations;
        this.chat = chat;
        this.storage = storage;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void reportAsCustomer(String customerSub, UUID shopId, String reason) {
        report(
                conversations
                        .find(shopId, customerSub)
                        .orElseThrow(() -> new ResourceNotFoundException("Conversation not found")),
                false,
                reason);
    }

    public void reportAsShop(String sellerSub, UUID conversationId, String reason) {
        report(chat.requireOfShop(sellerSub, conversationId), true, reason);
    }

    public ReportPage list(int page, int size) {
        return reports.findAll(Math.max(0, page), Math.clamp(size, 1, 50));
    }

    /** The newest messages before the one with the id {@code before}, or the last ones when it is null. */
    public List<ChatMessage> read(UUID reportId, Long before) {
        ChatReport report = require(reportId);
        long end = report.untilMessageId() + 1;
        return conversations.findBefore(
                report.conversationId(), before == null ? end : Math.min(before, end), MESSAGES_AT_ONCE);
    }

    public PictureFile picture(UUID reportId, UUID pictureId) {
        ChatReport report = require(reportId);
        if (!conversations.hasPicture(report.conversationId(), pictureId, report.untilMessageId())) {
            throw new ResourceNotFoundException("Picture not found");
        }
        return storage.read(pictureId, false).orElseThrow(() -> new ResourceNotFoundException("Picture not found"));
    }

    /** With {@code closeChat} neither side can write any more; otherwise nothing changes for them. */
    public void decide(UUID reportId, boolean closeChat, String reason, Admin admin) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            ChatReport report = require(reportId);
            // Nobody can write between the decision and the end of the conversation
            Conversation conversation = conversations
                    .lock(report.conversationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
            boolean decided = closeChat ? reports.closeChat(conversation.id(), now) : reports.dismiss(reportId, now);
            if (!decided) {
                throw new BusinessConflictException("already-reviewed", "The report was decided already");
            }
            if (closeChat) {
                conversations.close(conversation.id(), now);
                chat.tellOpenPages(conversation, now);
            }
            actions.append(
                    admin,
                    closeChat ? "CHAT_CLOSED" : "CHAT_REPORT_DISMISSED",
                    new Target(conversation.id(), report.shopName() + " – " + report.customerName()),
                    reason,
                    now);
            return null;
        });
    }

    private void report(Conversation conversation, boolean byShop, String reason) {
        if (conversation.closed()) {
            throw new BusinessConflictException("chat-closed", "The conversation is closed");
        }
        if (!reports.add(conversation.id(), byShop, reason, Instant.now(clock))) {
            throw new BusinessConflictException("already-reported", "The conversation is reported already");
        }
    }

    private ChatReport require(UUID reportId) {
        return reports.find(reportId).orElseThrow(() -> new ResourceNotFoundException("Report not found"));
    }
}
