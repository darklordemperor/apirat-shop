package com.apirat.shop.order.domain.model;

import com.apirat.shop.order.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

/**
 * A simulated tax invoice of one order. It never changes once it has a number. {@code total} is what the customer paid
 * and kept, and has the tax in it already: {@code net} is the part without it.
 */
public record TaxInvoice(
        UUID orderId,
        UUID shopId,
        String number,
        Buyer buyer,
        BigDecimal net,
        BigDecimal vat,
        BigDecimal total,
        Instant issuedAt
) {

    private static final BigDecimal VAT_PERCENT = new BigDecimal("7");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int TAX_ID_LENGTH = 13;

    public record Buyer(String name, String taxId, String address) {
    }

    /** Without a number yet. Only what the customer has received and keeps can be invoiced. */
    public static TaxInvoice draft(Order order, Buyer buyer, Instant now) {
        if (order.status() != OrderStatus.COMPLETED) {
            throw new BusinessConflictException("tax-invoice-too-early", "The customer has not received the order yet");
        }
        BigDecimal total = order.returnAccepted()
                ? order.total().subtract(order.returnRequest().refundAmount())
                : order.total();
        if (total.signum() <= 0) {
            throw new BusinessConflictException("tax-invoice-worth-nothing", "Nothing was paid for this order");
        }
        BigDecimal vat = total.multiply(VAT_PERCENT).divide(HUNDRED.add(VAT_PERCENT), 2, RoundingMode.HALF_UP);
        return new TaxInvoice(order.id(), order.shopId(), null, buyer, total.subtract(vat), vat, total, now);
    }

    public TaxInvoice withNumber(int year, int number) {
        return new TaxInvoice(
                orderId, shopId, "%d-%06d".formatted(year, number), buyer, net, vat, total, issuedAt);
    }

    /** People and companies in Thailand have the same kind of number, whose last digit checks the others. */
    public static boolean isTaxId(String text) {
        if (text == null || !text.matches("[0-9]{" + TAX_ID_LENGTH + "}")) {
            return false;
        }
        int sum = 0;
        for (int position = 0; position < TAX_ID_LENGTH - 1; position++) {
            sum += Character.digit(text.charAt(position), 10) * (TAX_ID_LENGTH - position);
        }
        return Character.digit(text.charAt(TAX_ID_LENGTH - 1), 10) == (11 - sum % 11) % 10;
    }
}
