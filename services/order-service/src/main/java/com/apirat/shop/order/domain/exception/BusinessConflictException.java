package com.apirat.shop.order.domain.exception;

/**
 * The request is valid but not allowed in the current state of the resource.
 */
public class BusinessConflictException extends RuntimeException {

    public BusinessConflictException(String message) {
        super(message);
    }
}
