package com.qc.template.manager;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import static com.qc.template.constant.ArticleConstant.SSE_RECONNECT_TIME_MS;
import static com.qc.template.constant.ArticleConstant.SSE_TIMEOUT_MS;

/** Maintains a bounded, process-local replay window for each article task. */
@Component
@Slf4j
public class SseEmitterManager {
    private static final int MAX_EVENTS = 4096;
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_IDLE_TASKS = 128;
    private static final long IDLE_TTL_MS = 30 * 60 * 1000L;
    private final Map<String, Stream> streams = new HashMap<>();

    private record Event(long sequence, String payload, int bytes) {}
    private static final class Stream {
        final String epoch = UUID.randomUUID().toString();
        final Deque<Event> events = new ArrayDeque<>();
        long sequence;
        int bytes;
        long touched = System.currentTimeMillis();
        SseEmitter emitter;
        int users; // guarded by streams
        String id(long sequence) { return epoch + ":" + sequence; }
    }

    /** Registers the connection and replays missing events atomically with live sends. */
    public SseEmitter createEmitter(String taskId, String lastEventId) {
        Stream stream = acquire(taskId, true, true);
        try {
            synchronized (stream) {
                stream.touched = System.currentTimeMillis();
                SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
                stream.emitter = emitter;
                emitter.onTimeout(() -> removeEmitter(taskId, emitter));
                emitter.onCompletion(() -> removeEmitter(taskId, emitter));
                emitter.onError(error -> removeEmitter(taskId, emitter));

                Long cursor = parseCursor(stream, lastEventId);
                boolean reconnect = lastEventId != null && !lastEventId.isBlank();
                boolean missing = reconnect && (cursor == null || cursor > stream.sequence
                        || (!stream.events.isEmpty() && cursor < stream.events.getFirst().sequence() - 1)
                        || (stream.events.isEmpty() && cursor < stream.sequence));
                try {
                    // The initial cursor identifies the boundary before any newly generated events.
                    sendTo(emitter, "{\"type\":\"SSE_READY\"}", reconnect ? null : stream.id(stream.sequence));
                    if (missing) {
                        sendTo(emitter, "{\"type\":\"SSE_RESET\"}", null);
                    } else if (reconnect) {
                        for (Event event : stream.events) {
                            if (event.sequence() > cursor) sendTo(emitter, event.payload(), stream.id(event.sequence()));
                        }
                    }
                    sendTo(emitter, "{\"type\":\"SSE_REPLAY_DONE\"}", null);
                } catch (IOException | IllegalStateException e) {
                    log.warn("SSE replay failed, taskId={}", taskId, e);
                    if (stream.emitter == emitter) stream.emitter = null;
                }
                return emitter;
            }
        } finally {
            release(stream);
        }
    }

    private Long parseCursor(Stream stream, String cursor) {
        if (cursor == null || !cursor.startsWith(stream.epoch + ":")) return null;
        try {
            long value = Long.parseLong(cursor.substring(stream.epoch.length() + 1));
            return value < 0 ? null : value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public void send(String taskId, String message) {
        Stream stream = acquire(taskId, true, false);
        try {
            synchronized (stream) {
                stream.touched = System.currentTimeMillis();
                int size = message.getBytes(StandardCharsets.UTF_8).length;
                Event event = new Event(++stream.sequence, message, size);
                stream.events.addLast(event);
                stream.bytes += size;
                while (stream.events.size() > MAX_EVENTS || stream.bytes > MAX_BYTES) {
                    stream.bytes -= stream.events.removeFirst().bytes();
                }
                SseEmitter emitter = stream.emitter;
                if (emitter != null) {
                    try {
                        sendTo(emitter, message, stream.id(event.sequence()));
                    } catch (IOException | IllegalStateException e) {
                        log.warn("SSE send failed, taskId={}", taskId, e);
                        if (stream.emitter == emitter) stream.emitter = null;
                    }
                }
            }
        } finally {
            release(stream);
        }
    }

    private void sendTo(SseEmitter emitter, String message, String id) throws IOException {
        SseEmitter.SseEventBuilder event = SseEmitter.event().data(message).reconnectTime(SSE_RECONNECT_TIME_MS);
        if (id != null) event.id(id);
        emitter.send(event);
    }

    private void removeEmitter(String taskId, SseEmitter emitter) {
        Stream stream = acquire(taskId, false, false);
        if (stream == null) return;
        try {
            synchronized (stream) {
                if (stream.emitter == emitter) {
                    stream.emitter = null;
                    stream.touched = System.currentTimeMillis();
                }
            }
        } finally {
            release(stream);
        }
    }

    public void complete(String taskId) {
        Stream stream = acquire(taskId, false, false);
        if (stream == null) return;
        SseEmitter emitter;
        try {
            synchronized (stream) {
                emitter = stream.emitter;
                stream.emitter = null;
                stream.touched = System.currentTimeMillis();
            }
            if (emitter != null) emitter.complete();
        } finally {
            release(stream);
        }
    }

    public boolean exists(String taskId) {
        Stream stream = acquire(taskId, false, false);
        if (stream == null) return false;
        try {
            synchronized (stream) { return stream.emitter != null; }
        } finally {
            release(stream);
        }
    }

    // Reference counts prevent pruning a stream while another thread is using it.
    private Stream acquire(String taskId, boolean create, boolean clean) {
        synchronized (streams) {
            if (clean) prune();
            Stream stream = create ? streams.computeIfAbsent(taskId, ignored -> new Stream()) : streams.get(taskId);
            if (stream != null) stream.users++;
            return stream;
        }
    }

    private void release(Stream stream) {
        synchronized (streams) { stream.users--; }
    }

    private void prune() {
        long now = System.currentTimeMillis();
        Iterator<Stream> iterator = streams.values().iterator();
        while (iterator.hasNext()) {
            Stream stream = iterator.next();
            if (stream.users == 0 && stream.emitter == null && now - stream.touched > IDLE_TTL_MS) iterator.remove();
        }
        while (streams.values().stream().filter(stream -> stream.users == 0 && stream.emitter == null).count() > MAX_IDLE_TASKS) {
            String oldest = null;
            long oldestTime = Long.MAX_VALUE;
            for (Map.Entry<String, Stream> entry : streams.entrySet()) {
                if (entry.getValue().users == 0 && entry.getValue().emitter == null && entry.getValue().touched < oldestTime) {
                    oldest = entry.getKey();
                    oldestTime = entry.getValue().touched;
                }
            }
            if (oldest == null) break;
            streams.remove(oldest);
        }
    }
}
