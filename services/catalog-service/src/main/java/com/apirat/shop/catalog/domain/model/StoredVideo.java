package com.apirat.shop.catalog.domain.model;

import java.util.UUID;

/** A video in the storage. */
public record StoredVideo(UUID id, String contentType, int bytes) {}
