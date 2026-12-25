package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ContentReportRepository;
import com.apirat.shop.catalog.application.port.ContentReportRepository.ReportPage;
import com.apirat.shop.catalog.application.port.QuestionRepository;
import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase.ProductDetail;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.ContentReport.Complaint;
import com.apirat.shop.catalog.domain.model.ContentReport.Target;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;

/** People tell admins about products, reviews and questions that should not be here. */
public class ReportContentUseCase {

    /** So that nobody can keep the admins busy alone. */
    private static final int MAX_OPEN = 20;

    private final ContentReportRepository reports;
    private final ReviewRepository reviews;
    private final QuestionRepository questions;
    private final BrowseCatalogUseCase catalog;
    private final ModerateProductUseCase moderateProduct;
    private final ReviewProductUseCase reviewProduct;
    private final ProductQuestionsUseCase productQuestions;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReportContentUseCase(
            ContentReportRepository reports,
            ReviewRepository reviews,
            QuestionRepository questions,
            BrowseCatalogUseCase catalog,
            ModerateProductUseCase moderateProduct,
            ReviewProductUseCase reviewProduct,
            ProductQuestionsUseCase productQuestions,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        this.reports = reports;
        this.reviews = reviews;
        this.questions = questions;
        this.catalog = catalog;
        this.moderateProduct = moderateProduct;
        this.reviewProduct = reviewProduct;
        this.productQuestions = productQuestions;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Sellers can report the reviews and questions of their own products too. */
    public void report(String reporterKeycloakSub, Target target, Complaint complaint) {
        ProductDetail product = catalog.getProduct(target.productId().toString());
        if (target.reviewId() != null) {
            reviews.findById(target.reviewId())
                    .filter(review -> review.productId().equals(target.productId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Review not found"));
        } else if (target.questionId() != null) {
            questions
                    .findById(target.questionId())
                    .filter(question -> question.productId().equals(target.productId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Question not found"));
        } else if (product.shop().ownerKeycloakSub().equals(reporterKeycloakSub)) {
            throw new BusinessConflictException("own-shop", "This is your own product");
        }
        if (reports.countBy(reporterKeycloakSub) >= MAX_OPEN) {
            throw new BusinessConflictException(
                    "too-many-reports", "%d reports wait for a decision already".formatted(MAX_OPEN));
        }
        if (!reports.add(target, reporterKeycloakSub, complaint, Instant.now(clock))) {
            throw new BusinessConflictException("content-reported", "This is reported already");
        }
    }

    public ReportPage list(int page, int size) {
        return reports.findAll(Math.max(0, page), Math.clamp(size, 1, 50));
    }

    /** With {@code remove} the product is blocked, or the review or question deleted; otherwise nothing changes for anybody. */
    public void decide(Target target, boolean remove, String reason, Admin admin) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (!reports.decide(target, remove, now)) {
                throw new BusinessConflictException("already-reviewed", "The report was decided already");
            }
            if (!remove) {
                String name = catalog.getProduct(target.productId().toString())
                        .product()
                        .name();
                actions.append(
                        admin, "CONTENT_REPORT_DISMISSED", new AdminActionLog.Target(target.id(), name), reason, now);
            } else if (target.reviewId() != null) {
                reviewProduct.deleteAsAdmin(target.reviewId(), admin, reason);
            } else if (target.questionId() != null) {
                productQuestions.deleteAsAdmin(target.questionId(), admin, reason);
            } else {
                moderateProduct.setBlocked(target.productId(), true, admin, reason);
            }
            return null;
        });
    }
}
