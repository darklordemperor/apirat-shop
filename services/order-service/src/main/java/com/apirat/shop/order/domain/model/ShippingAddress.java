package com.apirat.shop.order.domain.model;

public record ShippingAddress(String recipientName, String phone, String address) {

    public ShippingAddress {
        recipientName = recipientName.strip();
        phone = phone.strip();
        address = address.strip();
    }
}
