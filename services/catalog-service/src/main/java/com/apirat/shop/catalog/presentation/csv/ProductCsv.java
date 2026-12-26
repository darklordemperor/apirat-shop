package com.apirat.shop.catalog.presentation.csv;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import com.apirat.shop.catalog.domain.model.Category;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.ProductVariant;
import com.apirat.shop.catalog.presentation.SellerCatalogController.OptionGroupRequest;
import com.apirat.shop.catalog.presentation.SellerCatalogController.ProductRequest;
import com.apirat.shop.catalog.presentation.SellerCatalogController.SaleRequest;
import com.apirat.shop.catalog.presentation.SellerCatalogController.VariantRequest;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Products as a table with one row per variant. The rows of a product repeat what they have in common; what counts is the
 * first of them.
 */
final class ProductCsv {

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int MAX_ROWS = 5000;

    private static final String ID = "product_id";
    private static final String NAME = "name";
    private static final String DESCRIPTION = "description";
    private static final String CATEGORY = "category";
    private static final String SKU = "sku";
    private static final String PRICE = "price";
    private static final String SALE_PRICE = "sale_price";
    private static final String SALE_STARTS = "sale_starts";
    private static final String SALE_ENDS = "sale_ends";
    private static final String SALE_QUANTITY = "sale_quantity";
    private static final String SALE_PER_CUSTOMER = "sale_per_customer";
    private static final String OPENING_STOCK = "opening_stock";
    private static final String WEIGHT = "weight_grams";
    private static final String PREORDER = "preorder_ships_on";
    private static final String CATEGORY_SEPARATOR = " > ";
    private static final int OPTIONS = 3;
    private static final int MAX_OPENING_STOCK = 1_000_000;

    private static final List<String> COLUMNS = List.of(
            ID,
            NAME,
            DESCRIPTION,
            CATEGORY,
            optionName(1),
            optionValue(1),
            optionName(2),
            optionValue(2),
            optionName(3),
            optionValue(3),
            SKU,
            PRICE,
            SALE_PRICE,
            SALE_STARTS,
            SALE_ENDS,
            OPENING_STOCK,
            WEIGHT,
            SALE_QUANTITY,
            SALE_PER_CUSTOMER,
            PREORDER);
    private static final List<String> REQUIRED_COLUMNS = List.of(NAME, DESCRIPTION, CATEGORY, SKU, PRICE);

    /** Times in the file are those on the clock of the seller. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");
    /** What Excel makes of a time when it saves the file. */
    private static final DateTimeFormatter EXCEL_TIME = DateTimeFormatter.ofPattern("d/M/uuuu H:mm[:ss]");

    private static final DateTimeFormatter EXCEL_DAY = DateTimeFormatter.ofPattern("d/M/uuuu");

    private ProductCsv() {}

    /** The rows of one product. */
    record Group(int line, String name, List<Map<String, String>> rows) {}

    /** {@code openingStock} is by SKU. */
    record Parsed(UUID id, ProductRequest product, Map<String, Integer> openingStock) {}

    static String format(Collection<Product> products, Function<UUID, String> categoryName) {
        StringBuilder csv = new StringBuilder(CsvText.BYTE_ORDER_MARK).append(CsvText.format(COLUMNS));
        for (Product product : products) {
            for (ProductVariant variant : product.variants()) {
                csv.append(CsvText.format(toRow(product, variant, categoryName.apply(product.categoryId()))));
            }
        }
        return csv.toString();
    }

    private static List<String> toRow(Product product, ProductVariant variant, String category) {
        List<String> row =
                new ArrayList<>(List.of(product.id().toString(), product.name(), product.description(), category));
        for (int i = 0; i < OPTIONS; i++) {
            boolean used = i < product.optionGroups().size();
            row.add(used ? product.optionGroups().get(i).name() : "");
            row.add(used ? variant.optionValues().get(i) : "");
        }
        boolean onSale = product.sale() != null && variant.salePrice() != null;
        row.addAll(List.of(
                variant.sku(),
                variant.price().toPlainString(),
                onSale ? variant.salePrice().toPlainString() : "",
                onSale ? time(product.sale().startsAt()) : "",
                onSale ? time(product.sale().endsAt()) : "",
                "",
                String.valueOf(product.weightGrams()),
                onSale && product.sale().quantity() != null
                        ? product.sale().quantity().toString()
                        : "",
                onSale && product.sale().perCustomer() != null
                        ? product.sale().perCustomer().toString()
                        : "",
                product.preorderShipsOn() == null
                        ? ""
                        : product.preorderShipsOn().toString()));
        return row;
    }

