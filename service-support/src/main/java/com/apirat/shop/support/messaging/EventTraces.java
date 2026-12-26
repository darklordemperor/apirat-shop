package com.apirat.shop.support.messaging;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Carries the trace of a request through the outbox. Without it a trace would end there, because another thread
 * sends the event later.
 */
public class EventTraces {

    private static final String TRACE_PARENT = "traceparent";

    /** On the span of whatever caused an event. */
    public static final String HAS_EVENTS = "events";

    private final Tracer tracer;
    private final Propagator propagator;

    public EventTraces(Tracer tracer, Propagator propagator) {
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /** For an event that is being written: the current trace as a W3C {@code traceparent}, or null outside of one. */
    String current() {
        Span span = tracer.currentSpan();
        if (span == null) {
            return null;
        }
        Map<String, String> headers = new HashMap<>();
        propagator.inject(span.context(), headers, Map::put);
        span.tag(HAS_EVENTS, "true");
        return headers.get(TRACE_PARENT);
    }

    /** The action, to be run later or by another thread, as a part of the current trace. */
    Runnable inCurrentTrace(Runnable action) {
        Span span = tracer.currentSpan();
        return () -> {
            try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
                action.run();
            }
        };
    }

    /** Runs the action as a part of the given trace, or outside of any when it is null. */
    <T> T resume(String traceParent, String name, Supplier<T> action) {
        if (traceParent == null) {
            return action.get();
        }
        Span span = propagator
                .extract(Map.of(TRACE_PARENT, traceParent), Map::get)
                .name(name)
                .start();
        try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
            return action.get();
        } finally {
            span.end();
        }
    }
}
