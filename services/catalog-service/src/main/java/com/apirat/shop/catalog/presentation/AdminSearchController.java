package com.apirat.shop.catalog.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.catalog.application.port.SearchTerms.Missed;
import com.apirat.shop.catalog.application.usecase.ManageSynonymsUseCase;
import com.apirat.shop.catalog.domain.model.SynonymGroup;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/search")
@PreAuthorize("hasRole('ADMIN')")
public class AdminSearchController {

    private final ManageSynonymsUseCase synonyms;

    public AdminSearchController(ManageSynonymsUseCase synonyms) {
        this.synonyms = synonyms;
    }

    /** What customers with a login did not find in the last 30 days, without saying who they are. */
    @GetMapping("/missed")
    public List<Missed> listMissed() {
        return synonyms.listMissed();
    }

    @GetMapping("/synonyms")
    public List<SynonymGroup> list() {
        return synonyms.list();
    }

    @PostMapping("/synonyms")
    @ResponseStatus(HttpStatus.CREATED)
    public SynonymGroup create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SynonymsRequest request) {
        return synonyms.create(request.words(), adminOf(jwt));
    }

    @PutMapping("/synonyms/{id}")
    public SynonymGroup change(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SynonymsRequest request) {
        return synonyms.change(id, request.words(), adminOf(jwt));
    }

    @DeleteMapping("/synonyms/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        synonyms.delete(id, adminOf(jwt));
    }

    public record SynonymsRequest(
            @NotNull @Size(min = 2, max = 10) List<@NotBlank @Size(min = 2, max = 50) String> words) {}
}
