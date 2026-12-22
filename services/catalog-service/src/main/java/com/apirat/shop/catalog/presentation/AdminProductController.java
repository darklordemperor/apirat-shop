package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.usecase.ModerateProductUseCase;
import com.apirat.shop.catalog.presentation.CatalogResponses.ManagedProductResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/products")
@PreAuthorize("hasRole('ADMIN')")
public class AdminProductController {

    private final ModerateProductUseCase moderateProduct;

    public AdminProductController(ModerateProductUseCase moderateProduct) {
        this.moderateProduct = moderateProduct;
    }

    @GetMapping
    public PageResponse<ManagedProductResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean blocked,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return PageResponse.from(moderateProduct.list(q, blocked, page, size), ManagedProductResponse::from);
    }

    @PatchMapping("/{id}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setBlocked(@PathVariable UUID id, @Valid @RequestBody BlockRequest request) {
        moderateProduct.setBlocked(id, request.blocked());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        moderateProduct.delete(id);
    }

    public record BlockRequest(@NotNull Boolean blocked) {
    }
}
