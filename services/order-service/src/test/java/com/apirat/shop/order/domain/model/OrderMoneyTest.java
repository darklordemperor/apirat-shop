package com.apirat.shop.order.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.model.TaxInvoice.Buyer;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What an order is worth once it is paid: points, tax invoices and the time to send it. */
class OrderMoneyTest {

    private static final Buyer BUYER = new Buyer("Company", "1101700230708", "Bangkok");
    private static final Instant PAID_AT = Instant.parse("2026-12-24T05:00:00Z");

    private final OrderItem shirts = item("100.00", 3);
    private final OrderItem mug = item("150.00", 1);

    @Test
    void pointsAreEarnedForWhatTheCustomerKeeps() {
        // 450.00 for products, less 20.00 with a coupon and 30 with points
        Order order = order(OrderStatus.COMPLETED, null, null);
        assertThat(order.pointsEarned()).isEqualTo(4);
        ReturnRequest twoShirts = returned(order, Map.of(shirts.variantId(), 2));
        assertThat(order(OrderStatus.RETURN_REQUESTED, null, twoShirts).pointsEarned())
                .isEqualTo(4);
        assertThat(order(OrderStatus.COMPLETED, RefundStatus.PENDING, twoShirts).pointsEarned())
                .isEqualTo(2);
    }

    @Test
    void knowsHowMuchOfItIsReturned() {
        Order order = order(OrderStatus.SHIPPED, null, null);
        assertThat(order.returnedQuantity(shirts)).isZero();
        assertThat(order.returnsEverything()).isFalse();
        assertThat(order.returnAccepted()).isFalse();

        Order some = order(OrderStatus.RETURN_REQUESTED, null, returned(order, Map.of(shirts.variantId(), 3)));
        assertThat(some.returnedQuantity(shirts)).isEqualTo(3);
        assertThat(some.returnedQuantity(mug)).isZero();
        assertThat(some.returnsEverything()).isFalse();
        assertThat(some.returnAccepted()).isFalse();
        assertThat(order(OrderStatus.RETURN_REQUESTED, null, returned(order, Map.of()))
                        .returnsEverything())
                .isTrue();
        // A cancelled order has a refund, too
        assertThat(order(OrderStatus.CANCELLED, RefundStatus.PENDING, null).returnAccepted())
                .isFalse();
    }

    @Test
    void aTaxInvoiceIsAboutWhatWasPaidAndNotReturned() {
        Order order = order(OrderStatus.COMPLETED, null, null);
        TaxInvoice whole = TaxInvoice.draft(order, BUYER, PAID_AT).withNumber(2026, 7);
        // 450.00 + 40.00 - 20.00 - 30.00, of which 7 parts in 107 are the tax
        assertThat(whole.total()).isEqualByComparingTo("440.00");
        assertThat(whole.vat()).isEqualTo("28.79");
        assertThat(whole.net()).isEqualTo("411.21");
        assertThat(whole.number()).isEqualTo("2026-000007");

        ReturnRequest oneMug = returned(order, Map.of(mug.variantId(), 1));
        TaxInvoice rest =
                TaxInvoice.draft(order(OrderStatus.COMPLETED, RefundStatus.SUCCEEDED, oneMug), BUYER, PAID_AT);
        assertThat(rest.total()).isEqualByComparingTo(order.total().subtract(oneMug.refundAmount()));
    }

    @Test
    void nothingIsInvoicedBeforeItArrivedOrWhenAllMoneyWentBack() {
        Order shipped = order(OrderStatus.SHIPPED, null, null);
        assertThatThrownBy(() -> TaxInvoice.draft(shipped, BUYER, PAID_AT))
                .isInstanceOf(BusinessConflictException.class);
        Order returned = order(OrderStatus.COMPLETED, RefundStatus.SUCCEEDED, returned(shipped, Map.of()));
        assertThatThrownBy(() -> TaxInvoice.draft(returned, BUYER, PAID_AT))
                .isInstanceOf(BusinessConflictException.class);
    }

    @Test
    void theTimeToSendAPreorderBeginsOnItsDay() {
        OrderDeadlines deadlines =
                new OrderDeadlines(Duration.ofDays(3), Duration.ofDays(7), Duration.ofDays(2), Duration.ofDays(14));
        assertThat(deadlines.of(order(OrderStatus.PAID, null))).isEqualTo("2026-12-27T05:00:00Z");
        assertThat(deadlines.of(order(OrderStatus.PAID, delivery(null)))).isEqualTo("2026-12-27T05:00:00Z");
        // Midnight in Thailand
        assertThat(deadlines.of(order(OrderStatus.PAID, delivery(LocalDate.of(2027, 1, 10)))))
                .isEqualTo("2027-01-12T17:00:00Z");
        assertThat(deadlines.of(order(OrderStatus.PAID, delivery(LocalDate.of(2026, 12, 1)))))
                .isEqualTo("2026-12-27T05:00:00Z");
        assertThat(deadlines.of(order(OrderStatus.SHIPPED, null))).isEqualTo("2026-12-31T05:00:00Z");
        assertThat(deadlines.of(order(OrderStatus.RETURN_REQUESTED, null))).isEqualTo("2026-12-26T05:00:00Z");
        assertThat(deadlines.of(order(OrderStatus.EXCHANGE_REQUESTED, null))).isEqualTo("2026-12-26T05:00:00Z");
        assertThat(deadlines.of(order(OrderStatus.EXCHANGE_ACCEPTED, null))).isEqualTo("2027-01-07T05:00:00Z");
        assertThat(deadlines.of(order(OrderStatus.COMPLETED, null))).isNull();
    }

    @Test
    void theShopUsesTheCarrierThatTheCustomerPaidFor() {
        assertThat(new Delivery(Carrier.KEX, 100, null).allows(Carrier.KEX)).isTrue();
        assertThat(new Delivery(Carrier.KEX, 100, null).allows(Carrier.FLASH_EXPRESS))
                .isFalse();
        assertThat(delivery(null).allows(Carrier.FLASH_EXPRESS)).isTrue();
    }

    private static Delivery delivery(LocalDate shipsOn) {
        return new Delivery(Carrier.OTHER, 100, shipsOn);
    }

    private static ReturnRequest returned(Order order, Map<UUID, Integer> units) {
        return order.requestReturn(units, "Too small", true, "SUCCESS", PAID_AT);
    }

    private Order order(OrderStatus status, Delivery delivery) {
        return order(status, null, null, delivery);
    }

    private Order order(OrderStatus status, RefundStatus refund, ReturnRequest request) {
        return order(status, refund, request, null);
    }

    private Order order(OrderStatus status, RefundStatus refund, ReturnRequest request, Delivery delivery) {
        return new Order(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "customer",
                UUID.randomUUID(),
                "Shop",
                "seller",
                status,
                null,
                refund,
                new BigDecimal("450.00"),
                new BigDecimal("40.00"),
                new BigDecimal("20.00"),
                BigDecimal.ZERO,
                new BigDecimal("30"),
                new BigDecimal("440.00"),
                null,
                delivery,
                null,
                request,
                null,
                null,
                null,
                PAID_AT,
                PAID_AT,
                List.of(shirts, mug));
    }

    private static OrderItem item(String price, int quantity) {
        return new OrderItem(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "slug",
                "Product",
                "",
                "SKU",
                new BigDecimal(price),
                quantity,
                null,
                BigDecimal.ZERO,
                null);
    }
}
