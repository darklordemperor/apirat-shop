package com.apirat.shop.support.books;

import com.apirat.shop.support.books.JdbcBookDifferences.StoredDifference;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Each service answers under its own name, so the gateway can tell them apart. */
@RestController
@RequestMapping("/api/v1/admin/books/${spring.application.name}")
@PreAuthorize("hasRole('ADMIN')")
public class BookDifferenceController {

    private static final int MAX_NOTE = 500;

    private final JdbcBookDifferences differences;

    public BookDifferenceController(JdbcBookDifferences differences) {
        this.differences = differences;
    }

    @GetMapping
    public List<StoredDifference> listOpen() {
        return differences.findOpen();
    }

    /** Somebody looked into it. It changes no money and no stock. */
    @PostMapping("/{id}/settle")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void settle(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SettleRequest request) {
        if (request.note() == null || request.note().isBlank() || request.note().length() > MAX_NOTE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A note of at most 500 characters is needed");
        }
        if (!differences.settle(id, jwt.getSubject(), request.note().strip())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Difference not found or already settled");
        }
    }

    public record SettleRequest(String note) {
    }
}