    /** Rows with the same id belong together, and those without an id when they have the same name. */
    static List<Group> read(byte[] content) {
        List<CsvText.Row> rows = CsvText.parse(CsvText.decode(content));
        if (rows.size() < 2) {
            throw new InvalidProductException("csv-empty", "The file has no products");
        }
        if (rows.size() > MAX_ROWS + 1) {
            throw new InvalidProductException("csv-too-large", "The file has more than %d rows".formatted(MAX_ROWS));
        }
        List<String> header = rows.getFirst().values().stream()
                .map(name -> name.strip().toLowerCase(Locale.ROOT))
                .toList();
        if (!header.containsAll(REQUIRED_COLUMNS)) {
            throw new InvalidProductException("csv-columns", "Required columns: " + REQUIRED_COLUMNS);
        }
        Map<String, Group> groups = new LinkedHashMap<>();
        for (CsvText.Row row : rows.subList(1, rows.size())) {
            Map<String, String> values = new HashMap<>();
            for (int i = 0; i < Math.min(header.size(), row.values().size()); i++) {
                values.put(header.get(i), row.values().get(i).strip());
            }
            String id = get(values, ID);
            String name = get(values, NAME);
            groups.computeIfAbsent(
                            id.isEmpty() ? "name:" + name : "id:" + id,
                            key -> new Group(row.line(), name, new ArrayList<>()))
                    .rows()
                    .add(values);
        }
        return List.copyOf(groups.values());
    }

    /** Unlike its name, no other category has the path of one below another. */
    static String categoryPath(Category category, Category parent) {
        return parent == null ? category.name() : parent.name() + CATEGORY_SEPARATOR + category.name();
    }

    /** By path, and by name when that says which one is meant. All in lower case. */
    static Map<String, UUID> categoriesByText(List<Category> categories) {
        Map<UUID, Category> byId = categories.stream().collect(Collectors.toMap(Category::id, category -> category));
        Map<String, UUID> found = new HashMap<>();
        for (Category category : categories) {
            found.putIfAbsent(
                    categoryPath(category, byId.get(category.parentId())).toLowerCase(Locale.ROOT), category.id());
        }
        categories.stream()
                .filter(category -> category.parentId() != null)
                .collect(Collectors.groupingBy(category -> category.name().toLowerCase(Locale.ROOT)))
                .forEach((name, same) -> {
                    if (same.size() == 1) {
                        found.putIfAbsent(name, same.getFirst().id());
                    }
                });
        return found;
    }

    /** {@code categories} is by what the file can say. */
    static Parsed parse(Group group, Map<String, UUID> categories) {
        Map<String, String> first = group.rows().getFirst();
        List<Integer> options = IntStream.rangeClosed(1, OPTIONS)
                .filter(option -> !get(first, optionName(option)).isEmpty())
                .boxed()
                .toList();
        List<OptionGroupRequest> optionGroups = options.stream()
                .map(option -> new OptionGroupRequest(
                        get(first, optionName(option)),
                        group.rows().stream()
                                .map(row -> get(row, optionValue(option)))
                                .distinct()
                                .toList()))
                .toList();
        List<VariantRequest> variants = group.rows().stream()
                .map(row -> new VariantRequest(
                        get(row, SKU),
                        price(row, PRICE),
                        price(row, SALE_PRICE),
                        options.stream()
                                .map(option -> get(row, optionValue(option)))
                                .toList()))
                .toList();
        String category = get(first, CATEGORY).toLowerCase(Locale.ROOT);
        if (!categories.containsKey(category)) {
            throw new InvalidProductException("csv-category-unknown", "There is no category " + category);
        }
        return new Parsed(
                id(get(first, ID)),
                new ProductRequest(
                        get(first, NAME),
                        get(first, DESCRIPTION),
                        categories.get(category),
                        optionGroups,
                        variants,
                        sale(group.rows()),
                        weight(first),
                        preorder(first),
                        // Sellers write them on the page of the product, like its pictures
                        null,
                        null),
                group.rows().stream()
                        .filter(row -> !get(row, OPENING_STOCK).isEmpty())
                        .collect(Collectors.toMap(row -> get(row, SKU), ProductCsv::openingStock, (a, b) -> a)));
    }

