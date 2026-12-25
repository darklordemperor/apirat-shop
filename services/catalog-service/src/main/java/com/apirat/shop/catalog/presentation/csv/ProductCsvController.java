package com.apirat.shop.catalog.presentation.csv;

import com.apirat.shop.catalog.application.port.CategoryRepository;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase.Outcome;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.Category;
import com.apirat.shop.catalog.presentation.SellerCatalogController.ProductRequest;
import com.apirat.shop.catalog.presentation.csv.ProductCsv.Group;
import com.apirat.shop.catalog.presentation.csv.ProductCsv.Parsed;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** All products of a shop as one file, to edit in a spreadsheet and send back. */
@RestController
@RequestMapping("/api/v1/seller/products/csv")
@PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
public class ProductCsvController {

    private static final String TEXT_CSV = "text/csv";

    private final ManageSellerCatalogUseCase sellerCatalog;
    private final CategoryRepository categories;
    private final Validator validator;

    public ProductCsvController(
            ManageSellerCatalogUseCase sellerCatalog, CategoryRepository categories, Validator validator) {
        this.sellerCatalog = sellerCatalog;
        this.categories = categories;
        this.validator = validator;
    }

    @GetMapping(produces = TEXT_CSV + ";charset=UTF-8")
    public ResponseEntity<String> export(@AuthenticationPrincipal Jwt jwt) {
        Map<UUID, Category> known =
                categories.findAll().stream().collect(Collectors.toMap(Category::id, category -> category));
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("products.csv")
                                .build()
                                .toString())
                .body(ProductCsv.format(sellerCatalog.listAllProducts(jwt.getSubject()), id -> {
                    Category category = known.get(id);
                    return ProductCsv.categoryPath(category, known.get(category.parentId()));
                }));
    }

    /**
     * Every product is saved on its own: those with a mistake are reported, the others are saved. The body is the file
     * itself, of which one byte more than allowed is read at most.
     */
    @PostMapping(consumes = TEXT_CSV)
    public ImportResponse importProducts(@AuthenticationPrincipal Jwt jwt, InputStream body) throws IOException {
        byte[] content = body.readNBytes(ProductCsv.MAX_BYTES + 1);
        if (content.length > ProductCsv.MAX_BYTES) {
            throw new InvalidProductException("csv-too-large", "The file is larger than 2 MB");
        }
        // Without a shop there is no point in reporting every row
        sellerCatalog.getShop(jwt.getSubject());
        Map<String, UUID> categoryIds = ProductCsv.categoriesByText(categories.findAll());
        Map<Outcome, Integer> saved = new EnumMap<>(Outcome.class);
        List<ImportError> errors = new ArrayList<>();
        for (Group group : ProductCsv.read(content)) {
            try {
                Parsed parsed = ProductCsv.parse(group, categoryIds);
                Optional<String> invalid = firstInvalidField(parsed.product());
                if (invalid.isPresent()) {
                    errors.add(new ImportError(group.line(), group.name(), "field-invalid", invalid.get()));
                    continue;
                }
                saved.merge(
                        sellerCatalog.importProduct(
                                jwt.getSubject(), parsed.id(), parsed.product().toDraft(), parsed.openingStock()),
                        1,
                        Integer::sum);
            } catch (InvalidProductException ex) {
                errors.add(new ImportError(group.line(), group.name(), ex.code(), null));
            } catch (BusinessConflictException ex) {
                errors.add(new ImportError(group.line(), group.name(), ex.code(), null));
            } catch (ResourceNotFoundException ex) {
                errors.add(new ImportError(group.line(), group.name(), "csv-id-invalid", null));
            }
        }
        return new ImportResponse(
                saved.getOrDefault(Outcome.CREATED, 0),
                saved.getOrDefault(Outcome.UPDATED, 0),
                saved.getOrDefault(Outcome.UNCHANGED, 0),
                errors);
    }

    private Optional<String> firstInvalidField(ProductRequest product) {
        return validator.validate(product).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .sorted()
                .findFirst();
    }

    /** {@code code} is one of those in problem.ts; {@code field} says which value is meant by {@code field-invalid}. */
    public record ImportError(int line, String product, String code, String field) {}

    public record ImportResponse(int created, int updated, int unchanged, List<ImportError> errors) {}
}
