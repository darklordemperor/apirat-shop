package com.apirat.shop.catalog.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * A wide picture on the home page. {@code link} is an address in this shop such as {@code /shops/…}; {@code endsAt} is
 * null for no end, and {@code pictureId} until it has a picture.
 */
public record Banner(UUID id, String title, String link, Instant startsAt, Instant endsAt, UUID pictureId) {}
