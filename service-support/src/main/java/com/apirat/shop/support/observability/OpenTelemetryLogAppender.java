package com.apirat.shop.support.observability;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.api.logs.LoggerProvider;
import io.opentelemetry.api.logs.Severity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Hands every log line to OpenTelemetry, which adds the ids of the current trace. */
public class OpenTelemetryLogAppender extends AppenderBase<ILoggingEvent> implements AutoCloseable {

    private static final AttributeKey<String> REQUEST_ID = AttributeKey.stringKey("request_id");
    private static final AttributeKey<String> STACK_TRACE = AttributeKey.stringKey("exception.stacktrace");
    /** The exporter logs its own failures. Exporting those would fail again. */
    private static final String EXPORTER = "io.opentelemetry";

    private final LoggerProvider loggers;

    public OpenTelemetryLogAppender(LoggerProvider loggers) {
        this.loggers = loggers;
        setName("OPEN_TELEMETRY");
    }

    void attach() {
        LoggerContext logback = (LoggerContext) LoggerFactory.getILoggerFactory();
        setContext(logback);
        start();
        logback.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(this);
    }

    @Override
    public void close() {
        ((LoggerContext) LoggerFactory.getILoggerFactory()).getLogger(Logger.ROOT_LOGGER_NAME).detachAppender(this);
        stop();
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (event.getLoggerName().startsWith(EXPORTER)) {
            return;
        }
        LogRecordBuilder line = loggers.get(event.getLoggerName()).logRecordBuilder()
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
