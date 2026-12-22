package com.apirat.shop.catalog.domain.exception;

/** The code tells the frontend which text to show (problem.ts); the message is for developers. */
public class InvalidProductException extends RuntimeException {

    private final String code;

    public InvalidProductException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
