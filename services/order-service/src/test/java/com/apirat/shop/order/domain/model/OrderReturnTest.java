package com.apirat.shop.order.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.apirat.shop.order.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderReturnTest {

    private final OrderItem shirts = item("99.99", 3);
    private final OrderItem mug = item("100.03", 1);

    @Test
    void aPartIsRefundedWithItsShareOfTheDiscountButWithoutTheDelivery() {
        ReturnRequest request = request(order("50.00"), Map.of(shirts.variantId(), 1));
        assertThat(request.itemsAmount()).isEqualByComparingTo("99.99");
        // 350.00 of 400.00 were paid: 99.99 * 350 / 400 = 87.49125
        assertThat(request.refundAmount()).isEqualTo("87.49");
        assertThat(request.items()).containsExactly(new ReturnItem(shirts.variantId(), 1, 0));
    }

    @Test
    void unitsOfABundleAreRefundedForWhatTheyCost() {
        // Three for 100.00 instead of 110.00
        OrderItem bundled = item("36.67", 3, "10.01");
        assertThat(bundled.priceOf(1)).isEqualTo("33.33");
        assertThat(bundled.priceOf(2)).isEqualTo("66.67");
        assertThat(bundled.priceOf(3)).isEqualTo("100.00");
    }

    @Test
    void everythingIsRefundedInFullHoweverItIsNamed() {
        Order order = order("50.00");
        assertThat(request(order, Map.of()).refundAmount()).isEqualTo(order.total());
        assertThat(request(order, Map.of(shirts.variantId(), 3, mug.variantId(), 1))
                        .refundAmount())
                .isEqualTo(order.total());
    }

    @Test
    void pointsComeBackAsPointsAndTheRestOfAPointAsMoney() {
        Order order = order("40.00", new BigDecimal("50"));
        Map<UUID, Integer> oneMug = Map.of(mug.variantId(), 1);
        BigDecimal withoutPoints = request(order("40.00"), oneMug).refundAmount();
        ReturnRequest some = request(order, oneMug);
        assertThat(some.pointsBack()).isPositive().isLessThan(50);
        assertThat(some.refundAmount().add(BigDecimal.valueOf(some.pointsBack())))
                .isEqualByComparingTo(withoutPoints);
        ReturnRequest all = request(order, Map.of());
        assertThat(all.pointsBack()).isEqualTo(50);
        assertThat(all.refundAmount()).isEqualByComparingTo(order.total());
    }

    @Test
    void refusesWhatWasNotBoughtOrNotPaid() {
        Order order = order("0.00");
        Order free = order("400.00");
        Map<UUID, Integer> tooMany = Map.of(shirts.variantId(), 4);
        Map<UUID, Integer> unknown = Map.of(UUID.randomUUID(), 1);
        Map<UUID, Integer> one = Map.of(mug.variantId(), 1);
        assertThatThrownBy(() -> request(order, tooMany)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> request(order, unknown)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> request(free, one)).isInstanceOf(BusinessConflictException.class);
    }

    private static ReturnRequest request(Order order, Map<UUID, Integer> wanted) {
        return order.requestReturn(wanted, "Too small", false, "SUCCESS", Instant.EPOCH);
    }

    private Order order(String discount) {
        return order(discount, BigDecimal.ZERO);
    }

    private Order order(String discount, BigDecimal points) {
        BigDecimal subtotal = new BigDecimal("400.00");
        BigDecimal shippingFee = new BigDecimal("40.00");
        BigDecimal productDiscount = new BigDecimal(discount);
        return new Order(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "customer",
                UUID.randomUUID(),
                "Shop",
                "seller",
                OrderStatus.SHIPPED,
                null,
                null,
                subtotal,
                shippingFee,
                productDiscount,
                BigDecimal.ZERO,
                points,
                subtotal.add(shippingFee).subtract(productDiscount).subtract(points),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                Instant.EPOCH,
                Instant.EPOCH,
                List.of(shirts, mug));
    }

    private static OrderItem item(String price, int quantity) {
        return item(price, quantity, "0.00");
    }

    private static OrderItem item(String price, int quantity, String discount) {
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
                new BigDecimal(discount),
                null);
    }
}
