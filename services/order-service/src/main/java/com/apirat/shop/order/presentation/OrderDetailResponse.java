package com.apirat.shop.order.presentation;

import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.ShippingAddress;

/** {@code shipTo} is personal data: only for the customer and for admins. */
public record OrderDetailResponse(OrderResponse order, ShippingAddress shipTo) {

    static OrderDetailResponse from(Order order) {
        return new OrderDetailResponse(OrderResponse.from(order), order.shippingAddress());
    }
}
