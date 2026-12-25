package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.TaxInvoiceRepository;
import com.apirat.shop.order.domain.model.TaxInvoice;
import com.apirat.shop.order.domain.model.TaxInvoice.Buyer;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcTaxInvoiceRepository implements TaxInvoiceRepository {

    private final JdbcClient jdbcClient;

    public JdbcTaxInvoiceRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<TaxInvoice> findByOrder(UUID orderId) {
        return jdbcClient
                .sql("SELECT * FROM tax_invoices WHERE order_id = :id")
                .param("id", orderId)
                .query(JdbcTaxInvoiceRepository::mapRow)
                .optional();
    }

    @Override
    public List<TaxInvoice> findBySeller(
            String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone, int limit) {
        return jdbcClient
                .sql("""
                        SELECT * FROM tax_invoices
                        WHERE shop_id IN (SELECT shop_id FROM orders WHERE seller_keycloak_sub = :sub)
                          AND issued_at >= CAST(:from AS TIMESTAMP) AT TIME ZONE :zone
                          AND issued_at < CAST(CAST(:to AS DATE) + 1 AS TIMESTAMP) AT TIME ZONE :zone
                        ORDER BY number
                        LIMIT :limit
                        """)
                .param("sub", sellerKeycloakSub)
                .param("from", from)
                .param("to", to)
                .param("zone", zone.getId())
                .param("limit", limit)
                .query(JdbcTaxInvoiceRepository::mapRow)
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public TaxInvoice issue(TaxInvoice draft, int year) {
        // Also makes the next invoice of the shop wait, so a number is only taken by an invoice that is stored
        int next = jdbcClient
                .sql("""
                        INSERT INTO tax_invoice_numbers AS n (shop_id, year, last_number) VALUES (:shopId, :year, 0)
                        ON CONFLICT (shop_id, year) DO UPDATE SET last_number = n.last_number
                        RETURNING last_number + 1
                        """)
                .param("shopId", draft.shopId())
                .param("year", year)
                .query(Integer.class)
                .single();
        Optional<TaxInvoice> existing = findByOrder(draft.orderId());
        if (existing.isPresent()) {
            return existing.get();
        }
        TaxInvoice invoice = draft.withNumber(year, next);
        jdbcClient
                .sql("""
                        INSERT INTO tax_invoices
                            (order_id, shop_id, number, buyer_name, buyer_tax_id, buyer_address, net, vat, total,
                             issued_at)
                        VALUES (:orderId, :shopId, :number, :name, :taxId, :address, :net, :vat, :total, :issuedAt)
                        """)
                .param("orderId", invoice.orderId())
                .param("shopId", invoice.shopId())
                .param("number", invoice.number())
                .param("name", invoice.buyer().name())
                .param("taxId", invoice.buyer().taxId())
                .param("address", invoice.buyer().address())
                .param("net", invoice.net())
                .param("vat", invoice.vat())
                .param("total", invoice.total())
                .param("issuedAt", JdbcTimestamps.toUtc(invoice.issuedAt()))
                .update();
        jdbcClient
                .sql("UPDATE tax_invoice_numbers SET last_number = :next WHERE shop_id = :shopId AND year = :year")
                .param("next", next)
                .param("shopId", invoice.shopId())
                .param("year", year)
                .update();
        return invoice;
    }

    private static TaxInvoice mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new TaxInvoice(
                rs.getObject("order_id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("number"),
                new Buyer(rs.getString("buyer_name"), rs.getString("buyer_tax_id"), rs.getString("buyer_address")),
                rs.getBigDecimal("net"),
                rs.getBigDecimal("vat"),
                rs.getBigDecimal("total"),
                JdbcTimestamps.instant(rs, "issued_at"));
    }
}
