package com.apirat.shop.catalog.domain.model;

import java.util.UUID;

/** {@code parentId} is null for a main category. One below it has none below itself. */
public record Category(UUID id, String slug, String name, UUID parentId) {}
