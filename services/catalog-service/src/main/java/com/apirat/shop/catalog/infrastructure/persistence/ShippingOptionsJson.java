package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.domain.model.ShippingOption;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The column {@code shops.shipping_options}. */
@Component
class ShippingOptionsJson {

    private static final TypeReference<List<ShippingOption>> OPTIONS = new TypeReference<>() {
    };

    private final JsonMapper jsonMapper;

    ShippingOptionsJson(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    List<ShippingOption> read(String json) {
        return jsonMapper.readValue(json, OPTIONS);
    }

    String write(List<ShippingOption> options) {
        return jsonMapper.writeValueAsString(options);
    }
}
