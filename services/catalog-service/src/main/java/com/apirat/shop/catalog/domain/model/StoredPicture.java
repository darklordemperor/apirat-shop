package com.apirat.shop.catalog.domain.model;

import java.util.UUID;

/** A picture in the storage. {@code hasSmall} says whether there is a smaller copy for lists. */
public record StoredPicture(UUID id, String contentType, boolean hasSmall) {
}
