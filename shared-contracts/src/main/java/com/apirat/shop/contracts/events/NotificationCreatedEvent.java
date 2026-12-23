package com.apirat.shop.contracts.events;

/** user-service tells itself, because the page of the recipient may be connected to another instance. */
public record NotificationCreatedEvent(String recipientKeycloakSub) {

    public static final String TOPIC = "user.notification-created.v1";
}
