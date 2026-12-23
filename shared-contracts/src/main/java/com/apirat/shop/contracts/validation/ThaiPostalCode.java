package com.apirat.shop.contracts.validation;

public final class ThaiPostalCode {

    public static final String PATTERN = "^[1-9][0-9]{4}$";
    public static final String MESSAGE = "must be a Thai postal code such as 10110";

    private ThaiPostalCode() {
    }
}
