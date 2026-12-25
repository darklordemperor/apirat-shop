package com.apirat.shop.catalog.domain.model;

import java.util.List;

/**
 * The measures of every size: {@code measures} names them, for example "Chest (cm)", and each row has one value for
 * each, which can be empty.
 */
public record SizeChart(List<String> measures, List<Row> rows) {

    public record Row(String size, List<String> values) {

        public Row {
            values = List.copyOf(values);
        }
    }

    public SizeChart {
        measures = List.copyOf(measures);
        rows = List.copyOf(rows);
    }

    /** What a seller sends to take the chart away. */
    boolean isEmpty() {
        return measures.isEmpty() && rows.isEmpty();
    }
}
