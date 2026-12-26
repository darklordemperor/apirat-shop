package com.apirat.shop.logexport;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.api.logs.LoggerProvider;
import io.opentelemetry.api.logs.Severity;
import io.opentelemetry.api.trace.Span;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Hands every log line to OpenTelemetry, which adds the ids of the current trace. */
public class OpenTelemetryLogAppender extends AppenderBase<ILoggingEvent> implements AutoCloseable {

    /** On every span in which something was logged, so that a trace is kept when a log line names it. */
    public static final String LOGGED = "logged";

    private static final AttributeKey<String> REQUEST_ID = AttributeKey.stringKey("request_id");
    private static final AttributeKey<String> STACK_TRACE = AttributeKey.stringKey("exception.stacktrace");
    /** The exporter logs its own failures. Exporting those would fail again. */
    private static final String EXPORTER = "io.opentelemetry";

    private final LoggerProvider loggers;

    private OpenTelemetryLogAppender(LoggerProvider loggers) {
        this.loggers = loggers;
        setName("OPEN_TELEMETRY");
    }

    /** From now on, until it is closed. */
    public static OpenTelemetryLogAppender attachTo(OpenTelemetry openTelemetry) {
        OpenTelemetryLogAppender appender = new OpenTelemetryLogAppender(openTelemetry.getLogsBridge());
        appender.attach();
        return appender;
    }

    private void attach() {
        LoggerContext logback = (LoggerContext) LoggerFactory.getILoggerFactory();
        setContext(logback);
        start();
        logback.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(this);
    }

    @Override
    public void close() {
        ((LoggerContext) LoggerFactory.getILoggerFactory())
                .getLogger(Logger.ROOT_LOGGER_NAME)
                .detachAppender(this);
        stop();
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (event.getLoggerName().startsWith(EXPORTER)) {
            return;
        }
        Span.current().setAttribute(LOGGED, "true");
        LogRecordBuilder line = loggers.get(event.getLoggerName())
                .logRecordBuilder()
                .setTimestamp(event.getInstant())
                .setSeverity(severity(event.getLevel()))
                .setSeverityText(event.getLevel().toString())
                .setBody(event.getFormattedMessage());
        String requestId = event.getMDCPropertyMap().get("requestId");
        if (requestId != null) {
            line.setAttribute(REQUEST_ID, requestId);
        }
        if (event.getThrowableProxy() != null) {
            line.setAttribute(STACK_TRACE, ThrowableProxyUtil.asString(event.getThrowableProxy()));
        }
        line.emit();
    }

    private static Severity severity(Level level) {
        return switch (level.toInt()) {
            case Level.ERROR_INT -> Severity.ERROR;
            case Level.WARN_INT -> Severity.WARN;
            case Level.INFO_INT -> Severity.INFO;
            case Level.DEBUG_INT -> Severity.DEBUG;
            default -> Severity.TRACE;
        };
    }
}
