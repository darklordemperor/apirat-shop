package com.apirat.shop.catalog.presentation.csv;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Comma-separated values as in RFC 4180: a value in quotes can contain commas, line breaks and doubled quotes. */
final class CsvText {

    /** Tells Excel that the file is UTF-8; without it Thai text is garbled. */
    static final String BYTE_ORDER_MARK = "\uFEFF";

    private CsvText() {}

    /** {@code line} is where the record starts in the file, counted from one. */
    record Row(int line, List<String> values) {}

    static String decode(byte[] content) {
        try {
            // Unlike new String(...), this refuses bytes that are not UTF-8 instead of replacing them
            String text = StandardCharsets.UTF_8
                    .newDecoder()
                    .decode(ByteBuffer.wrap(content))
                    .toString();
            return text.startsWith(BYTE_ORDER_MARK) ? text.substring(1) : text;
        } catch (CharacterCodingException ex) {
            throw new InvalidProductException("csv-not-utf8", "The file is not UTF-8");
        }
    }

    /** Leaves out empty lines. */
    static List<Row> parse(String text) {
        List<Row> rows = new ArrayList<>();
        List<String> values = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        int line = 1;
        int start = 1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                line++;
            }
            if (quoted) {
                if (c != '"') {
                    value.append(c);
                } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    value.append(c);
                    i++;
                } else {
                    quoted = false;
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                values.add(take(value));
            } else if (c == '\n') {
                values.add(take(value));
                addRow(rows, start, values);
                values = new ArrayList<>();
                start = line;
            } else if (c != '\r') {
                value.append(c);
            }
        }
        if (quoted) {
            throw new InvalidProductException("csv-quote-open", "A quote is never closed");
        }
        values.add(take(value));
        addRow(rows, start, values);
        return rows;
    }

    static String format(List<String> values) {
        return String.join(",", values.stream().map(CsvText::quote).toList()) + "\r\n";
    }

    private static void addRow(List<Row> rows, int line, List<String> values) {
        if (values.stream().anyMatch(value -> !value.isBlank())) {
            rows.add(new Row(line, values));
        }
    }

    private static String take(StringBuilder value) {
        String taken = value.toString();
        value.setLength(0);
        return taken;
    }

    private static String quote(String value) {
        return value.chars().anyMatch(c -> c == ',' || c == '"' || c == '\n' || c == '\r')
                ? '"' + value.replace("\"", "\"\"") + '"'
                : value;
    }
}
