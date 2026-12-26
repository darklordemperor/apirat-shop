package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.QuestionRepository.QuestionPage;
import com.apirat.shop.catalog.application.port.QuestionRepository.ShopQuestion;
import com.apirat.shop.catalog.application.port.QuestionRepository.ShopQuestionPage;
import com.apirat.shop.catalog.application.usecase.ProductQuestionsUseCase;
import com.apirat.shop.catalog.domain.model.Question;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class QuestionController {

    private static final String OF_PRODUCT = "/api/v1/products/{productId}/questions";
    private static final String OF_SHOP = "/api/v1/seller/questions";

    private final ProductQuestionsUseCase questions;

    public QuestionController(ProductQuestionsUseCase questions) {
        this.questions = questions;
    }

    /** Public. Only those that the shop has answered. */
    @GetMapping(OF_PRODUCT)
    public QuestionPageResponse list(
            @PathVariable UUID productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "5") int size) {
        return QuestionPageResponse.from(questions.list(productId, page, size));
    }

    /** Those of the customer that wait for an answer. */
    @GetMapping(OF_PRODUCT + "/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<QuestionResponse> findWaiting(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId) {
        return questions.findWaiting(jwt.getSubject(), productId).stream()
                .map(QuestionResponse::from)
                .toList();
    }

    @PostMapping(OF_PRODUCT)
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ask(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId, @Valid @RequestBody AskRequest request) {
        String username = jwt.getClaimAsString("preferred_username");
        questions.ask(
                jwt.getSubject(),
                username == null || username.isBlank() ? jwt.getSubject() : username,
                productId,
                request.text().strip());
    }

    @DeleteMapping(OF_PRODUCT + "/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOwn(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        questions.deleteOwn(jwt.getSubject(), id);
    }

    @GetMapping(OF_SHOP)
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    public ShopQuestionPageResponse listOfShop(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "false") boolean unanswered,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ShopQuestionPageResponse.from(questions.listOfShop(jwt.getSubject(), unanswered, page, size));
    }

    @PutMapping(OF_SHOP + "/{id}/answer")
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void answer(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody AnswerRequest request) {
        questions.answer(jwt.getSubject(), id, request.text().strip());
    }

    public record AskRequest(@NotBlank @Size(max = 500) String text) {}

    public record AnswerRequest(@NotBlank @Size(max = 1000) String text) {}

    public record QuestionResponse(
            UUID id, String customerName, String text, Instant askedAt, String answer, Instant answeredAt) {

        static QuestionResponse from(Question question) {
            return new QuestionResponse(
                    question.id(),
                    question.customerName(),
                    question.text(),
                    question.askedAt(),
                    question.answer(),
                    question.answeredAt());
        }
    }

    public record QuestionPageResponse(
            List<QuestionResponse> items, int page, int size, long totalItems, long totalPages) {

        static QuestionPageResponse from(QuestionPage page) {
            return new QuestionPageResponse(
                    page.items().stream().map(QuestionResponse::from).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()));
        }
    }

    public record ShopQuestionResponse(
            QuestionResponse question, UUID productId, String productName, String productSlug) {

        static ShopQuestionResponse from(ShopQuestion item) {
            return new ShopQuestionResponse(
                    QuestionResponse.from(item.question()),
                    item.question().productId(),
                    item.productName(),
                    item.productSlug());
        }
    }

    public record ShopQuestionPageResponse(
            List<ShopQuestionResponse> items, int page, int size, long totalItems, long totalPages) {

        static ShopQuestionPageResponse from(ShopQuestionPage page) {
            return new ShopQuestionPageResponse(
                    page.items().stream().map(ShopQuestionResponse::from).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()));
        }
    }
}