    /** One period for the whole product: that of the first row with a sale price. */
    private static SaleRequest sale(List<Map<String, String>> rows) {
        return rows.stream()
                .filter(row -> !get(row, SALE_PRICE).isEmpty())
                .findFirst()
                .map(row -> new SaleRequest(
                        instant(get(row, SALE_STARTS)),
                        instant(get(row, SALE_ENDS)),
                        units(row, SALE_QUANTITY),
                        units(row, SALE_PER_CUSTOMER)))
                .orElse(null);
    }

    private static UUID id(String text) {
        try {
            return text.isEmpty() ? null : UUID.fromString(text);
        } catch (IllegalArgumentException ex) {
            throw new InvalidProductException("csv-id-invalid", "Not a product id: " + text);
        }
    }

    /** Excel may write 1,250.00. */
    private static BigDecimal price(Map<String, String> row, String column) {
        String text = get(row, column).replace(",", "");
        try {
            return text.isEmpty() ? null : new BigDecimal(text);
        } catch (NumberFormatException ex) {
            throw new InvalidProductException("price-invalid", "Not a price: " + text);
        }
    }

    private static int openingStock(Map<String, String> row) {
        try {
            int units = Integer.parseInt(get(row, OPENING_STOCK).replace(",", ""));
            if (units >= 0 && units <= MAX_OPENING_STOCK) {
                return units;
            }
        } catch (NumberFormatException ex) {
            // Same answer as for a number out of range
        }
        throw new InvalidProductException("csv-stock-invalid", "Not a number of units: " + get(row, OPENING_STOCK));
    }

    /** Null when the file does not say; then it stays as it is. */
    private static Integer weight(Map<String, String> row) {
        String text = get(row, WEIGHT).replace(",", "");
        try {
            return text.isEmpty() ? null : Integer.valueOf(text);
        } catch (NumberFormatException ex) {
            throw new InvalidProductException("csv-weight-invalid", "Not a weight in grams: " + text);
        }
    }

    /** Null when it is no pre-order. */
    private static LocalDate preorder(Map<String, String> row) {
        String text = get(row, PREORDER);
        try {
            return text.isEmpty()
                    ? null
                    : text.contains("/") ? LocalDate.parse(text, EXCEL_DAY) : LocalDate.parse(text);
        } catch (DateTimeException ex) {
            throw new InvalidProductException("preorder-date-invalid", "Not a day: " + text);
        }
    }

    /** Null for no limit. */
    private static Integer units(Map<String, String> row, String column) {
        String text = get(row, column).replace(",", "");
        try {
            return text.isEmpty() ? null : Integer.valueOf(text);
        } catch (NumberFormatException ex) {
            throw new InvalidProductException("csv-sale-limit-invalid", "Not a number of units: " + text);
        }
    }

    private static Instant instant(String text) {
        try {
            LocalDateTime time = text.contains("/")
                    ? LocalDateTime.parse(text, EXCEL_TIME)
                    : LocalDateTime.parse(text.replace(' ', 'T'));
            return time.atZone(ZONE).toInstant();
        } catch (DateTimeException ex) {
            throw new InvalidProductException("csv-time-invalid", "Not a time: " + text);
        }
    }

    private static String time(Instant moment) {
        return LocalDateTime.ofInstant(moment, ZONE).toString().replace('T', ' ');
    }

    private static String get(Map<String, String> row, String column) {
        return row.getOrDefault(column, "");
    }

    private static String optionName(int number) {
        return "option" + number + "_name";
    }

    private static String optionValue(int number) {
        return "option" + number + "_value";
    }
}
