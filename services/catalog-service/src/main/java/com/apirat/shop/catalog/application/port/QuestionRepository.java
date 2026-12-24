package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Question;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Pages have the newest first. */
public interface QuestionRepository {

    void add(Question question);

    Optional<Question> findById(UUID id);

    QuestionPage findAnswered(UUID productId, int page, int size);

    /** Those of this customer that the shop has not answered yet, newest first. */
    List<Question> findWaiting(String customerKeycloakSub, UUID productId);

    /** Of products that are not deleted. */
    ShopQuestionPage findByShop(UUID shopId, boolean unansweredOnly, int page, int size);

    /** Returns false when the question is gone. */
    boolean setAnswer(UUID id, String answer, Instant answeredAt);

    void delete(UUID id);

    record QuestionPage(List<Question> items, int page, int size, long totalItems) {
    }

    record ShopQuestion(Question question, String productName, String productSlug) {
    }

    record ShopQuestionPage(List<ShopQuestion> items, int page, int size, long totalItems) {
    }
}
