package com.apirat.shop.gateway.web;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a browser noticed while somebody used the website. Anybody can send anything here, so everything is cut to a
 * size and a shape that is safe in a metric and in a log.
 *
 * @param page the path of the route and not of the page, such as {@code products/:slug}
 */
public record BrowserReport(String page, List<Vital> vitals, List<Failure> failures) {

    static final Set<String> TIMES = Set.of("LCP", "INP", "FCP", "TTFB");
    static final String LAYOUT_SHIFT = "CLS";

    private static final Pattern PAGE = Pattern.compile("[a-z0-9:/-]{1,60}");
    private static final int MAX_ENTRIES = 10;
    private static final int MAX_MESSAGE = 300;
    private static final int MAX_STACK = 1500;
    /** Nobody waits longer for a page; a computer that slept in between says so. */
    private static final double MAX_MILLIS = 120_000;

    public BrowserReport {
        page = pageOf(page);
        vitals = vitals == null
                ? List.of()
                : vitals.stream().filter(Vital::isUsable).limit(MAX_ENTRIES).toList();
        failures = failures == null
                ? List.of()
                : failures.stream().limit(MAX_ENTRIES).toList();
    }

    /** Milliseconds, or for the layout shift a number without a unit. */
    public record Vital(String name, double value) {

        private boolean isUsable() {
            return value >= 0
                    && (LAYOUT_SHIFT.equals(name)
                            ? value <= 100
                            : name != null && TIMES.contains(name) && value <= MAX_MILLIS);
        }
    }

    public record Failure(String page, String message, String stack) {

        public Failure {
            page = pageOf(page);
            message = oneLine(message, MAX_MESSAGE);
            stack = oneLine(stack, MAX_STACK);
        }
    }

    private static String pageOf(String page) {
        return page != null && PAGE.matcher(page).matches() ? page : "other";
    }

    /** A line break could otherwise pretend to be another line of the log. */
    private static String oneLine(String text, int length) {
        if (text == null) {
            return "";
        }
        String line = text.replaceAll("\\s+", " ").replaceAll("\\p{Cntrl}", "").strip();
        return line.length() <= length ? line : line.substring(0, length);
    }
}
