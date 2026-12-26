package com.apirat.shop.order.presentation;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Some units of a variant of an order. */
public record UnitsRequest(
        @NotNull UUID variantId, @NotNull @Positive Integer quantity) {

    /** Naming a variant twice means both together. */
    static Map<UUID, Integer> sum(List<UnitsRequest> units) {
        return units == null
                ? Map.of()
                : units.stream()
                        .collect(Collectors.toMap(UnitsRequest::variantId, UnitsRequest::quantity, Math::addExact));
    }
}
