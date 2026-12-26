package com.apirat.shop.catalog.infrastructure.persistence;

import static com.apirat.shop.catalog.infrastructure.persistence.SalePriceSql.CURRENT_PRICE;
import static com.apirat.shop.catalog.infrastructure.persistence.SalePriceSql.SALE_RUNS;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ProductVideoUseCase;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.model.OptionGroup;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.ProductVariant;
import com.apirat.shop.catalog.domain.model.Sale;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcProductRepository implements ProductRepository {

    private static final String SELECT_PRODUCT = """
            SELECT id, shop_id, category_id, slug, name, description, image_url, blocked, hidden, draft, publish_at,
                   version,
                   sale_starts_at, sale_ends_at, sale_quantity, sale_per_customer, sale_claimed, weight_grams, preorder_ships_on,
                   specs, size_chart, created_at, updated_at
            FROM products
            WHERE deleted_at IS NULL AND
            """;

    private final JdbcClient jdbcClient;
    private final ProductFactsJson factsJson;

    public JdbcProductRepository(JdbcClient jdbcClient, ProductFactsJson factsJson) {
        this.jdbcClient = jdbcClient;
        this.factsJson = factsJson;
    }

    @Override
    public Optional<Product> findById(UUID id) {
        return jdbcClient
                .sql(SELECT_PRODUCT + " id = :id")
                .param("id", id)
                .query(ProductRow::from)
                .optional()
                .map(this::loadAggregate);
    }

    @Override
    public Optional<Product> findBySlug(String slug) {
        return jdbcClient
                .sql(SELECT_PRODUCT + " slug = :slug")
                .param("slug", slug)
                .query(ProductRow::from)
                .optional()
                .map(this::loadAggregate);
    }

    @Override
    public List<Product> findByShop(UUID shopId) {
        return jdbcClient
                .sql(SELECT_PRODUCT + " shop_id = :shopId ORDER BY created_at DESC, id")
                .param("shopId", shopId)
                .query(ProductRow::from)
                .list()
                .stream()
                .map(this::loadAggregate)
                .toList();
    }

    @Override
    public Optional<UUID> findIdBySku(UUID shopId, String sku) {
        return jdbcClient
                .sql("SELECT product_id FROM product_variants WHERE shop_id = :shopId AND sku = :sku AND active")
                .param("shopId", shopId)
                .param("sku", sku)
                .query(UUID.class)
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(Product product) {
        jdbcClient
                .sql("""
                        INSERT INTO products
                            (id, shop_id, category_id, slug, name, description, hidden, draft, min_price, sale_starts_at,
                             sale_ends_at, sale_quantity, sale_per_customer, sale_running, weight_grams, preorder_ships_on, specs,
                             size_chart, version, created_at, updated_at)
                        VALUES
                            (:id, :shopId, :categoryId, :slug, :name, :description, :draft, :draft, :minPrice, :saleStartsAt,
                             :saleEndsAt, :saleQuantity, :salePerCustomer, :saleRunning, :weightGrams,
                             CAST(:preorderShipsOn AS DATE), CAST(:specs AS JSONB), CAST(:sizeChart AS JSONB),
                             :version, :createdAt, :updatedAt)
                        """)
                .param("id", product.id())
                .param("shopId", product.shopId())
                .param("categoryId", product.categoryId())
                .param("slug", product.slug())
                .param("name", product.name())
                .param("description", product.description())
                .param("draft", product.draft())
                .params(priceParams(product))
                .param("weightGrams", product.weightGrams())
                .param("preorderShipsOn", product.preorderShipsOn())
                .param("specs", factsJson.write(product.specs()))
                .param("sizeChart", factsJson.write(product.sizeChart()))
                .param("version", product.version())
                .param("createdAt", JdbcTimestamps.toUtc(product.createdAt()))
                .param("updatedAt", JdbcTimestamps.toUtc(product.updatedAt()))
                .update();
        insertOptionGroups(product);
        saveVariants(product);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean update(Product revised) {
        int updated = jdbcClient
                .sql("""
                        UPDATE products
                           SET category_id = :categoryId, name = :name, description = :description,
                               min_price = :minPrice, sale_starts_at = :saleStartsAt, sale_ends_at = :saleEndsAt,
                               sale_quantity = :saleQuantity, sale_per_customer = :salePerCustomer,
                               -- Orders may have come in since the product was read
                               sale_claimed = CASE WHEN sale_starts_at = :saleStartsAt THEN sale_claimed ELSE 0 END,
                               sale_claim_revision =
                                   CASE WHEN sale_starts_at = :saleStartsAt THEN sale_claim_revision ELSE 0 END,
                               sale_running = :saleRunning, weight_grams = :weightGrams,
                               preorder_ships_on = CAST(:preorderShipsOn AS DATE), specs = CAST(:specs AS JSONB),
                               size_chart = CAST(:sizeChart AS JSONB), version = :version, updated_at = :updatedAt
                         WHERE id = :id AND version = :version - 1 AND deleted_at IS NULL
                        """)
                .param("categoryId", revised.categoryId())
                .param("name", revised.name())
                .param("description", revised.description())
                .params(priceParams(revised))
                .param("weightGrams", revised.weightGrams())
                .param("preorderShipsOn", revised.preorderShipsOn())
                .param("specs", factsJson.write(revised.specs()))
                .param("sizeChart", factsJson.write(revised.sizeChart()))
                .param("version", revised.version())
                .param("updatedAt", JdbcTimestamps.toUtc(revised.updatedAt()))
                .param("id", revised.id())
                .update();
        if (updated == 0) {
            return false;
        }

        jdbcClient
                .sql("DELETE FROM product_option_groups WHERE product_id = :id")
                .param("id", revised.id())
                .update();
        insertOptionGroups(revised);
        jdbcClient
                .sql("""
                        DELETE FROM product_option_pictures
                        WHERE product_id = :id AND option_value <> ALL (CAST(:values AS TEXT[]))
                        """)
                .param("id", revised.id())
                .param("values", revised.picturedValues().toArray(String[]::new))
                .update();
        // Retire all first, then re-activate the kept ones: this lets two variants swap SKUs without
        // tripping the partial unique indexes halfway through
        jdbcClient
                .sql("UPDATE product_variants SET active = FALSE WHERE product_id = :id AND active")
                .param("id", revised.id())
                .update();
        saveVariants(revised);
        return true;
    }

    @Override
    public boolean setBlocked(UUID id, boolean blocked, Instant updatedAt) {
        return jdbcClient
                        .sql("""
                        UPDATE products
                           SET blocked = :blocked, updated_at = :updatedAt
                         WHERE id = :id AND deleted_at IS NULL
                        """)
                        .param("blocked", blocked)
                        .param("updatedAt", JdbcTimestamps.toUtc(updatedAt))
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public void hide(UUID id, Instant publishAt, Instant now) {
        // Does not change the version: an open product form stays valid
        jdbcClient
                .sql("""
                        UPDATE products
                           SET hidden = TRUE, publish_at = :publishAt, updated_at = :now
                         WHERE id = :id AND deleted_at IS NULL
                        """)
                .param(
                        "publishAt",
                        publishAt == null ? null : JdbcTimestamps.toUtc(publishAt),
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .update();
    }

    @Override
    public boolean publish(UUID id, Instant now) {
        return publishWhere("id = :id", Map.of("id", id), now).stream().anyMatch(Published::wasDraft);
    }

    @Override
    public List<Published> publishDue(Instant now) {
        return publishWhere("publish_at <= :now", Map.of(), now);
    }

    /** A draft is new on the day it comes on sale, not when somebody started to write it. */
    private List<Published> publishWhere(String condition, Map<String, ?> params, Instant now) {
        return jdbcClient
                .sql("""
                        UPDATE products
                           SET hidden = FALSE, draft = FALSE, publish_at = NULL, updated_at = :now,
                               created_at = CASE WHEN draft THEN :now ELSE created_at END
                         WHERE hidden AND deleted_at IS NULL AND
                        """ + condition + " RETURNING id AS product_id, old.draft AS was_draft")
                .params(params)
                .param("now", JdbcTimestamps.toUtc(now))
                .query(Published.class)
                .list();
    }

    @Override
    public List<PriceChange> applyStartedAndEndedSales() {
        return jdbcClient
                .sql("""
                        UPDATE products p
                           SET sale_running = NOT p.sale_running,
                               min_price = (SELECT min(
                        """ + CURRENT_PRICE + """
                               ) FROM product_variants v WHERE v.product_id = p.id AND v.active)
                         WHERE p.sale_ends_at IS NOT NULL AND p.deleted_at IS NULL
                           AND p.sale_running <>
                        """ + SALE_RUNS + """

                        RETURNING p.id AS product_id, new.min_price < old.min_price AS cheaper
                        """)
                .query(PriceChange.class)
                .list();
    }

    @Override
    public void saveSaleClaims(UUID id, Instant saleStartsAt, int claimed, long revision) {
        jdbcClient
                .sql("""
                        UPDATE products SET sale_claimed = :claimed, sale_claim_revision = :revision
                         WHERE id = :id AND sale_starts_at = :saleStartsAt AND sale_claim_revision < :revision
                        """)
                .param("claimed", claimed)
                .param("revision", revision)
                .param("saleStartsAt", JdbcTimestamps.toUtc(saleStartsAt))
                .param("id", id)
                .update();
    }

    @Override
    public boolean setInStock(UUID id, boolean inStock, List<UUID> availableVariants, Instant changedAt) {
        return jdbcClient
                .sql("""
                        WITH changed AS (
                            UPDATE products SET in_stock = :inStock, stock_changed_at = :changedAt
                             WHERE id = :id AND (stock_changed_at IS NULL OR stock_changed_at < :changedAt)
                            RETURNING id, new.in_stock AND NOT old.in_stock AS back
                        ), variants AS (
                            UPDATE product_variants v
                               SET in_stock = :inStock
                                   AND (NOT :variantsKnown OR v.id = ANY (CAST(:available AS UUID[])))
                              FROM changed WHERE v.product_id = changed.id
                        )
                        SELECT back FROM changed
                        """)
                .param("inStock", inStock)
                .param("variantsKnown", availableVariants != null)
                .param(
                        "available",
                        availableVariants == null
                                ? new String[0]
                                : availableVariants.stream().map(UUID::toString).toArray(String[]::new))
                .param("changedAt", JdbcTimestamps.toUtc(changedAt))
                .param("id", id)
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }

    @Override
    public boolean softDelete(UUID id, Instant deletedAt) {
        // One statement: hiding the product and freeing its SKUs for reuse happen together
        return jdbcClient
                        .sql("""
                        WITH deleted AS (
                            UPDATE products
                               SET deleted_at = :deletedAt, updated_at = :deletedAt
                             WHERE id = :id AND deleted_at IS NULL
                            RETURNING id
                        ), retired AS (
                            UPDATE product_variants v SET active = FALSE
                              FROM deleted d
                             WHERE v.product_id = d.id AND v.active
                        )
                        SELECT count(*) FROM deleted
                        """)
                        .param("deletedAt", JdbcTimestamps.toUtc(deletedAt))
                        .param("id", id)
                        .query(Long.class)
                        .single()
                == 1;
    }

    private static Map<String, Object> priceParams(Product product) {
        Map<String, Object> params = new HashMap<>();
        Sale sale = product.sale();
        params.put("minPrice", product.lowestPriceAt(product.updatedAt()));
        params.put("saleStartsAt", sale == null ? null : JdbcTimestamps.toUtc(sale.startsAt()));
        params.put("saleEndsAt", sale == null ? null : JdbcTimestamps.toUtc(sale.endsAt()));
        params.put("saleQuantity", sale == null ? null : sale.quantity());
        params.put("salePerCustomer", sale == null ? null : sale.perCustomer());
        params.put("saleRunning", product.onSaleAt(product.updatedAt()));
        return params;
    }

    private void insertOptionGroups(Product product) {
        for (int position = 0; position < product.optionGroups().size(); position++) {
            OptionGroup group = product.optionGroups().get(position);
            UUID groupId = UUID.randomUUID();
            jdbcClient
                    .sql("""
                            INSERT INTO product_option_groups (id, product_id, name, position)
                            VALUES (:id, :productId, :name, :position)
                            """)
                    .param("id", groupId)
                    .param("productId", product.id())
                    .param("name", group.name())
                    .param("position", position)
                    .update();
            jdbcClient
                    .sql("""
                            INSERT INTO product_option_values (id, group_id, value, position)
                            SELECT gen_random_uuid(), :groupId, item.value, item.ordinality - 1
                            FROM unnest(CAST(:values AS TEXT[])) WITH ORDINALITY AS item(value, ordinality)
                            """)
                    .param("groupId", groupId)
                    .param("values", group.values().toArray(String[]::new))
                    .update();
        }
    }

    private void saveVariants(Product product) {
        try {
            for (int position = 0; position < product.variants().size(); position++) {
                ProductVariant variant = product.variants().get(position);
                jdbcClient
                        .sql("""
                                INSERT INTO product_variants
                                    (id, product_id, shop_id, sku, price, sale_price, option_values, position, active,
                                     created_at)
                                VALUES
                                    (:id, :productId, :shopId, :sku, :price, :salePrice, CAST(:optionValues AS TEXT[]),
                                     :position, TRUE, :createdAt)
                                ON CONFLICT (id) DO UPDATE
                                    SET sku = EXCLUDED.sku, price = EXCLUDED.price, sale_price = EXCLUDED.sale_price,
                                        position = EXCLUDED.position, active = TRUE
                                """)
                        .param("id", variant.id())
                        .param("productId", product.id())
                        .param("shopId", product.shopId())
                        .param("sku", variant.sku())
                        .param("price", variant.price())
                        .param("salePrice", variant.salePrice(), Types.NUMERIC)
                        .param("optionValues", variant.optionValues().toArray(String[]::new))
                        .param("position", position)
                        .param("createdAt", JdbcTimestamps.toUtc(product.updatedAt()))
                        .update();
            }
        } catch (DuplicateKeyException ex) {
            // Option combinations are already unique in ProductDraft, so only the shop-wide SKU can collide
            throw new BusinessConflictException("sku-taken", "A SKU is already used by another product in your shop");
        }
    }

    private Product loadAggregate(ProductRow row) {
        List<OptionGroup> groups = jdbcClient
                .sql("""
                        SELECT g.name, array_agg(v.value ORDER BY v.position) AS option_values
                        FROM product_option_groups g
                        JOIN product_option_values v ON v.group_id = g.id
                        WHERE g.product_id = :productId
                        GROUP BY g.id, g.name, g.position
                        ORDER BY g.position
                        """)
                .param("productId", row.id())
                .query((rs, rowNum) -> new OptionGroup(rs.getString("name"), textArray(rs, "option_values")))
                .list();
        List<ProductVariant> variants = jdbcClient
                .sql("""
                        SELECT id, sku, price, sale_price, option_values
                        FROM product_variants
                        WHERE product_id = :productId AND active
                        ORDER BY position
                        """)
                .param("productId", row.id())
                .query((rs, rowNum) -> new ProductVariant(
                        rs.getObject("id", UUID.class),
                        rs.getString("sku"),
                        rs.getBigDecimal("price"),
                        rs.getBigDecimal("sale_price"),
                        textArray(rs, "option_values")))
                .list();
        Map<String, String> optionImageUrls = jdbcClient
                .sql("""
                        SELECT option_value, image_url FROM product_option_pictures WHERE product_id = :productId
                        """)
                .param("productId", row.id())
                .query((rs, rowNum) -> Map.entry(rs.getString("option_value"), rs.getString("image_url")))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        List<String> moreImageUrls = jdbcClient
                .sql("""
                        SELECT id FROM product_pictures WHERE product_id = :productId AND in_gallery
                        ORDER BY created_at, id
                        """)
                .param("productId", row.id())
                .query((rs, rowNum) -> ManageSellerCatalogUseCase.PICTURE_PATH + rs.getString("id"))
                .list();
        String videoUrl = jdbcClient
                .sql("SELECT video_id FROM product_videos WHERE product_id = :productId")
                .param("productId", row.id())
                .query((rs, rowNum) -> ProductVideoUseCase.VIDEO_PATH + rs.getString("video_id"))
                .optional()
                .orElse(null);
        return new Product(
                row.id(),
                row.shopId(),
                row.categoryId(),
                row.slug(),
                row.name(),
                row.description(),
                row.imageUrl(),
                optionImageUrls,
                moreImageUrls,
                videoUrl,
                row.blocked(),
                row.hidden(),
                row.draft(),
                row.publishAt(),
                row.version(),
                row.sale(),
                row.weightGrams(),
                row.preorderShipsOn(),
                factsJson.readSpecs(row.specs()),
                factsJson.readSizeChart(row.sizeChart()),
                groups,
                variants,
                row.createdAt(),
                row.updatedAt());
    }

    private static List<String> textArray(ResultSet rs, String column) throws SQLException {
        return List.of((String[]) rs.getArray(column).getArray());
    }

    private record ProductRow(
            UUID id,
            UUID shopId,
            UUID categoryId,
            String slug,
            String name,
            String description,
            String imageUrl,
            boolean blocked,
            boolean hidden,
            boolean draft,
            Instant publishAt,
            long version,
            Sale sale,
            int weightGrams,
            LocalDate preorderShipsOn,
            String specs,
            String sizeChart,
            Instant createdAt,
            Instant updatedAt) {
        static ProductRow from(ResultSet rs, int rowNum) throws SQLException {
            Sale sale = rs.getObject("sale_starts_at") == null
                    ? null
                    : new Sale(
                            JdbcTimestamps.instant(rs, "sale_starts_at"),
                            JdbcTimestamps.instant(rs, "sale_ends_at"),
                            rs.getObject("sale_quantity", Integer.class),
                            rs.getObject("sale_per_customer", Integer.class),
                            rs.getInt("sale_claimed"));
            return new ProductRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("shop_id", UUID.class),
                    rs.getObject("category_id", UUID.class),
                    rs.getString("slug"),
                    rs.getString("name"),
                    rs.getString("description"),
                    rs.getString("image_url"),
                    rs.getBoolean("blocked"),
                    rs.getBoolean("hidden"),
                    rs.getBoolean("draft"),
                    rs.getObject("publish_at") == null ? null : JdbcTimestamps.instant(rs, "publish_at"),
                    rs.getLong("version"),
                    sale,
                    rs.getInt("weight_grams"),
                    rs.getObject("preorder_ships_on", LocalDate.class),
                    rs.getString("specs"),
                    rs.getString("size_chart"),
                    JdbcTimestamps.instant(rs, "created_at"),
                    JdbcTimestamps.instant(rs, "updated_at"));
        }
    }
}
