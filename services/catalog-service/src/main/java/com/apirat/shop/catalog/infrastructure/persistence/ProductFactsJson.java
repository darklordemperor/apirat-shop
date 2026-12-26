package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.domain.model.SizeChart;
import com.apirat.shop.catalog.domain.model.Spec;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The columns {@code products.specs} and {@code products.size_chart}. */
@Component
class ProductFactsJson {

    private static final TypeReference<List<Spec>> SPECS = new TypeReference<>() {};

    private final JsonMapper jsonMapper;

    ProductFactsJson(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    List<Spec> readSpecs(String json) {
        return jsonMapper.readValue(json, SPECS);
    }

    SizeChart readSizeChart(String json) {
        return json == null ? null : jsonMapper.readValue(json, SizeChart.class);
    }

    String write(List<Spec> specs) {
        return jsonMapper.writeValueAsString(specs);
    }

    String write(SizeChart chart) {
        return chart == null ? null : jsonMapper.writeValueAsString(chart);
    }
}
