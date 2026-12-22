package com.apirat.shop.contracts.validation;

/**
 * Phone numbers in national form: mobile numbers have 10 digits, landlines 9, without spaces or dashes.
 */
public final class ThaiPhoneNumber {

    public static final String PATTERN = "^0(?:[689][0-9]{8}|[2-57][0-9]{7})$";
    public static final String MESSAGE = "must be a Thai phone number such as 0812345678";

    private ThaiPhoneNumber() {
    }
}
