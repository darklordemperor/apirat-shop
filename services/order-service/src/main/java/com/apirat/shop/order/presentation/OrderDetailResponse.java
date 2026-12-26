package com.apirat.shop.order.presentation;

import com.apirat.shop.order.domain.model.Gift;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.ShippingAddress;

/**
 * {@code shipTo} is personal data: only for the customer and for admins. {@code gift} is null unless the goods are a
 * present.
 */
public record OrderDetailResponse(OrderResponse order, ShippingAddress shipTo, Gift gift) {

    static OrderDetailResponse from(Order order) {
        return new OrderDetailResponse(OrderResponse.from(order), order.shippingAddress(), order.gift());
    }
}
