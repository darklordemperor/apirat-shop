package com.apirat.shop.order.domain.model;

/** {@code address} ends with the postal code. */
public record ShippingAddress(String recipientName, String phone, String address) {

    public static ShippingAddress of(String recipientName, String phone, String address, String postalCode) {
        return new ShippingAddress(
                recipientName,
                phone,
                address.strip().endsWith(postalCode) ? address : address.strip() + " " + postalCode);
    }

    public ShippingAddress {
        recipientName = recipientName.strip();
        phone = phone.strip();
        address = address.strip();
    }
}
