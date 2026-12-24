package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.usecase.PopularSearchesUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A product slug ends in an id, so none is called "popular-searches". */
@RestController
@RequestMapping("/api/v1/products/popular-searches")
public class PopularSearchController {

    private final PopularSearchesUseCase searches;

    public PopularSearchController(PopularSearchesUseCase searches) {
        this.searches = searches;
    }

    @GetMapping
    public List<String> list() {
        return searches.list();
    }

    /** Only with a login: without one nobody could tell many customers from one who is persistent. */
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void count(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SearchRequest request) {
        searches.count(jwt.getSubject(), request.q());
    }

    public record SearchRequest(@NotBlank @Size(max = 100) String q) {
    }
}
