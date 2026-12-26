package com.apirat.shop.support.web;

import com.apirat.shop.support.messaging.DeadLetterInbox;
import com.apirat.shop.support.messaging.DeadLetterInbox.DeadLetter;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Each service answers under its own name, so the gateway can tell them apart. */
@RestController
@RequestMapping("/api/v1/admin/dead-letters/${spring.application.name}")
@PreAuthorize("hasRole('ADMIN')")
public class DeadLetterController {

    private final DeadLetterInbox deadLetters;

    public DeadLetterController(DeadLetterInbox deadLetters) {
        this.deadLetters = deadLetters;
    }

    @GetMapping
    public List<DeadLetter> listPending() {
        return deadLetters.findPending();
    }

    @PostMapping("/{id}/replay")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void replay(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        check(deadLetters.replay(id, jwt.getSubject()));
    }

    @PostMapping("/{id}/discard")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discard(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        check(deadLetters.discard(id, jwt.getSubject()));
    }

    private static void check(DeadLetterInbox.Result result) {
        switch (result) {
            case DONE -> {}
            case NOT_FOUND ->
                throw failure(HttpStatus.NOT_FOUND, "dead-letter-decided", "Dead letter not found or already decided");
            case EXPIRED ->
                throw failure(
                        HttpStatus.CONFLICT,
                        "dead-letter-expired",
                        "The event is too old to be replayed safely; it can only be discarded");
        }
    }

    private static ErrorResponseException failure(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(ProblemDetailSupport.typeOf(code));
        return new ErrorResponseException(status, problem, null);
    }
}
