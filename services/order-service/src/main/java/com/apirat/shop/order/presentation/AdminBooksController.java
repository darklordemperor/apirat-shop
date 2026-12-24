package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.usecase.SendBooksUseCase;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Compares the records now instead of at night. What the other services find is under their own names. */
@RestController
@RequestMapping("/api/v1/admin/books/checks")
@PreAuthorize("hasRole('ADMIN')")
public class AdminBooksController {

    private final SendBooksUseCase books;

    public AdminBooksController(SendBooksUseCase books) {
        this.books = books;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SentResponse check() {
        return new SentResponse(books.send());
    }

    public record SentResponse(int checkouts) {
    }
}
