package com.example.learning.ai;
import lombok.Data;

import com.example.learning.common.exception.BizException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.annotation.PreDestroy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Data
@Service
public class AssistantChatTurnOrchestrator {

    private final AssistantTurnService turnService;
    private final AssistantActivityService activityService;
    private final AiService aiService;
    private AssistantReferenceResolverService referenceResolverService;
    private AssistantSessionService sessionService;
    private AssistantStreamSessionRegistry streamRegistry = new AssistantStreamSessionRegistry();
    private final ExecutorService streamExecutor = Executors.newCachedThreadPool();

    public AssistantChatTurnOrchestrator(AssistantTurnService turnService,
                                         AssistantActivityService activityService,
                                         AiService aiService) {
        this.turnService = turnService;
        this.activityService = activityService;
        this.aiService = aiService;
    }

    @PreDestroy
    public void shutdownStreamExecutor() {
        streamExecutor.shutdownNow();
    }

    @Autowired(required = false)
    public void setReferenceResolverService(AssistantReferenceResolverService referenceResolverService) {
        this.referenceResolverService = referenceResolverService;
    }

    @Autowired(required = false)
    public void setSessionService(AssistantSessionService sessionService) {
        this.sessionService = sessionService;
    }

    @Autowired(required = false)
    public void setStreamRegistry(AssistantStreamSessionRegistry streamRegistry) {
        if (streamRegistry != null) {
            this.streamRegistry = streamRegistry;
        }
    }

    public AiController.AssistantChatResponse chat(Long userId,
                                                   Long courseId,
                                                   String message,
                                                   List<java.util.Map<String, String>> history,
                                                   Long sessionId,
                                                   String requestId) {
        return chat(userId, courseId, message, history, sessionId, requestId, null, null);
    }

    public AiController.AssistantChatResponse chat(Long userId,
                                                   Long courseId,
                                                   String message,
                                                   List<java.util.Map<String, String>> history,
                                                   Long sessionId,
                                                   String requestId,
                                                   AssistantReferenceResolverService.ReadingContext readingContext,
                                                   List<AssistantReferenceResolverService.ReferenceItem> references) {
        List<AssistantReferenceResolverService.ReferenceItem> pinnedRefs = List.of();
        if (sessionService != null && sessionId != null) {
            try {
                pinnedRefs = sessionService.getPinnedRefs(userId, sessionId);
            } catch (BizException ex) {
                throw ex;
            } catch (Exception ignored) {
                pinnedRefs = List.of();
            }
        }
        boolean hasContextInput = readingContext != null
            || (references != null && !references.isEmpty())
            || (pinnedRefs != null && !pinnedRefs.isEmpty());
        AssistantReferenceResolverService.ResolvedContext resolvedContext = null;
        if (hasContextInput && referenceResolverService != null) {
            resolvedContext = referenceResolverService.resolve(
                userId, courseId, readingContext, pinnedRefs, references);
        }

        AssistantTurnService.StartResult started = hasContextInput && referenceResolverService != null
            ? turnService.startTurn(
                userId, sessionId, courseId, requestId, message,
                resolvedContext != null && !resolvedContext.normalizedRefs().isEmpty()
                    ? referenceResolverService.toJson(resolvedContext.normalizedRefs()) : null,
                readingContext != null ? referenceResolverService.toJson(readingContext) : null)
            : turnService.startTurn(userId, sessionId, courseId, requestId, message);
        if (!started.created()) {
            return turnService.replayResponse(started.turn());
        }

        AssistantActivityService.ActivityView modelActivity = activityService.start(
            started.turn().id(), "MODEL", "Generating grounded assistant answer");
        if (modelActivity == null) {
            throw new BizException(409, "ASSISTANT_TURN_STOPPED");
        }
        AiController.AssistantChatResponse baseResponse;
        try {
            baseResponse = (resolvedContext != null && resolvedContext.hasContent())
                ? aiService.assistantChatWithSourcesWithoutSuggestions(
                    userId, courseId, message, history, sessionId, requestId, resolvedContext)
                : aiService.assistantChatWithSourcesWithoutSuggestions(
                    userId, courseId, message, history, sessionId, requestId);
        } catch (RuntimeException ex) {
            activityService.finish(
                modelActivity,
                "FAILED",
                modelActivity == null ? null : modelActivity.elapsedMillis(),
                null,
                failureCode(ex));
            turnService.failTurn(userId, started.turn().id(), failureCode(ex));
            throw ex;
        }

        AssistantTurnService.CompletionResult completed = turnService.completeTurn(
            userId, started.turn().id(), baseResponse);
        if (!completed.persisted()) {
            String completedStatus = completed.turn() == null ? "FAILED" : completed.turn().status();
            activityService.finish(
                modelActivity,
                completedStatus,
                modelActivity.elapsedMillis(),
                null,
                failureCode(completed.turn()));
            if ("STOPPED".equals(completedStatus)) {
                throw new BizException(409, "ASSISTANT_TURN_STOPPED");
            }
            throw new BizException(409, "ASSISTANT_TURN_NOT_COMPLETED");
        }

        activityService.finish(
            modelActivity,
            "COMPLETED",
            modelActivity.elapsedMillis(),
            sourceCount(baseResponse),
            null);

        List<AiController.AssistantMemoryView> suggestions = aiService.createMemorySuggestions(
            userId, courseId, message, sessionId, requestId);
        AiController.AssistantChatResponse response = withSuggestions(baseResponse, suggestions);
        if (!suggestions.isEmpty()) {
            turnService.updateReplayPayload(userId, started.turn().id(), response);
            activityService.record(started.turn().id(), "MEMORY", "Memory suggestions evaluated",
                0L, null, null);
        }
        return response;
    }

