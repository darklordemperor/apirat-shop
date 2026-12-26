package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.VariantLookup;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.domain.model.Carrier;
import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.OptionGroup;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.ProductDraft;
import com.apirat.shop.catalog.domain.model.ProductDraft.VariantDraft;
import com.apirat.shop.catalog.domain.model.Sale;
import com.apirat.shop.catalog.domain.model.ShippingOption;
import com.apirat.shop.catalog.domain.model.SizeChart;
import com.apirat.shop.catalog.domain.model.Spec;
import com.apirat.shop.catalog.presentation.CatalogResponses.ManagedProductResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.PageResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.SellerProductResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ShopResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/seller")
@PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
public class SellerCatalogController {

    private final ManageSellerCatalogUseCase sellerCatalog;
    private final VariantLookup variants;

    public SellerCatalogController(ManageSellerCatalogUseCase sellerCatalog, VariantLookup variants) {
        this.sellerCatalog = sellerCatalog;
        this.variants = variants;
    }

    @GetMapping("/shop")
    @PreAuthorize("hasAnyAuthority('ROLE_SELLER', 'SHOP_STAFF')")
    public ShopResponse getShop(@AuthenticationPrincipal Jwt jwt) {
        return ShopResponse.from(sellerCatalog.getShop(jwt.getSubject()));
    }

    @PatchMapping("/shop")
    @PreAuthorize("hasRole('SELLER')")
    public ShopResponse updateShop(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateShopRequest request) {
        return ShopResponse.from(
                sellerCatalog.updateShipping(jwt.getSubject(), request.toOptions(), request.freeShippingFrom()));
    }

    @PutMapping("/shop/profile")
    @PreAuthorize("hasRole('SELLER')")
    public ShopResponse updateProfile(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ShopProfileRequest request) {
        return ShopResponse.from(sellerCatalog.updateProfile(
                jwt.getSubject(), request.name().strip(), request.description().strip()));
    }

    @PutMapping("/shop/holiday")
    @PreAuthorize("hasRole('SELLER')")
    public ShopResponse planHoliday(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody HolidayRequest request) {
        return ShopResponse.from(
                sellerCatalog.planHoliday(jwt.getSubject(), new Holiday(request.closedFrom(), request.opensOn())));
    }

    @DeleteMapping("/shop/holiday")
    @PreAuthorize("hasRole('SELLER')")
    public ShopResponse cancelHoliday(@AuthenticationPrincipal Jwt jwt) {
        return ShopResponse.from(sellerCatalog.cancelHoliday(jwt.getSubject()));
    }

    @GetMapping("/products")
    public PageResponse<ManagedProductResponse> listProducts(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(
                sellerCatalog.listProducts(jwt.getSubject(), q, page, size), ManagedProductResponse::from);
    }

    /** Names variants for the stock warnings. Leaves out what is not for sale and what belongs to others. */
    @GetMapping("/products/variants")
    public List<VariantNameResponse> listVariantNames(
            @AuthenticationPrincipal Jwt jwt, @RequestParam @NotEmpty @Size(max = 100) List<UUID> ids) {
        return variants.findByIds(ids).stream()
                .filter(variant ->
                        variant.sellable() && variant.sellerKeycloakSub().equals(jwt.getSubject()))
                .map(variant -> new VariantNameResponse(
                        variant.variantId(), variant.productId(), variant.productName(), variant.optionLabel()))
                .toList();
    }

