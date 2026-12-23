package com.example.learning.ai;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 维护正在进行的流式助教轮次，支持断线重连订阅（/resume）、立即作答（/answer-now）与中断（/stop）。
 */
@Component
public class AssistantStreamSessionRegistry {

    private final ConcurrentHashMap<String, ActiveStreamContext> active = new ConcurrentHashMap<>();

    public ActiveStreamContext register(Long sessionId, String requestId) {
        String key = key(sessionId, requestId);
        ActiveStreamContext ctx = new ActiveStreamContext(sessionId, requestId);
        active.put(key, ctx);
        return ctx;
    }

    public ActiveStreamContext get(Long sessionId, String requestId) {
        return active.get(key(sessionId, requestId));
    }

    public void remove(Long sessionId, String requestId, ActiveStreamContext ctx) {
        if (ctx != null) {
            ctx.completeAll();
        }
        active.remove(key(sessionId, requestId), ctx);
    }

    public boolean requestAnswerNow(Long sessionId, String requestId) {
        ActiveStreamContext ctx = get(sessionId, requestId);
        if (ctx == null) {
            return false;
        }
        ctx.answerNowRequested.set(true);
        return true;
    }

    public boolean requestStop(Long sessionId, String requestId) {
        ActiveStreamContext ctx = get(sessionId, requestId);
        if (ctx == null) {
            return false;
        }
        ctx.stopRequested.set(true);
        ctx.emit("stopped", Map.of("requestId", requestId, "status", "STOPPED"));
        ctx.completeAll();
        return true;
    }

    private static String key(Long sessionId, String requestId) {
        return sessionId + ":" + requestId;
    }

    public static final class ActiveStreamContext {
        private final Long sessionId;
        private final String requestId;
        private final AtomicBoolean answerNowRequested = new AtomicBoolean(false);
        private final AtomicBoolean stopRequested = new AtomicBoolean(false);
        private final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
        private final StringBuilder accumulated = new StringBuilder();
        private volatile List<EvidenceItem> evidence = List.of();
        private volatile boolean finished = false;

        public ActiveStreamContext(Long sessionId, String requestId) {
            this.sessionId = sessionId;
            this.requestId = requestId;
        }

        public Long getSessionId() {
            return sessionId;
        }

        public String getRequestId() {
            return requestId;
        }

        public boolean isAnswerNowRequested() {
            return answerNowRequested.get();
        }

        public boolean isStopRequested() {
            return stopRequested.get();
        }

        public void addEmitter(SseEmitter emitter) {
            if (emitter == null) {
                return;
            }
            emitters.add(emitter);
            emitter.onCompletion(() -> emitters.remove(emitter));
            emitter.onTimeout(() -> emitters.remove(emitter));
            emitter.onError(ex -> emitters.remove(emitter));
        }

        public synchronized void appendChunk(String chunk) {
            if (chunk != null && !chunk.isEmpty()) {
                accumulated.append(chunk);
            }
        }

        public synchronized String currentPartial() {
            return accumulated.toString();
        }

        public void setEvidence(List<EvidenceItem> evidence) {
            this.evidence = evidence == null ? List.of() : List.copyOf(evidence);
        }

        public List<EvidenceItem> getEvidence() {
            return evidence;
        }

        public boolean isFinished() {
            return finished;
        }

        public void emit(String eventName, Object data) {
            List<SseEmitter> dead = new ArrayList<>();
            for (SseEmitter emitter : emitters) {
                try {
                    emitter.send(SseEmitter.event().name(eventName).data(data));
                } catch (IOException | IllegalStateException ex) {
                    dead.add(emitter);
                }
            }
            if (!dead.isEmpty()) {
                emitters.removeAll(dead);
            }
        }

        public void completeAll() {
            finished = true;
            for (SseEmitter emitter : emitters) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                    // ignore already closed emitter
                }
            }
            emitters.clear();
        }
    }
}
