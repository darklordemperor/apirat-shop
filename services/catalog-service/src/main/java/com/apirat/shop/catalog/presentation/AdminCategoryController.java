package com.apirat.shop.catalog.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.catalog.application.port.CategoryRepository.Usage;
import com.apirat.shop.catalog.application.usecase.ManageCategoriesUseCase;
import com.apirat.shop.catalog.presentation.CatalogResponses.CategoryResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/categories")
@PreAuthorize("hasRole('ADMIN')")
public class AdminCategoryController {

    private final ManageCategoriesUseCase categories;

    public AdminCategoryController(ManageCategoriesUseCase categories) {
        this.categories = categories;
    }

    @GetMapping
    public List<ManagedCategoryResponse> list() {
        return categories.list().stream().map(ManagedCategoryResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRequest request) {
        return CategoryResponse.from(
                categories.create(request.slug(), request.name().strip(), request.parentId(), adminOf(jwt)));
    }

    @PatchMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rename(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody RenameRequest request) {
        categories.rename(id, request.name().strip(), adminOf(jwt));
    }

    @PutMapping("/{id}/parent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, @RequestBody MoveRequest request) {
        categories.move(id, request.parentId(), adminOf(jwt));
    }

    /** Names every category once, in the order customers should see. */
    @PutMapping("/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reorder(@RequestBody List<UUID> ids) {
        categories.reorder(ids);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DeleteRequest request) {
        categories.delete(id, request.moveProductsTo(), adminOf(jwt), request.reason());
    }

    public record CreateRequest(
            @NotNull
            @Size(max = 80)
            @Pattern(
                    regexp = "[a-z0-9]+(-[a-z0-9]+)*",
                    message = "must be small letters and digits with dashes between")
            String slug,

            @NotBlank @Size(max = 60) String name,
            UUID parentId) {}

    /** {@code parentId} is null to make it a main category. */
    public record MoveRequest(UUID parentId) {}

    public record RenameRequest(@NotBlank @Size(max = 60) String name) {}

    public record DeleteRequest(
            @NotNull UUID moveProductsTo,
            @NotBlank @Size(max = 500) String reason) {}

    record ManagedCategoryResponse(UUID id, String slug, String name, UUID parentId, long products) {

        static ManagedCategoryResponse from(Usage usage) {
            return new ManagedCategoryResponse(
                    usage.category().id(),
                    usage.category().slug(),
                    usage.category().name(),
                    usage.category().parentId(),
                    usage.products());
        }
    }
}
