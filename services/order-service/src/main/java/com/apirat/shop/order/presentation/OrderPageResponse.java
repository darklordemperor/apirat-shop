package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.port.OrderRepository.OrderPage;
import com.apirat.shop.order.domain.model.Order;
import java.util.List;
import java.util.function.Function;

public record OrderPageResponse<T>(List<T> items, int page, int size, long totalItems, long totalPages) {

    static <T> OrderPageResponse<T> from(OrderPage page, Function<Order, T> mapper) {
        return new OrderPageResponse<>(
                page.items().stream().map(mapper).toList(),
                page.page(),
                page.size(),
                page.totalItems(),
                Math.ceilDiv(page.totalItems(), page.size()));
    }
}
