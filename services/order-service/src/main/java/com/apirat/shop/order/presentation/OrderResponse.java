package com.apirat.shop.order.presentation;

import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Cash;
import com.apirat.shop.order.domain.model.Delivery;
import com.apirat.shop.order.domain.model.Exchange;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.order.domain.model.ReturnItem;
import com.apirat.shop.order.domain.model.ReturnRequest;
import com.apirat.shop.order.domain.model.Shipment;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code cash} is null unless the customer pays, or paid, on delivery. */
public record OrderResponse(
        UUID id,
        UUID checkoutId,
        UUID shopId,
        String shopName,
        OrderStatus status,
        CancelReason cancelReason,
        RefundStatus refundStatus,
        Delivery delivery,
        Shipment shipment,
        ReturnResponse returnRequest,
        Exchange exchange,
        BigDecimal subtotal,
        BigDecimal shippingFee,
        BigDecimal productDiscount,
        BigDecimal shippingDiscount,
        BigDecimal pointsDiscount,
        BigDecimal total,
        Cash cash,
        Instant createdAt,
        List<OrderItem> items) {
    static OrderResponse from(Order order) {
        return new OrderResponse(
                order.id(),
                order.checkoutId(),
                order.shopId(),
                order.shopName(),
                order.status(),
                order.cancelReason(),
                order.refundStatus(),
                order.delivery(),
                order.shipment(),
                ReturnResponse.from(order.returnRequest()),
                order.exchange(),
                order.subtotal(),
                order.shippingFee(),
                order.productDiscount(),
                order.shippingDiscount(),
                order.pointsDiscount(),
                order.total(),
                order.cash(),
                order.createdAt(),
                order.items());
    }

    /**
     * {@code refusal} is the answer of the seller, {@code decision} that of an admin; null until there is one.
     * {@code refundAmount} is what the customer gets back when the return is accepted, with the
     * {@code pointsBack}.
     * {@code shipment} is null until the customer says how the units go back.
     */
    public record ReturnResponse(
            String reason,
            String refusal,
            String decision,
            Instant requestedAt,
            List<ReturnItem> items,
            BigDecimal refundAmount,
            int pointsBack,
            Instant restockedAt,
            Shipment shipment) {

        static ReturnResponse from(ReturnRequest request) {
            return request == null
                    ? null
                    : new ReturnResponse(
                            request.reason(),
                            request.refusal(),
                            request.decision(),
                            request.requestedAt(),
                            request.items(),
                            request.refundAmount(),
                            request.pointsBack(),
                            request.restockedAt(),
                            request.shipment());
        }
    }
}
