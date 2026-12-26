package com.apirat.shop.catalog.infrastructure.persistence;

import static com.apirat.shop.catalog.infrastructure.persistence.SalePriceSql.CURRENT_PRICE;
import static com.apirat.shop.catalog.infrastructure.persistence.SalePriceSql.SALE_RUNS;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.OptionGroup;
import com.apirat.shop.catalog.domain.model.Preorder;
import com.apirat.shop.catalog.domain.model.Rating;
import com.apirat.shop.catalog.domain.model.Sale;
import com.apirat.shop.catalog.domain.model.SynonymGroup;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcProductSearch implements ProductSearch {

    /** More words than anybody types would only make the query large. */
    private static final int MAX_WORDS = 8;
    /** Shorter words look like far too many others. */
    private static final int SHORTEST_GUESS = 3;
    /** With synonyms, together with what was typed. */
    private static final int MAX_TEXTS = 6;

    private static final String VISIBLE = "NOT p.blocked AND NOT p.hidden AND NOT s.seller_blocked";

    /**
     * The average as if there were five more reviews with 3.5 stars, so that a single one does not decide. An index has
     * the same expression.
     */
    private static final String RATING_SCORE =
            "(CASE WHEN p.rating_count = 0 THEN 0 ELSE (p.rating_sum + 17.5) / (p.rating_count + 5) END)";

    /** Choices to offer, and from how many products at most. */
    private static final int MAX_OPTION_GROUPS = 4;

    private static final int MAX_OPTION_VALUES = 15;
    private static final int OPTIONS_FROM = 1_000;

    private static final int LARGE = 1_000;
    private static final int MAX_LARGE_TOTALS = 1_000;
    private static final Duration KEEP_LARGE_TOTALS = Duration.ofMinutes(1);

    private final JdbcClient jdbcClient;
    private final JdbcSynonymRepository synonyms;
    private final Clock clock;
    private final Map<Counted, Total> largeTotals = new ConcurrentHashMap<>();

    public JdbcProductSearch(JdbcClient jdbcClient, JdbcSynonymRepository synonyms, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.synonyms = synonyms;
        this.clock = clock;
    }

    @Override
    public Page search(Criteria criteria) {
        Page found = search(criteria, false);
        return found.totalItems() == 0
                        && criteria.publicOnly()
                        && !longWords(criteria.text()).isEmpty()
                ? search(criteria, true)
                : found;
    }

    @Override
    public List<ShopName> findShops(String text, int limit) {
        return jdbcClient
                .sql("""
                        SELECT id, name FROM shops WHERE name ILIKE :pattern AND NOT seller_blocked ORDER BY name LIMIT :limit
                        """)
                .param("pattern", contains(text.strip()))
                .param("limit", limit)
                .query(ShopName.class)
                .list();
    }

    @Override
    public List<OptionGroup> findOptions(Criteria criteria) {
        Map<String, Object> params = new HashMap<>();
        String filter = buildFilter(criteria.withoutOptions(), false, params);
        params.put("products", OPTIONS_FROM);
        params.put("groups", MAX_OPTION_GROUPS);
        params.put("values", MAX_OPTION_VALUES);
        // Shops write names in their own way, so "Size" and "size" are one group, called as most of them do. A comma
        // would become two choices on the way back, and a colon ends the name of the group
        return jdbcClient
                .sql("""
                        WITH found AS (
                            SELECT p.id
                        """ + filter + """
                             ORDER BY p.in_stock DESC, p.created_at DESC, p.id LIMIT :products
                        ), choices AS (
                            SELECT lower(g.name) AS name_key, lower(o.value) AS value_key,
                                   mode() WITHIN GROUP (ORDER BY g.name) AS name,
                                   mode() WITHIN GROUP (ORDER BY o.value) AS value,
                                   count(*) AS products, min(o.position) AS position
                            FROM found f
                            JOIN product_option_groups g ON g.product_id = f.id
                            JOIN product_option_values o ON o.group_id = g.id
                            WHERE g.name !~ '[:,]' AND o.value !~ ','
                            GROUP BY lower(g.name), lower(o.value)
                        ), common AS (
                            SELECT *, sum(products) OVER (PARTITION BY name_key) AS group_products,
                                   row_number() OVER (
                                       PARTITION BY name_key ORDER BY products DESC, position, value_key) AS place
                            FROM choices
                        )
                        SELECT (array_agg(name ORDER BY products DESC, name))[1] AS name,
                               array_agg(value ORDER BY position, products DESC, value_key) AS option_values
                        FROM common
                        WHERE place <= :values
                        GROUP BY name_key, group_products
                        ORDER BY group_products DESC, name_key
                        LIMIT :groups
                        """)
                .params(params)
                .query((rs, rowNum) -> new OptionGroup(rs.getString("name"), List.of((String[])
                        rs.getArray("option_values").getArray())))
                .list();
    }

    private Page search(Criteria criteria, boolean approximate) {
        Map<String, Object> params = new HashMap<>();
        String filter = buildFilter(criteria, approximate, params);
        String relevance = approximate ? similarity(criteria.text(), params) : relevance(criteria, params);

        long total = criteria.publicOnly()
                ? countPublic(new Counted(criteria.withoutPage(), approximate), filter, params)
                : count(filter, params);
        if (total == 0) {
            return Page.empty(criteria);
        }

        // Names of columns in the result, so that it fits the inner and the outer query
        String orderBy = (criteria.publicOnly() ? "in_stock DESC, " : "")
                + switch (criteria.sort()) {
                    case RELEVANCE -> "relevance DESC, listed_at DESC, id";
                    case NEWEST -> "listed_at DESC, id";
                    case PRICE_ASC -> "min_price ASC, id";
                    case PRICE_DESC -> "min_price DESC, id";
                    case BEST_SELLING -> "buyer_count DESC, id";
                    case TOP_RATED -> "rating_score DESC, id";
                    case SALE_ENDS -> "sale_ends_at, id";
                };
        params.put("limit", criteria.size());
        params.put("offset", (long) criteria.page() * criteria.size());
        String listedAt = criteria.wishedBy() == null ? "p.created_at" : "w.added_at";
        List<Summary> items = findSummaries(listedAt, relevance, filter, orderBy, params);
        return new Page(items, criteria.page(), criteria.size(), total, approximate);
    }

    /**
     * Counting is by far the most work of a search that finds a large part of all products, and nobody notices whether
     * thousands of them are a few more or less.
     */
    private long countPublic(Counted search, String filter, Map<String, Object> params) {
        Total kept = largeTotals.get(search);
        if (kept != null && kept.until().isAfter(clock.instant())) {
            return kept.items();
        }
        long upToLarge = jdbcClient
                .sql("SELECT count(*) FROM (SELECT 1 " + filter + " LIMIT " + (LARGE + 1) + ") found")
                .params(params)
                .query(Long.class)
                .single();
        if (upToLarge <= LARGE) {
            return upToLarge;
        }
        if (largeTotals.size() >= MAX_LARGE_TOTALS) {
            largeTotals.clear();
        }
        // Whoever asks for the same meanwhile waits for this answer
        return largeTotals
                .compute(
                        search,
                        (key, other) -> other != null && other.until().isAfter(clock.instant())
                                ? other
                                : new Total(
                                        count(filter, params), clock.instant().plus(KEEP_LARGE_TOTALS)))
                .items();
    }

    private long count(String filter, Map<String, Object> params) {
        return jdbcClient
                .sql("SELECT count(*) " + filter)
                .params(params)
                .query(Long.class)
                .single();
    }

    @Override
    public List<Summary> findOffered(List<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<String, Object> params = new HashMap<>(Map.of(
                "ids", ids.stream().map(UUID::toString).toArray(String[]::new), "limit", ids.size(), "offset", 0));
        return findSummaries(
                "p.created_at", "array_position(CAST(:ids AS UUID[]), p.id)", """
                 FROM products p JOIN shops s ON s.id = p.shop_id
                 WHERE p.id = ANY (CAST(:ids AS UUID[])) AND p.deleted_at IS NULL AND
                """ + VISIBLE, "relevance", params);
    }

    private List<Summary> findSummaries(
            String listedAt, String relevance, String filter, String orderBy, Map<String, Object> params) {
        // The page is cut first, so variants are read only for the products on it
        return jdbcClient
                .sql("""
                        SELECT p.*, variants.*
                        FROM (
                            SELECT p.id, p.slug, p.name, p.image_url, p.shop_id, s.name AS shop_name, s.is_mall,
                                   p.blocked, p.hidden, p.draft, p.publish_at, s.seller_blocked, p.created_at, p.min_price, p.in_stock,
                                   p.sale_starts_at, p.sale_ends_at, p.sale_quantity, p.sale_per_customer, p.sale_claimed,
                                   p.rating_count, p.rating_sum, p.preorder_ships_on, p.buyer_count,
                                   %s AS rating_score, %s AS listed_at, %s AS relevance
                        """.formatted(RATING_SCORE, listedAt, relevance) + filter + " ORDER BY " + orderBy + """
                             LIMIT :limit OFFSET :offset
                        ) p
                        CROSS JOIN LATERAL (
                            SELECT min(prices.current) AS lowest_price, max(prices.current) AS highest_price,
                                   min(prices.regular) AS regular_lowest_price,
                                   bool_or(prices.current < prices.regular) AS on_sale, count(*) AS variant_count
                            FROM (
                                SELECT v.price AS regular,
                        """
                        + CURRENT_PRICE + """
                                 AS current
                                FROM product_variants v
                                WHERE v.product_id = p.id AND v.active
                            ) prices
                        ) variants
                        ORDER BY\s"""
                        + orderBy)
                .params(params)
                .query((rs, rowNum) -> new Summary(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("image_url"),
                        rs.getObject("shop_id", UUID.class),
                        rs.getString("shop_name"),
                        rs.getBoolean("is_mall"),
                        rs.getBigDecimal("lowest_price"),
                        rs.getBigDecimal("highest_price"),
                        rs.getBigDecimal("regular_lowest_price"),
                        rs.getBoolean("on_sale"),
                        mapSale(rs),
                        rs.getInt("variant_count"),
                        rs.getBoolean("blocked"),
                        rs.getBoolean("hidden"),
                        rs.getBoolean("draft"),
                        rs.getObject("publish_at") == null ? null : JdbcTimestamps.instant(rs, "publish_at"),
                        rs.getBoolean("seller_blocked"),
                        new Rating(rs.getInt("rating_count"), rs.getInt("rating_sum")),
                        Preorder.ahead(rs.getObject("preorder_ships_on", LocalDate.class)),
                        JdbcTimestamps.instant(rs, "created_at")))
                .list();
    }

    private static Sale mapSale(ResultSet rs) throws SQLException {
        return !rs.getBoolean("on_sale")
                ? null
                : new Sale(
                        JdbcTimestamps.instant(rs, "sale_starts_at"),
                        JdbcTimestamps.instant(rs, "sale_ends_at"),
                        rs.getObject("sale_quantity", Integer.class),
                        rs.getObject("sale_per_customer", Integer.class),
                        rs.getInt("sale_claimed"));
    }

    /** Only fixed SQL fragments are concatenated; every user value is a bound parameter. */
    private String buildFilter(Criteria criteria, boolean approximate, Map<String, Object> params) {
        StringBuilder sql = new StringBuilder("""
                 FROM products p
                 JOIN shops s ON s.id = p.shop_id
                """);
        if (criteria.wishedBy() != null) {
            sql.append(" JOIN wishlist_items w ON w.product_id = p.id AND w.customer_keycloak_sub = :wishedBy");
            params.put("wishedBy", criteria.wishedBy());
        }
        sql.append(" WHERE p.deleted_at IS NULL");
        if (criteria.publicOnly()) {
            sql.append(" AND ").append(VISIBLE);
        }
        if (criteria.blocked() != null) {
            sql.append(" AND p.blocked = :blocked");
            params.put("blocked", criteria.blocked());
        }
        if (criteria.shopId() != null) {
            sql.append(" AND p.shop_id = :shopId");
            params.put("shopId", criteria.shopId());
        }
        if (criteria.followedBy() != null) {
            sql.append(
                    " AND p.shop_id IN (SELECT shop_id FROM shop_followers WHERE customer_keycloak_sub = :followedBy)");
            params.put("followedBy", criteria.followedBy());
        }
        if (criteria.categorySlug() != null) {
            sql.append(" AND p.category_id = ANY (CAST(:inCategories AS UUID[]))");
            params.put("inCategories", findCategories("slug = :wanted", criteria.categorySlug()));
        }
        addFilters(criteria.filters(), sql, params);
        if (approximate) {
            // One word that looks right is enough. How right is pg_trgm.word_similarity_threshold in application.yml;
            // unlike a comparison with word_similarity(), the operator finds the names with the index
            sql.append(" AND (:text <% p.name");
            for (int i = 0; i < longWords(criteria.text()).size(); i++) {
                sql.append(" OR :guess").append(i).append(" <% p.name");
            }
            sql.append(")");
        } else if (criteria.text() != null) {
            addTextFilter(criteria, sql, params);
        }
        return sql.toString();
    }

    private void addFilters(Filters filters, StringBuilder sql, Map<String, Object> params) {
        if (filters.mallOnly()) {
            sql.append(" AND s.is_mall");
        }
        if (filters.flashSale()) {
            sql.append(" AND p.sale_quantity IS NOT NULL AND ").append(SALE_RUNS);
        }
        if (filters.ready()) {
            sql.append("""
                     AND p.in_stock AND (p.preorder_ships_on IS NULL OR p.preorder_ships_on <= CAST(:today AS DATE))
                     AND (s.closed_from IS NULL OR s.closed_from > CAST(:today AS DATE)
                          OR s.opens_on <= CAST(:today AS DATE))
                    """);
            params.put("today", LocalDate.now(clock.withZone(Holiday.ZONE)));
        }
        if (filters.minStars() != null) {
            sql.append(" AND p.rating_count > 0 AND p.rating_sum >= :minStars * p.rating_count");
            params.put("minStars", filters.minStars());
        }
        if (filters.groupId() != null) {
            sql.append(" AND p.id IN (SELECT product_id FROM shop_group_products WHERE group_id = :groupId)");
            params.put("groupId", filters.groupId());
        }
        addPriceFilter(filters.price(), sql, params);
        addOptionFilter(filters.options(), filters.ready(), sql, params);
    }

    /** Any of the values of a group, but all groups on the same variant. */
    private static void addOptionFilter(
            List<OptionChoice> options, boolean inStock, StringBuilder sql, Map<String, Object> params) {
        if (options.isEmpty()) {
            return;
        }
        Map<String, List<String>> values = options.stream()
                .collect(Collectors.groupingBy(
                        option -> option.group().toLowerCase(Locale.ROOT),
                        Collectors.mapping(option -> option.value().toLowerCase(Locale.ROOT), Collectors.toList())));
        StringBuilder sameVariant = new StringBuilder(" AND EXISTS (SELECT 1 FROM product_variants v");
        int number = 0;
        for (Map.Entry<String, List<String>> group : values.entrySet()) {
            // Says the same as the check of the variants, but PostgreSQL can tell how many products it finds
            sql.append("""
                     AND p.id IN (
                         SELECT g.product_id
                         FROM product_option_groups g JOIN product_option_values o ON o.group_id = g.id
                         WHERE lower(g.name) = :group%1$d AND lower(o.value) = ANY (CAST(:values%1$d AS TEXT[])))
                    """.formatted(number));
            sameVariant.append("""
                     JOIN product_option_groups g%1$d ON g%1$d.product_id = v.product_id AND lower(g%1$d.name) = :group%1$d
                          AND lower(v.option_values[g%1$d.position + 1]) = ANY (CAST(:values%1$d AS TEXT[]))
                    """.formatted(number));
            params.put("group" + number, group.getKey());
            params.put("values" + number, group.getValue().toArray(String[]::new));
            number++;
        }
        // OFFSET 0 keeps it a check of each product, so that a page is found without looking at all of them
        sql.append(sameVariant)
                .append(" WHERE v.product_id = p.id AND v.active")
                .append(inStock ? " AND v.in_stock" : "")
                .append(" OFFSET 0)");
    }

    /** All words of the text, or of one that means the same. */
    private void addTextFilter(Criteria criteria, StringBuilder sql, Map<String, Object> params) {
        String text = criteria.text().toLowerCase(Locale.ROOT);
        List<String> texts =
                criteria.publicOnly() ? SynonymGroup.expand(text, synonyms.findIn(text), MAX_TEXTS) : List.of(text);
        sql.append(" AND (");
        int number = 0;
        for (String other : texts) {
            sql.append(number == 0 ? "(TRUE" : " OR (TRUE");
            List<String> words = words(other);
            addWordFilter(words, number, sql, params);
            sql.append(")");
            number += words.size();
        }
        sql.append(")");
    }

    private void addWordFilter(List<String> words, int from, StringBuilder sql, Map<String, Object> params) {
        for (int word = 0; word < words.size(); word++) {
            int i = from + word;
            sql.append("""
                     AND (p.name ILIKE :word%1$d OR p.shop_id = ANY (CAST(:shops%1$d AS UUID[]))
                          OR p.category_id = ANY (CAST(:categories%1$d AS UUID[])))
                    """.formatted(i));
            String pattern = contains(words.get(word));
            params.put("word" + i, pattern);
            params.put("shops" + i, findIds("SELECT id FROM shops WHERE name ILIKE :wanted", pattern));
            params.put("categories" + i, findCategories("name ILIKE :wanted", pattern));
        }
    }

    /**
     * An expression that is larger for products that fit better: the name starts with the text, contains it as a whole,
     * or only its words.
     */
    private static String relevance(Criteria criteria, Map<String, Object> params) {
        if (criteria.text() == null) {
            return "0";
        }
        params.put("startsWithText", escapeLike(criteria.text()) + "%");
        params.put("containsText", contains(criteria.text()));
        List<String> words = words(criteria.text());
        StringBuilder sql = new StringBuilder(
                "(CASE WHEN p.name ILIKE :startsWithText THEN 3 WHEN p.name ILIKE :containsText THEN 2");
        sql.append(" WHEN p.name ILIKE ALL (CAST(:allWords AS TEXT[])) THEN 1 ELSE 0 END)");
        params.put("allWords", words.stream().map(JdbcProductSearch::contains).toArray(String[]::new));
        return sql.toString();
    }

    /** How much a name looks like the text and each of its words, together. */
    private static String similarity(String text, Map<String, Object> params) {
        params.put("text", text);
        StringBuilder sql = new StringBuilder("word_similarity(:text, p.name)");
        List<String> guesses = longWords(text);
        for (int i = 0; i < guesses.size(); i++) {
            sql.append(" + word_similarity(:guess").append(i).append(", p.name)");
            params.put("guess" + i, guesses.get(i));
        }
        return sql.toString();
    }

    private static List<String> words(String text) {
        return Arrays.stream(text.split("\\s+")).distinct().limit(MAX_WORDS).toList();
    }

    private static List<String> longWords(String text) {
        return text == null
                ? List.of()
                : words(text).stream()
                        .filter(word -> word.length() >= SHORTEST_GUESS)
                        .toList();
    }

    private static String contains(String text) {
        return "%" + escapeLike(text) + "%";
    }

    private static void addPriceFilter(PriceRange price, StringBuilder sql, Map<String, Object> params) {
        if (price.max() != null) {
            // Enough on its own without a lower end, and it can use the index
            sql.append(" AND p.min_price <= :maxPrice");
            params.put("maxPrice", price.max());
        }
        if (price.min() != null) {
            sql.append("""
                     AND EXISTS (SELECT 1 FROM product_variants v
                                 WHERE v.product_id = p.id AND v.active AND
                    """).append(CURRENT_PRICE).append(" >= :minPrice");
            if (price.max() != null) {
                sql.append(" AND ").append(CURRENT_PRICE).append(" <= :maxPrice");
            }
            sql.append(")");
            params.put("minPrice", price.min());
        }
    }

    /**
     * Looked up before the products: PostgreSQL uses the index on the product name only when it knows how few
     * shops or categories match.
     */
    private String[] findIds(String sql, String wanted) {
        return jdbcClient
                .sql(sql)
                .param("wanted", wanted)
                .query((rs, rowNum) -> rs.getString("id"))
                .list()
                .toArray(String[]::new);
    }

    /** With those below them. */
    private String[] findCategories(String condition, String wanted) {
        return findIds("""
                WITH wanted AS (SELECT id FROM categories WHERE %s)
                SELECT id FROM categories WHERE id IN (SELECT id FROM wanted) OR parent_id IN (SELECT id FROM wanted)
                """.formatted(condition), wanted);
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private record Counted(Criteria criteria, boolean approximate) {}

    private record Total(long items, Instant until) {}
}
