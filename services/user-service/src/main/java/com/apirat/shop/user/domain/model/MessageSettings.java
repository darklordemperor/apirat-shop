package com.apirat.shop.user.domain.model;

/** What a user wants to be told outside of the shop. */
public record MessageSettings(boolean orderEmails, Language language) {
}
