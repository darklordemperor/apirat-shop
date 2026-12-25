package com.apirat.shop.contracts;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * What one service sends to another, as files in {@code src/test/resources/contracts}. The tests of the one that sends
 * and of the one that reads use the same file, so neither can change without the other noticing. A file in
 * {@code http/} has only the fields that somebody reads.
 */
public final class ContractSamples {

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private ContractSamples() {}

    /** @param name such as {@code http/catalog-variants} */
    public static String read(String name) {
        try (InputStream file = ContractSamples.class.getResourceAsStream("/contracts/" + name + ".json")) {
            if (file == null) {
                throw new AssertionError("There is no contracts/" + name + ".json. Describe there what is sent");
            }
            return new String(file.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** For the one that sends: its type must have every field of the file, with values that look the same. */
    public static void assertSends(String name, Type type) {
        assertContains(name, read(name), throughType(name, type), true);
    }

    /** For the one that reads: the file must have everything that its type needs. */
    public static void assertReads(String name, Type type) {
        assertContains(name, throughType(name, type), read(name), true);
    }

    /** For a real answer. Its values differ, but not the fields and not their kind; null can be anything. */
    public static void assertAnswers(String name, String answer) {
        assertContains(name, read(name), answer, false);
    }

    private static String throughType(String name, Type type) {
        return MAPPER.writeValueAsString(MAPPER.readValue(read(name), MAPPER.constructType(type)));
    }

    private static void assertContains(String name, String expected, String actual, boolean sameValues) {
        List<String> problems = new ArrayList<>();
        compare("", MAPPER.readTree(expected), MAPPER.readTree(actual), sameValues, problems);
        if (!problems.isEmpty()) {
            throw new AssertionError(
                    "contracts/" + name + ".json is broken: " + String.join("; ", problems)
                            + ". Another service relies on it: add the new field first, and remove the old one in a later version");
        }
    }

    private static void compare(
            String path, JsonNode expected, JsonNode actual, boolean sameValues, List<String> problems) {
        if (expected.isObject() && actual.isObject()) {
            expected.properties().forEach(field -> {
                String inside = path + "/" + field.getKey();
                JsonNode value = actual.get(field.getKey());
                if (value == null) {
                    problems.add(inside + " is missing");
                } else {
                    compare(inside, field.getValue(), value, sameValues, problems);
                }
            });
        } else if (expected.isArray() && actual.isArray()) {
            int size = sameValues ? expected.size() : Math.min(expected.size(), 1);
            if (actual.size() < size) {
                problems.add(path + " has too few entries");
                return;
            }
            for (int i = 0; i < size; i++) {
                compare(path + "/" + i, expected.get(i), actual.get(i), sameValues, problems);
            }
        } else if (!sameValues && (expected.isNull() || actual.isNull())) {
            return;
        } else if (expected.getNodeType() != actual.getNodeType()) {
            problems.add(path + " is " + actual.getNodeType() + " and not " + expected.getNodeType());
        } else if (sameValues && !sameValue(expected, actual)) {
            problems.add(path + " became " + actual + " and was " + expected);
        }
    }

    private static boolean sameValue(JsonNode expected, JsonNode actual) {
        return expected.isNumber()
                ? expected.decimalValue().compareTo(actual.decimalValue()) == 0
                : expected.equals(actual);
    }
}
