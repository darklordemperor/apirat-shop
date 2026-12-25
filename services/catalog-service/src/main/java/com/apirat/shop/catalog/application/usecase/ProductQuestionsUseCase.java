package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.QuestionRepository;
import com.apirat.shop.catalog.application.port.QuestionRepository.QuestionPage;
import com.apirat.shop.catalog.application.port.QuestionRepository.ShopQuestionPage;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase.ProductDetail;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.Question;
import com.apirat.shop.catalog.domain.model.Review;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Customers ask about a product and its shop answers, once each. The answer is public and can be changed. */
public class ProductQuestionsUseCase {

    /** A customer can ask about a product again when the shop has answered. */
    static final int MAX_WAITING = 3;

    private final QuestionRepository questions;
    private final BrowseCatalogUseCase catalog;
    private final ManageSellerCatalogUseCase sellerCatalog;
    private final ProductNews news;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ProductQuestionsUseCase(
            QuestionRepository questions,
            BrowseCatalogUseCase catalog,
            ManageSellerCatalogUseCase sellerCatalog,
            ProductNews news,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        this.questions = questions;
        this.catalog = catalog;
        this.sellerCatalog = sellerCatalog;
        this.news = news;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    public QuestionPage list(UUID productId, int page, int size) {
        catalog.getProduct(productId.toString());
        return questions.findAnswered(productId, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public List<Question> findWaiting(String customerKeycloakSub, UUID productId) {
        return questions.findWaiting(customerKeycloakSub, productId);
    }

    public void ask(String customerKeycloakSub, String username, UUID productId, String text) {
        ProductDetail product = catalog.getProduct(productId.toString());
        if (product.shop().ownerKeycloakSub().equals(customerKeycloakSub)) {
            throw new BusinessConflictException("own-shop", "This is your own product");
        }
        if (questions.findWaiting(customerKeycloakSub, productId).size() >= MAX_WAITING) {
            throw new BusinessConflictException(
                    "questions-waiting", "%d questions wait for an answer already".formatted(MAX_WAITING));
        }
        Instant now = Instant.now(clock);
        transactions.inTransaction(() -> {
            questions.add(new Question(
                    UUID.randomUUID(),
                    productId,
                    customerKeycloakSub,
                    Review.shortened(username),
                    text,
                    now,
                    null,
                    null));
            news.tell(product.shop().ownerKeycloakSub(), Kind.QUESTION_ASKED, product.product(), product.shop(), now);
            return null;
        });
    }

    public void deleteOwn(String customerKeycloakSub, UUID questionId) {
        questions.delete(require(questionId, customerKeycloakSub).id());
    }

    public ShopQuestionPage listOfShop(String sellerSub, boolean unansweredOnly, int page, int size) {
        Shop shop = sellerCatalog.getShop(sellerSub);
        return questions.findByShop(shop.id(), unansweredOnly, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    /** The customer hears only of the first answer. */
    public void answer(String sellerSub, UUID questionId, String text) {
        transactions.inTransaction(() -> {
            Shop shop = sellerCatalog.requireActiveShop(sellerSub);
            Question question = questions.findById(questionId).orElseThrow(ProductQuestionsUseCase::notFound);
            Product product = sellerCatalog.getProduct(sellerSub, question.productId());
            Instant now = Instant.now(clock);
            if (!questions.setAnswer(questionId, text, now)) {
                throw notFound();
            }
            if (question.answer() == null) {
                news.tell(question.customerKeycloakSub(), Kind.QUESTION_ANSWERED, product, shop, now);
            }
            return null;
        });
    }

    public void deleteAsAdmin(UUID questionId, Admin admin, String reason) {
        transactions.inTransaction(() -> {
            Question question = questions.findById(questionId).orElseThrow(ProductQuestionsUseCase::notFound);
            String product = catalog.getProduct(question.productId().toString())
                    .product()
                    .name();
            questions.delete(questionId);
            actions.append(admin, "QUESTION_DELETED", new Target(questionId, product), reason, Instant.now(clock));
            return null;
        });
    }

    private Question require(UUID questionId, String customerKeycloakSub) {
        return questions
                .findById(questionId)
                .filter(question -> question.customerKeycloakSub().equals(customerKeycloakSub))
                .orElseThrow(ProductQuestionsUseCase::notFound);
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Question not found");
    }
}
