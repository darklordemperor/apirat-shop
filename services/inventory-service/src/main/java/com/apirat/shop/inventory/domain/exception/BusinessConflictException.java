package com.apirat.shop.inventory.domain.exception;

/**
 * The request is valid but not allowed in the current state of the resource. The code tells the frontend which
 * text to show (problem.ts); the message is for developers.
 */
public class BusinessConflictException extends RuntimeException {

    private final String code;

    public BusinessConflictException(String message) {
        this("conflict", message);
    }

    public BusinessConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
