package com.apirat.shop.support.messaging;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Carries the trace of a request through the outbox. Without it a trace would end there, because another thread
 * sends the event later.
 */
public class EventTraces {

    private static final String TRACE_PARENT = "traceparent";

    private final Tracer tracer;
    private final Propagator propagator;

    public EventTraces(Tracer tracer, Propagator propagator) {
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /** The current trace as a W3C {@code traceparent}, or null outside of one. */
    String current() {
        Span span = tracer.currentSpan();
        if (span == null) {
            return null;
        }
        Map<String, String> headers = new HashMap<>();
        propagator.inject(span.context(), headers, Map::put);
        return headers.get(TRACE_PARENT);
    }

    /** Runs the action as a part of the given trace, or outside of any when it is null. */
    boolean resume(String traceParent, String name, BooleanSupplier action) {
        if (traceParent == null) {
            return action.getAsBoolean();
        }
        Span span = propagator.extract(Map.of(TRACE_PARENT, traceParent), Map::get).name(name).start();
        try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
            return action.getAsBoolean();
        } finally {
            span.end();
        }
    }
}
