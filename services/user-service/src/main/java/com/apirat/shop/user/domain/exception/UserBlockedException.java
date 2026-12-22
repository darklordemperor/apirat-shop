package com.apirat.shop.user.domain.exception;

public class UserBlockedException extends RuntimeException {

    public UserBlockedException(String keycloakSub) {
        super("User account is blocked: " + keycloakSub);
    }
}
