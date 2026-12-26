package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase.ProductPage;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.presentation.CatalogResponses.SellerVariantResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Prices of many products in one table. */
@RestController
@RequestMapping("/api/v1/seller/products/prices")
@PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
public class ProductPriceController {

    private static final int MAX_PRODUCTS = 20;

    private final ManageSellerCatalogUseCase sellerCatalog;

    public ProductPriceController(ManageSellerCatalogUseCase sellerCatalog) {
        this.sellerCatalog = sellerCatalog;
    }

    @GetMapping
    public PricePageResponse list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page) {
        return PricePageResponse.from(sellerCatalog.listWholeProducts(jwt.getSubject(), q, page, MAX_PRODUCTS));
    }

    /** Every product is saved on its own: the answer says which ones were not, and why. */
    @PutMapping
    public List<PriceChangeResponse> change(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody @NotEmpty @Size(max = MAX_PRODUCTS) List<@NotNull @Valid PriceChangeRequest> changes) {
        // Without a shop there is no point in reporting every product
        sellerCatalog.getShop(jwt.getSubject());
        return changes.stream().map(change -> change(jwt.getSubject(), change)).toList();
    }

    private PriceChangeResponse change(String sellerSub, PriceChangeRequest change) {
        try {
            sellerCatalog.changePrices(
                    sellerSub,
                    change.productId(),
                    change.version(),
                    change.variants().stream()
                            .collect(Collectors.toMap(VariantPrice::id, VariantPrice::price, (first, last) -> last)));
            return new PriceChangeResponse(change.productId(), null);
        } catch (InvalidProductException ex) {
            return new PriceChangeResponse(change.productId(), ex.code());
        } catch (BusinessConflictException ex) {
            return new PriceChangeResponse(change.productId(), ex.code());
        } catch (ResourceNotFoundException ex) {
            return new PriceChangeResponse(change.productId(), "product-changed");
        }
    }

    /** {@code version} is the value last read by the client. */
    public record PriceChangeRequest(
            @NotNull UUID productId,
            @NotNull Long version,
            @NotEmpty @Size(max = 100) List<@NotNull @Valid VariantPrice> variants) {}

    public record VariantPrice(
            @NotNull UUID id,

            @NotNull @DecimalMin("0.01") @Digits(integer = 9, fraction = 2)
            BigDecimal price) {}

    /** {@code code} is null when it was saved, otherwise one of those in problem.ts. */
    public record PriceChangeResponse(UUID productId, String code) {}

    public record PricedProductResponse(
            UUID id, String name, String imageUrl, long version, List<SellerVariantResponse> variants) {
        static PricedProductResponse from(Product product) {
            return new PricedProductResponse(
                    product.id(),
                    product.name(),
                    product.imageUrl(),
                    product.version(),
                    product.variants().stream().map(SellerVariantResponse::from).toList());
        }
    }

    public record PricePageResponse(
            List<PricedProductResponse> items, int page, int size, long totalItems, long totalPages) {
        static PricePageResponse from(ProductPage page) {
            return new PricePageResponse(
                    page.items().stream().map(PricedProductResponse::from).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()));
        }
    }
}