    @GetMapping("/products/{id}")
    public SellerProductResponse getProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return SellerProductResponse.from(sellerCatalog.getProduct(jwt.getSubject(), id));
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public SellerProductResponse createProduct(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "false") boolean draft,
            @Valid @RequestBody ProductRequest request) {
        return SellerProductResponse.from(sellerCatalog.createProduct(jwt.getSubject(), request.toDraft(), draft));
    }

    @PutMapping("/products/{id}")
    public SellerProductResponse updateProduct(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody UpdateProductRequest request) {
        return SellerProductResponse.from(sellerCatalog.updateProduct(
                jwt.getSubject(), id, request.version(), request.product().toDraft()));
    }

    @PutMapping("/products/{id}/hidden")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setHidden(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody HiddenRequest request) {
        if (Boolean.TRUE.equals(request.hidden())) {
            sellerCatalog.hide(jwt.getSubject(), id, request.publishAt());
        } else {
            sellerCatalog.show(jwt.getSubject(), id);
        }
    }

    /** The body is the file itself. Reads one byte more than allowed at most, so a huge body never fills the memory. */
    @PutMapping(
            path = "/products/{id}/picture",
            consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp"})
    public PictureResponse replacePicture(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, InputStream body)
            throws IOException {
        byte[] content = body.readNBytes(PictureFile.MAX_BYTES + 1);
        return new PictureResponse(sellerCatalog.replacePicture(jwt.getSubject(), id, content));
    }

    @DeleteMapping("/products/{id}/picture")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removePicture(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        sellerCatalog.removePicture(jwt.getSubject(), id);
    }

    /** {@code value} is a value of the first option group. It is a parameter because it can contain a slash. */
    @PutMapping(
            path = "/products/{id}/option-picture",
            consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp"})
    public PictureResponse replaceOptionPicture(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam String value, InputStream body)
            throws IOException {
        byte[] content = body.readNBytes(PictureFile.MAX_BYTES + 1);
        return new PictureResponse(sellerCatalog.replaceOptionPicture(jwt.getSubject(), id, value, content));
    }

    @DeleteMapping("/products/{id}/option-picture")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeOptionPicture(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam String value) {
        sellerCatalog.removeOptionPicture(jwt.getSubject(), id, value);
    }

    /** One more picture, shown after the others. */
    @PostMapping(
            path = "/products/{id}/pictures",
            consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp"})
    @ResponseStatus(HttpStatus.CREATED)
    public PictureResponse addPicture(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, InputStream body)
            throws IOException {
        byte[] content = body.readNBytes(PictureFile.MAX_BYTES + 1);
        return new PictureResponse(sellerCatalog.addPicture(jwt.getSubject(), id, content));
    }

    /** {@code pictureId} is the last part of the address of the picture. */
    @DeleteMapping("/products/{id}/pictures/{pictureId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeAddedPicture(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID pictureId) {
        sellerCatalog.removeAddedPicture(jwt.getSubject(), id, pictureId);
    }

    @DeleteMapping("/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        sellerCatalog.deleteProduct(jwt.getSubject(), id);
    }

    public record PictureResponse(String imageUrl) {}

    /** {@code publishAt} only counts for hidden products: they come on sale by themselves then. */
    public record HiddenRequest(@NotNull Boolean hidden, Instant publishAt) {}

    /**
     * Both together: without {@code freeShippingFrom} the shop never sends for free. The first option is the usual one,
     * the only one that can be free.
     */
    public record UpdateShopRequest(
            @NotEmpty @Size(max = 7) List<@NotNull @Valid ShippingOptionRequest> shippingOptions,

            @DecimalMin("0.01") @Digits(integer = 9, fraction = 2)
            BigDecimal freeShippingFrom) {
        List<ShippingOption> toOptions() {
            return shippingOptions.stream()
                    .map(option -> new ShippingOption(
                            option.carrier(),
                            option.baseFee(),
                            option.upcountryExtra(),
                            option.remoteExtra(),
                            option.extraKgFee()))
                    .toList();
        }
    }

    public record ShippingOptionRequest(
            @NotNull Carrier carrier,

            @NotNull @PositiveOrZero @Digits(integer = 6, fraction = 2)
            BigDecimal baseFee,

            @NotNull @PositiveOrZero @Digits(integer = 6, fraction = 2)
            BigDecimal upcountryExtra,

            @NotNull @PositiveOrZero @Digits(integer = 6, fraction = 2)
            BigDecimal remoteExtra,

            @NotNull @PositiveOrZero @Digits(integer = 6, fraction = 2)
            BigDecimal extraKgFee) {}

    public record HolidayRequest(
            @NotNull LocalDate closedFrom, @NotNull LocalDate opensOn) {}

    public record ShopProfileRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 1000) String description) {}

    public record SpecRequest(
            @NotBlank @Size(max = 50) String name,
            @NotBlank @Size(max = 200) String value) {}

    /** Without measures and rows it takes the size chart away. */
    public record SizeChartRequest(
            @NotNull @Size(max = ProductDraft.MAX_MEASURES) List<@NotBlank @Size(max = 40) String> measures,

            @NotNull @Size(max = ProductDraft.MAX_SIZES) List<@NotNull @Valid SizeRequest> rows) {}

    /** {@code values}: one for each measure, empty when it is not known. */
    public record SizeRequest(
            @NotBlank @Size(max = 50) String size,

            @NotNull @Size(max = ProductDraft.MAX_MEASURES) List<@NotNull @Size(max = 20) String> values) {}

    /** {@code version} is the value last read by the client; a stale version is rejected with 409. */
    public record UpdateProductRequest(
            @NotNull Long version, @NotNull @Valid ProductRequest product) {}

    /** {@code specs} and {@code sizeChart} are null to leave them as they are. Only a draft can be without a description. */
    public record ProductRequest(
            @NotBlank @Size(max = 150) String name,
            @NotNull @Size(max = 5000) String description,
            @NotNull UUID categoryId,

            @NotNull @Size(max = ProductDraft.MAX_OPTION_GROUPS)
            List<@NotNull @Valid OptionGroupRequest> optionGroups,

            @NotEmpty @Size(max = ProductDraft.MAX_VARIANTS) List<@NotNull @Valid VariantRequest> variants,
            @Valid SaleRequest sale,
            @Min(1) @Max(ProductDraft.MAX_WEIGHT_GRAMS) Integer weightGrams,
            LocalDate preorderShipsOn,
            @Size(max = ProductDraft.MAX_SPECS) List<@NotNull @Valid SpecRequest> specs,
            @Valid SizeChartRequest sizeChart) {
        public ProductDraft toDraft() {
            return new ProductDraft(
                    name,
                    description,
                    categoryId,
                    optionGroups.stream()
                            .map(group -> new OptionGroup(group.name(), group.values()))
                            .toList(),
                    variants.stream()
                            .map(variant -> new VariantDraft(
                                    variant.sku(), variant.price(), variant.salePrice(), variant.optionValues()))
                            .toList(),
                    sale == null ? null : new Sale(sale.startsAt(), sale.endsAt(), sale.quantity(), sale.perCustomer()),
                    weightGrams,
                    preorderShipsOn,
                    specs == null
                            ? null
                            : specs.stream()
                                    .map(spec -> new Spec(spec.name(), spec.value()))
                                    .toList(),
                    sizeChart == null
                            ? null
                            : new SizeChart(
                                    sizeChart.measures(),
                                    sizeChart.rows().stream()
                                            .map(row -> new SizeChart.Row(row.size(), row.values()))
                                            .toList()));
        }
    }

    /**
     * When the sale prices of the variants count. Null, like all sale prices, when there is no sale. Both limits are
     * optional.
     */
    public record SaleRequest(
            @NotNull Instant startsAt,
            @NotNull Instant endsAt,
            @Min(1) @Max(1_000_000) Integer quantity,
            @Min(1) @Max(99) Integer perCustomer) {}

    public record OptionGroupRequest(
            @NotBlank @Size(max = 50) String name,

            @NotEmpty @Size(max = ProductDraft.MAX_VALUES_PER_GROUP)
            List<@NotBlank @Size(max = 50) String> values) {}

    /** {@code optionValues}: one value per option group in the same order; empty without option groups. */
    public record VariantRequest(
            @NotBlank @Size(max = 64) String sku,

            @NotNull @DecimalMin("0.01") @Digits(integer = 9, fraction = 2)
            BigDecimal price,

            @DecimalMin("0.01") @Digits(integer = 9, fraction = 2)
            BigDecimal salePrice,

            @NotNull List<@NotBlank String> optionValues) {}

    public record VariantNameResponse(UUID variantId, UUID productId, String productName, String optionLabel) {}
}
