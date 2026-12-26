package com.apirat.shop.order.domain.model;

import java.util.Set;

/**
 * Where a parcel goes, as far as it matters for the price.
 */
public enum ShippingZone {
    /** Bangkok and the provinces around it. */
    BANGKOK_AREA,
    UPCOUNTRY,
    /** Islands, and the provinces for which carriers ask more. */
    REMOTE;

    private static final Set<String> BANGKOK_AREA_PREFIXES = Set.of("10", "11", "12", "73", "74");
    /** Mae Hong Son, Pattani, Yala and Narathiwat. */
    private static final Set<String> REMOTE_PREFIXES = Set.of("58", "94", "95", "96");
    /** Ko Sichang, Ko Chang, Ko Lanta, Ko Yao, Ko Samui, Ko Pha-ngan and Ko Tao. */
    private static final Set<String> ISLANDS =
            Set.of("20120", "23170", "81150", "82160", "84140", "84310", "84320", "84330", "84280", "84360");

    /** The nearest zone without a postal code, for a first idea of the price. */
    public static ShippingZone of(String postalCode) {
        if (postalCode == null) {
            return BANGKOK_AREA;
        }
        String prefix = postalCode.substring(0, 2);
        if (REMOTE_PREFIXES.contains(prefix) || ISLANDS.contains(postalCode)) {
            return REMOTE;
        }
        return BANGKOK_AREA_PREFIXES.contains(prefix) ? BANGKOK_AREA : UPCOUNTRY;
    }
}
