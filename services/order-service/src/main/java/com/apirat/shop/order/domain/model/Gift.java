package com.apirat.shop.order.domain.model;

/** The goods are a present. {@code message} is for whoever gets it, and can be empty. */
public record Gift(String message, boolean hidePrices) {

    public Gift {
        message = message == null ? "" : message.strip();
    }
}
