package com.apirat.shop.user.presentation.live;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

/**
 * The open pages of users that are connected to this instance. They only hear that something changed and then load it
 * as always, so a message that gets lost does no harm.
 */
@Component
public class LiveConnections {

    /** Browsers connect again by themselves. By then the login may have ended or the user may be blocked. */
    private static final Duration LONGEST = Duration.ofMinutes(10);
    /** The oldest one is closed for the next. */
    private static final int MAX_PER_USER = 10;

    private final Map<String, List<SseEmitter>> connections = new ConcurrentHashMap<>();
    /** A page that does not read must not hold up the others. */
    private final ExecutorService senders = Executors.newVirtualThreadPerTaskExecutor();

    public SseEmitter open(String keycloakSub) {
        SseEmitter connection = new SseEmitter(LONGEST.toMillis());
        connection.onCompletion(() -> remove(keycloakSub, connection));
        connection.onTimeout(connection::complete);
        connection.onError(error -> remove(keycloakSub, connection));
        connections.compute(keycloakSub, (sub, open) -> {
            List<SseEmitter> mine = open == null ? new CopyOnWriteArrayList<>() : open;
            if (mine.size() >= MAX_PER_USER) {
                senders.execute(mine.removeFirst()::complete);
            }
            mine.add(connection);
            return mine;
        });
        // The answer starts with the first event only
        send(connection, SseEmitter.event().comment("connected"));
        return connection;
    }

    public void tell(String keycloakSub, String event, Object data) {
        of(keycloakSub)
                .forEach(connection ->
                        send(connection, SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON)));
    }

    /** Proxies close connections on which nothing happens, and a page that is gone is noticed only by writing to it. */
    @Scheduled(fixedDelayString = "${app.live.heartbeat-interval-ms:20000}")
    public void keepAlive() {
        connections
                .keySet()
                .forEach(sub -> of(sub).forEach(connection ->
                        send(connection, SseEmitter.event().comment("still here"))));
    }

    // Before the web server waits for all open requests to end
    @EventListener(ContextClosedEvent.class)
    void closeAll() {
        connections.keySet().forEach(sub -> of(sub).forEach(SseEmitter::complete));
        senders.shutdown();
    }

    private List<SseEmitter> of(String keycloakSub) {
        return connections.getOrDefault(keycloakSub, List.of());
    }

    private void remove(String keycloakSub, SseEmitter connection) {
        connections.computeIfPresent(keycloakSub, (sub, open) -> {
            open.remove(connection);
            return open.isEmpty() ? null : open;
        });
    }

    private void send(SseEmitter connection, SseEventBuilder event) {
        senders.execute(() -> {
            try {
                connection.send(event);
            } catch (IOException | IllegalStateException ex) {
                // The page was closed; the callbacks above forget it
                connection.completeWithError(ex);
            }
        });
    }
}
