package com.apirat.shop.catalog.domain.exception;

public class SellerBlockedException extends RuntimeException {

    public SellerBlockedException() {
        super("Seller account is blocked");
    }
}
