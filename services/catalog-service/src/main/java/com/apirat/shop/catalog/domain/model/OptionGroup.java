package com.apirat.shop.catalog.domain.model;

import java.util.List;

/**
 * A choice the buyer makes, for example "Color" with values "Black" and "White".
 */
public record OptionGroup(String name, List<String> values) {

    public OptionGroup {
        values = List.copyOf(values);
    }
}
