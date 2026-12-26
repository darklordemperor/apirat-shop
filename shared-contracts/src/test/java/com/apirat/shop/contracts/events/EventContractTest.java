package com.apirat.shop.contracts.events;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.apirat.shop.contracts.ContractSamples;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * Events wait in Kafka and in outboxes while a new version starts, and for some minutes both versions run. So a new
 * version must read the events of the one before, and the one before those of the new one.
 */
class EventContractTest {

    private static final JsonMapper MAPPER = new JsonMapper();

    /** Changing a field shows up here. Copy the file as it was to {@code events-old} before changing it. */
    @ParameterizedTest
    @MethodSource("events")
    void everyFieldIsSentAndReadAsInTheSample(Class<?> event) {
        String sample = "events/" + topicOf(event);
        ContractSamples.assertSends(sample, event);
        ContractSamples.assertReads(sample, event);
    }

    @ParameterizedTest
    @MethodSource("oldSamples")
    void eventsOfEarlierVersionsCanStillBeRead(Path file) throws Exception {
        String topic = file.getFileName().toString().replaceFirst("\\.before-.*", "");
        Class<?> event =
                events().filter(type -> topicOf(type).equals(topic)).findFirst().orElseThrow();
        String json = Files.readString(file);
        assertDoesNotThrow(() -> MAPPER.readValue(json, event));
    }

    /**
     * The version before cannot read a value that it does not know. A new one therefore needs two versions: first all
     * services know it, then one sends it.
     */
    @Test
    void valuesAreAddedOnlyOnPurpose() {
        Map<String, Object> values = new TreeMap<>();
        events().flatMap(event -> Arrays.stream(event.getDeclaredClasses()))
                .filter(Class::isEnum)
                .forEach(type -> values.put(
                        type.getDeclaringClass().getSimpleName() + "." + type.getSimpleName(),
                        Arrays.stream(type.getEnumConstants())
                                .map(Object::toString)
                                .toList()));
        assertEquals(MAPPER.readTree(ContractSamples.read("event-values")), MAPPER.valueToTree(values));
    }

    @Test
    void samplesWithoutAnEventAreRemoved() throws Exception {
        try (Stream<Path> files = Files.list(folder("/contracts/events"))) {
            assertEquals(
                    events().map(event -> topicOf(event) + ".json").sorted().toList(),
                    files.map(file -> file.getFileName().toString()).sorted().toList());
        }
        assertTrue(events().count() > 20);
    }

    static Stream<Class<?>> events() {
        File[] files = folder("/" + EventEnvelope.class.getPackageName().replace('.', '/'), EventEnvelope.class)
                .toFile()
                .listFiles((directory, name) -> name.endsWith("Event.class"));
        return Arrays.stream(files).map(File::getName).sorted().map(EventContractTest::load);
    }

    static Stream<Path> oldSamples() throws Exception {
        try (Stream<Path> files = Files.list(folder("/contracts/events-old"))) {
            return files.collect(Collectors.toList()).stream();
        }
    }

    private static Class<?> load(String file) {
        try {
            return Class.forName(EventEnvelope.class.getPackageName() + "." + file.replace(".class", ""));
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String topicOf(Class<?> event) {
        try {
            Field topic = event.getField("TOPIC");
            return (String) topic.get(null);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(event + " needs a TOPIC", ex);
        }
    }

    private static Path folder(String name) {
        return folder(name, EventContractTest.class);
    }

    /** The tests have a folder with the same package, so ask next to a class that is in the right one. */
    private static Path folder(String name, Class<?> neighbour) {
        try {
            return neighbour == EventContractTest.class
                    ? Path.of(neighbour.getResource(name).toURI())
                    : Path.of(neighbour
                                    .getResource(neighbour.getSimpleName() + ".class")
                                    .toURI())
                            .getParent();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