    public AssistantTurnService.TurnView stop(Long userId, Long sessionId, String requestId) {
        streamRegistry.requestStop(sessionId, requestId);
        return turnService.stopTurn(userId, sessionId, requestId);
    }

    public Map<String, Object> requestAnswerNow(Long userId, Long sessionId, String requestId) {
        AssistantTurnService.TurnView turn = turnService.findTurn(userId, sessionId, requestId);
        boolean active = "RUNNING".equals(turn.status()) && streamRegistry.requestAnswerNow(sessionId, requestId);
        if (active) {
            activityService.record(turn.id(), "ANSWER_NOW", "User requested immediate answer", 0L, null, null);
        }
        return Map.of("accepted", active, "status", turn.status(), "requestId", requestId);
    }

    public SseEmitter chatStream(Long userId,
                                Long courseId,
                                String message,
                                List<Map<String, String>> history,
                                Long sessionId,
                                String requestId,
                                AssistantReferenceResolverService.ReadingContext readingContext,
                                List<AssistantReferenceResolverService.ReferenceItem> references) {
        return chatStreamInternal(userId, courseId, message, history, sessionId, requestId, readingContext, references, null);
    }

    public SseEmitter resumeStream(Long userId, Long sessionId, String requestId) {
        AssistantTurnService.TurnView turn = turnService.findTurn(userId, sessionId, requestId);
        SseEmitter emitter = new SseEmitter(120_000L);
        if ("PERSISTED".equals(turn.status())) {
            AiController.AssistantChatResponse replay = turnService.replayResponse(turn);
            try {
                emitter.send(SseEmitter.event().name("done").data(buildDonePayload(turn.requestId(), turn.id(), replay, turn.continuationOfTurnId())));
                emitter.complete();
            } catch (Exception ex) {
                emitter.completeWithError(ex);
            }
            return emitter;
        }
        if (!"RUNNING".equals(turn.status())) {
            try {
                emitter.send(SseEmitter.event().name("stopped").data(Map.of(
                    "requestId", turn.requestId(),
                    "status", turn.status(),
                    "failureCode", turn.failureCode() == null ? "" : turn.failureCode()
                )));
                emitter.complete();
            } catch (Exception ex) {
                emitter.completeWithError(ex);
            }
            return emitter;
        }
        AssistantStreamSessionRegistry.ActiveStreamContext active = streamRegistry.get(sessionId, requestId);
        String partial = active != null && !active.currentPartial().isEmpty()
            ? active.currentPartial()
            : (turn.partialContent() == null ? "" : turn.partialContent());
        List<EvidenceItem> evidence = active != null ? active.getEvidence() : List.of();
        try {
            emitter.send(SseEmitter.event().name("partial").data(Map.of(
                "requestId", turn.requestId(),
                "turnId", turn.id(),
                "partialContent", partial,
                "evidence", evidence
            )));
            if (active != null && !active.isFinished()) {
                active.addEmitter(emitter);
            } else {
                emitter.complete();
            }
        } catch (Exception ex) {
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    public ContinueTurnResult continueTurn(Long userId,
                                           Long sessionId,
                                           String originalRequestId,
                                           String newRequestId,
                                           List<Map<String, String>> history) {
        AssistantTurnService.TurnView original = turnService.findTurn(userId, sessionId, originalRequestId);
        if (!"PERSISTED".equals(original.status())) {
            throw new BizException(409, "ASSISTANT_TURN_NOT_CONTINUABLE");
        }
        Long courseId = null;
        if (sessionService != null) {
            var detail = sessionService.getSession(userId, sessionId);
            courseId = detail.courseId();
        }
        String effectiveNewRequestId = (newRequestId != null && !newRequestId.isBlank())
            ? newRequestId.trim()
            : "cont-" + UUID.randomUUID();
        String answerSoFar = original.answer() == null ? "" : original.answer();
        String tail = answerSoFar.length() > 600 ? answerSoFar.substring(answerSoFar.length() - 600) : answerSoFar;
        String continuationPrompt = "请紧接上文继续完成回答，不要重复已输出内容。\n"
            + "【原问题】" + original.question() + "\n"
            + "【已输出末尾】" + tail;

        List<AssistantReferenceResolverService.ReferenceItem> pinnedRefs = sessionService != null
            ? sessionService.getPinnedRefs(userId, sessionId)
            : List.of();
        AssistantReferenceResolverService.ResolvedContext resolvedContext = referenceResolverService != null
            ? referenceResolverService.resolve(userId, courseId, null, pinnedRefs, List.of())
            : null;
        AssistantTurnService.StartResult started = turnService.startTurn(
            userId, sessionId, courseId, effectiveNewRequestId, continuationPrompt,
            resolvedContext != null && referenceResolverService != null && !resolvedContext.normalizedRefs().isEmpty()
                ? referenceResolverService.toJson(resolvedContext.normalizedRefs()) : null,
            null,
            original.id());
        if (!started.created()) {
            return new ContinueTurnResult(
                effectiveNewRequestId,
                started.turn().id(),
                original.id(),
                turnService.replayResponse(started.turn()));
        }
        AssistantActivityService.ActivityView modelActivity = activityService.start(
            started.turn().id(), "MODEL", "Continuing truncated assistant answer");
        try {
            AiController.AssistantChatResponse baseResponse = resolvedContext != null && resolvedContext.hasContent()
                ? aiService.assistantChatWithSourcesWithoutSuggestions(
                    userId, courseId, continuationPrompt, history, sessionId, effectiveNewRequestId, resolvedContext)
                : aiService.assistantChatWithSourcesWithoutSuggestions(
                    userId, courseId, continuationPrompt, history, sessionId, effectiveNewRequestId);
            AssistantTurnService.CompletionResult completed = turnService.completeTurn(
                userId, started.turn().id(), baseResponse, baseResponse.finishReason());
            if (!completed.persisted()) {
                throw new BizException(409, "ASSISTANT_TURN_NOT_COMPLETED");
            }
            activityService.finish(modelActivity, "COMPLETED",
                modelActivity == null ? null : modelActivity.elapsedMillis(), sourceCount(baseResponse), null);
            return new ContinueTurnResult(effectiveNewRequestId, started.turn().id(), original.id(), baseResponse);
        } catch (RuntimeException ex) {
            activityService.finish(modelActivity, "FAILED",
                modelActivity == null ? null : modelActivity.elapsedMillis(), null, failureCode(ex));
            turnService.failTurn(userId, started.turn().id(), failureCode(ex));
            throw ex;
        }
    }

    private SseEmitter chatStreamInternal(Long userId,
                                          Long courseId,
                                          String message,
                                          List<Map<String, String>> history,
                                          Long sessionId,
                                          String requestId,
                                          AssistantReferenceResolverService.ReadingContext readingContext,
                                          List<AssistantReferenceResolverService.ReferenceItem> references,
                                          Long continuationOfTurnId) {
        List<AssistantReferenceResolverService.ReferenceItem> pinnedRefs = List.of();
        if (sessionService != null && sessionId != null) {
            pinnedRefs = sessionService.getPinnedRefs(userId, sessionId);
        }
        boolean hasContextInput = readingContext != null
            || (references != null && !references.isEmpty())
            || (pinnedRefs != null && !pinnedRefs.isEmpty());
        AssistantReferenceResolverService.ResolvedContext resolvedContext =
            hasContextInput && referenceResolverService != null
                ? referenceResolverService.resolve(userId, courseId, readingContext, pinnedRefs, references)
                : null;

        AssistantTurnService.StartResult started = turnService.startTurn(
            userId, sessionId, courseId, requestId, message,
            resolvedContext != null && referenceResolverService != null && !resolvedContext.normalizedRefs().isEmpty()
                ? referenceResolverService.toJson(resolvedContext.normalizedRefs()) : null,
            readingContext != null && referenceResolverService != null
                ? referenceResolverService.toJson(readingContext) : null,
            continuationOfTurnId);

        SseEmitter emitter = new SseEmitter(120_000L);
        if (!started.created()) {
            AssistantTurnService.TurnView existing = started.turn();
            if ("PERSISTED".equals(existing.status())) {
                try {
                    AiController.AssistantChatResponse replay = turnService.replayResponse(existing);
                    emitter.send(SseEmitter.event().name("done").data(
                        buildDonePayload(existing.requestId(), existing.id(), replay, existing.continuationOfTurnId())));
                    emitter.complete();
                } catch (Exception ex) {
                    emitter.completeWithError(ex);
                }
                return emitter;
            }
            return resumeStream(userId, sessionId, requestId);
        }

        AssistantStreamSessionRegistry.ActiveStreamContext streamCtx = streamRegistry.register(sessionId, requestId);
        streamCtx.addEmitter(emitter);
        AssistantTurnService.TurnView turn = started.turn();

        streamExecutor.submit(() -> {
            AssistantActivityService.ActivityView modelActivity = activityService.start(
                turn.id(), "MODEL", "Streaming grounded assistant answer");
            if (modelActivity == null) {
                streamCtx.emit("stopped", Map.of("requestId", requestId, "status", "STOPPED"));
                streamRegistry.remove(sessionId, requestId, streamCtx);
                return;
            }
            streamCtx.emit("activity", Map.of("phase", "MODEL", "summary", "Generating grounded answer"));
            AtomicInteger charsSinceFlush = new AtomicInteger(0);
            AtomicLong lastFlushMs = new AtomicLong(System.currentTimeMillis());
            try {
                AiController.AssistantChatResponse streamResponse = aiService.streamAssistantChat(
                    userId, courseId, message, history, sessionId, requestId, resolvedContext,
                    delta -> {
                        if (streamCtx.isStopRequested()) {
                            return;
                        }
                        streamCtx.appendChunk(delta);
                        streamCtx.emit("delta", Map.of("requestId", requestId, "delta", delta));
                        int pendingChars = charsSinceFlush.addAndGet(delta.length());
                        long nowMs = System.currentTimeMillis();
                        if (pendingChars >= 120 || (nowMs - lastFlushMs.get()) >= 500L) {
                            charsSinceFlush.set(0);
                            lastFlushMs.set(nowMs);
                            turnService.flushPartial(userId, turn.id(), streamCtx.currentPartial());
                        }
                    },
                    evidence -> {
                        streamCtx.setEvidence(evidence);
                        streamCtx.emit("evidence", Map.of("requestId", requestId, "evidence", evidence));
                    },
                    streamCtx::isAnswerNowRequested,
                    streamCtx::isStopRequested
                );

                if (streamCtx.isStopRequested()) {
                    turnService.stopTurn(userId, sessionId, requestId);
                    activityService.finish(modelActivity, "STOPPED", modelActivity.elapsedMillis(), null, "ASSISTANT_TURN_STOPPED");
                    streamCtx.emit("stopped", Map.of("requestId", requestId, "status", "STOPPED"));
                    return;
                }

                AssistantTurnService.CompletionResult completed = turnService.completeTurn(
                    userId, turn.id(), streamResponse, streamResponse.finishReason());
                if (!completed.persisted()) {
                    String status = completed.turn() == null ? "FAILED" : completed.turn().status();
                    activityService.finish(modelActivity, status, modelActivity.elapsedMillis(), null, failureCode(completed.turn()));
                    streamCtx.emit("stopped", Map.of("requestId", requestId, "status", status));
                    return;
                }
                activityService.finish(modelActivity, "COMPLETED", modelActivity.elapsedMillis(), sourceCount(streamResponse), null);

                List<AiController.AssistantMemoryView> suggestions = aiService.createMemorySuggestions(
                    userId, courseId, message, sessionId, requestId);
                AiController.AssistantChatResponse finalResponse = new AiController.AssistantChatResponse(
                    streamResponse.answer(), streamResponse.sources(), streamResponse.evidence(),
                    suggestions == null ? List.of() : suggestions,
                    streamResponse.finishReason(), streamResponse.truncated());
                if (!suggestions.isEmpty()) {
                    turnService.updateReplayPayload(userId, turn.id(), finalResponse);
                    activityService.record(turn.id(), "MEMORY", "Memory suggestions evaluated", 0L, null, null);
                }
                streamCtx.emit("done", buildDonePayload(requestId, turn.id(), finalResponse, continuationOfTurnId));
            } catch (RuntimeException ex) {
                String code = failureCode(ex);
                activityService.finish(modelActivity, "FAILED", modelActivity.elapsedMillis(), null, code);
                turnService.failTurn(userId, turn.id(), code);
                streamCtx.emit("error", Map.of("requestId", requestId, "code", code, "message", ex.getMessage() == null ? code : ex.getMessage()));
            } finally {
                streamRegistry.remove(sessionId, requestId, streamCtx);
            }
        });

        return emitter;
    }

    private Map<String, Object> buildDonePayload(String requestId,
                                                 Long turnId,
                                                 AiController.AssistantChatResponse response,
                                                 Long continuationOfTurnId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestId", requestId);
        payload.put("turnId", turnId);
        payload.put("continuationOfTurnId", continuationOfTurnId);
        payload.put("answer", response.answer() == null ? "" : response.answer());
        payload.put("sources", response.sources() == null ? List.of() : response.sources());
        payload.put("evidence", response.evidence() == null ? List.of() : response.evidence());
        payload.put("memorySuggestions", response.memorySuggestions() == null ? List.of() : response.memorySuggestions());
        payload.put("finishReason", response.finishReason() == null ? "stop" : response.finishReason());
        payload.put("truncated", Boolean.TRUE.equals(response.truncated()));
        return payload;
    }

    public record ContinueTurnResult(
        String requestId,
        Long turnId,
        Long continuationOfTurnId,
        AiController.AssistantChatResponse response
    ) {}

    public List<AssistantTurnService.TurnView> listTurns(Long userId, Long sessionId) {
        return turnService.listTurns(userId, sessionId);
    }

    public List<AssistantActivityService.ActivityView> listActivities(Long userId,
                                                                       Long sessionId,
                                                                       String requestId) {
        AssistantTurnService.TurnView turn = turnService.findTurn(userId, sessionId, requestId);
        return activityService.list(turn.id());
    }

    private AiController.AssistantChatResponse withSuggestions(
            AiController.AssistantChatResponse response,
            List<AiController.AssistantMemoryView> suggestions) {
        return new AiController.AssistantChatResponse(
            response.answer(), response.sources(), response.evidence(),
            suggestions == null ? List.of() : suggestions);
    }

    private int sourceCount(AiController.AssistantChatResponse response) {
        return (response == null || response.sources() == null ? 0 : response.sources().size())
            + (response == null || response.evidence() == null ? 0 : response.evidence().size());
    }

    private String failureCode(RuntimeException ex) {
        if (ex instanceof BizException biz) {
            return "AI_CHAT_BIZ_" + biz.getCode();
        }
        return "AI_CHAT_FAILED";
    }

    private String failureCode(AssistantTurnService.TurnView turn) {
        if (turn == null) {
            return "AI_CHAT_FAILED";
        }
        if ("STOPPED".equals(turn.status())) {
            return "ASSISTANT_TURN_STOPPED";
        }
        if (turn.failureCode() != null && !turn.failureCode().isBlank()) {
            return turn.failureCode();
        }
        return "ASSISTANT_TURN_NOT_COMPLETED";
    }
}
