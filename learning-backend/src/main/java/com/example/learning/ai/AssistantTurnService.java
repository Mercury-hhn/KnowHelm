package com.example.learning.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Objects;

@Service
public class AssistantTurnService {

    private static final int MAX_REQUEST_ID = 128;
    private static final int MAX_QUESTION = 8000;

    private final AssistantSessionMapper sessionMapper;
    private final AssistantTurnMapper turnMapper;
    private final AssistantSessionMessageMapper messageMapper;
    private final AssistantActivityService activityService;
    private final AssistantEvidenceSupport evidenceSupport;
    private final ObjectMapper objectMapper;

    public AssistantTurnService(AssistantSessionMapper sessionMapper,
                                AssistantTurnMapper turnMapper,
                                AssistantSessionMessageMapper messageMapper,
                                AssistantActivityService activityService,
                                AssistantEvidenceSupport evidenceSupport,
                                ObjectMapper objectMapper) {
        this.sessionMapper = sessionMapper;
        this.turnMapper = turnMapper;
        this.messageMapper = messageMapper;
        this.activityService = activityService;
        this.evidenceSupport = evidenceSupport;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public StartResult startTurn(Long userId,
                                 Long sessionId,
                                 Long courseId,
                                 String requestId,
                                 String question) {
        return startTurnInternal(userId, sessionId, courseId, requestId, question, null, null, null, null);
    }

    @Transactional
    public StartResult startTurn(Long userId,
                                 Long sessionId,
                                 Long courseId,
                                 String requestId,
                                 String question,
                                 String attachedRefsJson,
                                 String readingContextJson) {
        return startTurnInternal(userId, sessionId, courseId, requestId, question, null, attachedRefsJson, readingContextJson, null);
    }

    @Transactional
    public StartResult startTurn(Long userId,
                                 Long sessionId,
                                 Long courseId,
                                 String requestId,
                                 String question,
                                 String attachedRefsJson,
                                 String readingContextJson,
                                 Long continuationOfTurnId) {
        return startTurnInternal(userId, sessionId, courseId, requestId, question, null, attachedRefsJson, readingContextJson, continuationOfTurnId);
    }

    @Transactional
    public StartResult startStructuredTurn(Long userId, Long sessionId, Long courseId,
                                          String requestId, String question, Map<String, Object> request) {
        if (request == null || !"QUIZ".equals(request.get("capability"))
                || !Objects.equals(objectMapper.valueToTree(courseId), objectMapper.valueToTree(request.get("courseId")))) {
            throw new BizException(400, "ASSISTANT_TURN_REQUEST_INVALID");
        }
        return startTurnInternal(userId, sessionId, courseId, requestId, question, request, null, null, null);
    }

    private StartResult startTurnInternal(Long userId, Long sessionId, Long courseId,
                                         String requestId, String question, Map<String, Object> request,
                                         String attachedRefsJson, String readingContextJson,
                                         Long continuationOfTurnId) {
        AssistantSession session = loadOwnedSession(userId, sessionId);
        String normalizedRequestId = required(requestId, MAX_REQUEST_ID, "ASSISTANT_REQUEST_ID_INVALID");
        String normalizedQuestion = required(question, MAX_QUESTION, "ASSISTANT_QUESTION_INVALID");
        if (session.getCourseId() != null && courseId != null
                && !session.getCourseId().equals(courseId)) {
            throw new BizException(409, "ASSISTANT_SESSION_COURSE_MISMATCH");
        }
        if (session.getCourseId() == null && courseId != null) {
            session.setCourseId(courseId);
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.updateById(session);
        }

        AssistantTurn existing = turnMapper.findBySessionRequest(sessionId, normalizedRequestId);
        if (existing != null) {
            ensureRequestMatches(existing, normalizedQuestion, request);
            return new StartResult(toView(existing), false);
        }

        LocalDateTime now = LocalDateTime.now();
        AssistantTurn turn = new AssistantTurn();
        turn.setSessionId(sessionId);
        turn.setRequestId(normalizedRequestId);
        turn.setStatus("RUNNING");
        turn.setQuestion(normalizedQuestion);
        turn.setResultPayload(request == null ? "{}" : writeStructuredJson(Map.of("_request", request)));
        turn.setAttachedRefsJson(attachedRefsJson);
        turn.setReadingContextJson(readingContextJson);
        turn.setContinuationOfTurnId(continuationOfTurnId);
        turn.setCreatedAt(now);
        turn.setUpdatedAt(now);
        if (turnMapper.insertIfAbsent(turn) == 0) {
            AssistantTurn concurrent = turnMapper.findBySessionRequest(sessionId, normalizedRequestId);
            if (concurrent == null) {
                throw new BizException(503, "ASSISTANT_TURN_CREATE_FAILED");
            }
            ensureRequestMatches(concurrent, normalizedQuestion, request);
            return new StartResult(toView(concurrent), false);
        }
        activityService.record(turn.getId(), "REQUEST", "Assistant turn accepted", 0L, null, null);
        return new StartResult(toView(turn), true);
    }

    @Transactional
    public StartResult startTurnWithStartFallback(Long userId,
                                                  Long sessionId,
                                                  Long courseId,
                                                  String requestId,
                                                  String question) {
        return startTurnInternal(userId, sessionId, courseId, requestId, question, null, null, null, null);
    }

    @Transactional
    public CompletionResult completeTurn(Long userId,
                                         Long turnId,
                                         AiController.AssistantChatResponse response) {
        return completeTurn(userId, turnId, response, response == null ? null : response.finishReason());
    }

    @Transactional
    public CompletionResult completeTurn(Long userId,
                                         Long turnId,
                                         AiController.AssistantChatResponse response,
                                         String finishReason) {
        AssistantTurn turn = loadOwnedTurn(userId, turnId);
        ensureChatTurn(turn);
        if (!"RUNNING".equals(turn.getStatus())) {
            return new CompletionResult(toView(turn), false);
        }
        String normalizedFinishReason = trimToNull(finishReason);
        boolean truncated = "length".equalsIgnoreCase(normalizedFinishReason);
        AiController.AssistantChatResponse normalized = normalizeResponse(response, normalizedFinishReason, truncated);
        LocalDateTime now = LocalDateTime.now();
        String payload = writeJson(normalized);
        AssistantTurn update = new AssistantTurn();
        update.setId(turnId);
        update.setAnswer(normalized.answer());
        update.setFinishReason(normalizedFinishReason);
        update.setResultPayload(payload);
        update.setUpdatedAt(now);
        update.setCompletedAt(now);
        if (turnMapper.completeIfRunning(update) == 0) {
            AssistantTurn current = loadOwnedTurn(userId, turnId);
            return new CompletionResult(toView(current), false);
        }

        insertTurnMessage(turn, "user", turn.getQuestion(), 1, now, "[]");
        insertTurnMessage(turn, "assistant", normalized.answer(), 2, now,
            safeEvidenceJson(normalized.evidence()));
        AssistantSession session = loadOwnedSession(userId, turn.getSessionId());
        session.setUpdatedAt(now);
        sessionMapper.updateById(session);
        activityService.record(turnId, "PERSIST", "Assistant answer persisted", 0L,
            sourceCount(normalized), null);

        turn.setStatus("PERSISTED");
        turn.setAnswer(normalized.answer());
        turn.setPartialContent(null);
        turn.setFinishReason(normalizedFinishReason);
        turn.setResultPayload(payload);
        turn.setUpdatedAt(now);
        turn.setCompletedAt(now);
        return new CompletionResult(toView(turn), true);
    }

    @Transactional
    public boolean flushPartial(Long userId, Long turnId, String partialContent) {
        AssistantTurn turn = loadOwnedTurn(userId, turnId);
        if (!"RUNNING".equals(turn.getStatus())) {
            return false;
        }
        return turnMapper.flushPartialIfRunning(
            turnId,
            partialContent == null ? "" : partialContent,
            LocalDateTime.now()
        ) > 0;
    }

    public TurnView findLatestRunningTurn(Long userId, Long sessionId) {
        loadOwnedSession(userId, sessionId);
        AssistantTurn turn = turnMapper.findLatestRunningBySession(sessionId);
        return turn == null ? null : toView(turn);
    }

    /** Persist a typed assistant artifact while retaining the same RUNNING CAS lifecycle. */
    @Transactional
    public CompletionResult completeStructuredTurn(Long userId, Long turnId, String answer,
                                                   Map<String, Object> payload,
                                                   List<EvidenceItem> evidence) {
        AssistantTurn turn = loadOwnedTurn(userId, turnId);
        if (!"RUNNING".equals(turn.getStatus())) {
            return new CompletionResult(toView(turn), false);
        }
        var request = readPayload(turn).get("_request");
        AssistantSession session = sessionMapper.lockOwned(turn.getSessionId(), userId);
        if (session == null) throw new BizException(404, "对话不存在");
        if (request == null || !"QUIZ".equals(request.path("capability").asText())
                || !"QUIZ_DRAFT".equals(payload.get("kind"))
                || session.getCourseId() == null || request.path("courseId").asLong(-1) != session.getCourseId()
                || !Objects.equals(session.getCourseId(), payload.get("courseId"))) {
            throw new BizException(409, "ASSISTANT_TURN_REQUEST_CONFLICT");
        }
        Map<String, Object> persistedPayload = new LinkedHashMap<>(payload);
        persistedPayload.put("_request", request);
        LocalDateTime now = LocalDateTime.now();
        String normalizedAnswer = answer == null ? "" : answer;
        String serialized = writeStructuredJson(persistedPayload);
        AssistantTurn update = new AssistantTurn();
        update.setId(turnId);
        update.setAnswer(normalizedAnswer);
        update.setResultPayload(serialized);
        update.setUpdatedAt(now);
        update.setCompletedAt(now);
        if (turnMapper.completeIfRunning(update) == 0) {
            return new CompletionResult(toView(loadOwnedTurn(userId, turnId)), false);
        }
        insertTurnMessage(turn, "user", turn.getQuestion(), 1, now, "[]");
        insertTurnMessage(turn, "assistant", normalizedAnswer, 2, now, safeEvidenceJson(evidence));
        session.setUpdatedAt(now);
        sessionMapper.updateById(session);
        activityService.record(turnId, "PERSIST", "Assistant artifact persisted", 0L,
            evidence == null ? 0 : evidence.size(), null);
        turn.setStatus("PERSISTED");
        turn.setAnswer(normalizedAnswer);
        turn.setResultPayload(serialized);
        turn.setUpdatedAt(now);
        turn.setCompletedAt(now);
        return new CompletionResult(toView(turn), true);
    }

    @Transactional
    public boolean updateReplayPayload(Long userId,
                                       Long turnId,
                                       AiController.AssistantChatResponse response) {
        AssistantTurn turn = loadOwnedTurn(userId, turnId);
        ensureChatTurn(turn);
        if (!"PERSISTED".equals(turn.getStatus())) {
            return false;
        }
        return turnMapper.updateResultPayloadIfPersisted(
            turnId, writeJson(normalizeResponse(response)), LocalDateTime.now()) > 0;
    }

    @Transactional
    public AssistantTurnService.TurnView failTurn(Long userId, Long turnId, String failureCode) {
        AssistantTurn turn = loadOwnedTurn(userId, turnId);
        if ("RUNNING".equals(turn.getStatus())) {
            String normalizedFailureCode = normalizeFailureCode(failureCode);
            int failed = turnMapper.failIfRunning(
                turnId, normalizedFailureCode, LocalDateTime.now());
            if (failed > 0) {
                activityService.record(turnId, "FAILURE", "Assistant turn failed", 0L, null,
                    normalizedFailureCode);
            }
            turn = loadOwnedTurn(userId, turnId);
        }
        return toView(turn);
    }

    @Transactional
    public AssistantTurnService.TurnView stopTurn(Long userId, Long sessionId, String requestId) {
        AssistantSession session = loadOwnedSession(userId, sessionId);
        String normalizedRequestId = required(requestId, MAX_REQUEST_ID, "ASSISTANT_REQUEST_ID_INVALID");
        AssistantTurn turn = turnMapper.findBySessionRequest(session.getId(), normalizedRequestId);
        if (turn == null) {
            throw new BizException(404, "ASSISTANT_TURN_NOT_FOUND");
        }
        if ("RUNNING".equals(turn.getStatus())) {
            int stopped = turnMapper.stopIfRunning(
                turn.getId(), "ASSISTANT_TURN_STOPPED", LocalDateTime.now());
            if (stopped > 0) {
                activityService.stopRunningAndRecord(
                    turn.getId(), "Generation stopped by learner");
            }
            turn = loadOwnedTurn(userId, turn.getId());
        }
        return toView(turn);
    }

    public AiController.AssistantChatResponse replayResponse(TurnView turn) {
        if (turn == null) {
            throw new BizException(404, "ASSISTANT_TURN_NOT_FOUND");
        }
        if ("RUNNING".equals(turn.status())) {
            throw new BizException(409, "ASSISTANT_TURN_IN_PROGRESS");
        }
        if ("STOPPED".equals(turn.status())) {
            throw new BizException(409, "ASSISTANT_TURN_STOPPED");
        }
        if ("FAILED".equals(turn.status())) {
            throw new BizException(409, "ASSISTANT_TURN_FAILED");
        }
        if (!"PERSISTED".equals(turn.status())) {
            throw new BizException(409, "ASSISTANT_TURN_NOT_REPLAYABLE");
        }
        try {
            if (!StringUtils.hasText(turn.resultPayload())) {
                return new AiController.AssistantChatResponse(turn.answer(), List.of(), List.of());
            }
            return objectMapper.readValue(turn.resultPayload(), AiController.AssistantChatResponse.class);
        } catch (Exception ex) {
            throw new BizException(500, "ASSISTANT_TURN_PAYLOAD_INVALID");
        }
    }

    public List<TurnView> listTurns(Long userId, Long sessionId) {
        loadOwnedSession(userId, sessionId);
        return turnMapper.selectList(new LambdaQueryWrapper<AssistantTurn>()
                .eq(AssistantTurn::getSessionId, sessionId)
                .orderByAsc(AssistantTurn::getCreatedAt)
                .orderByAsc(AssistantTurn::getId))
            .stream()
            .map(AssistantTurnService::toView)
            .toList();
    }

    public TurnView findTurn(Long userId, Long sessionId, String requestId) {
        loadOwnedSession(userId, sessionId);
        String normalizedRequestId = required(requestId, MAX_REQUEST_ID, "ASSISTANT_REQUEST_ID_INVALID");
        AssistantTurn turn = turnMapper.findBySessionRequest(sessionId, normalizedRequestId);
        if (turn == null) {
            throw new BizException(404, "ASSISTANT_TURN_NOT_FOUND");
        }
        return toView(turn);
    }

    private AssistantSession loadOwnedSession(Long userId, Long sessionId) {
        if (sessionId == null) {
            throw new BizException(400, "ASSISTANT_SESSION_REQUIRED");
        }
        AssistantSession session = sessionMapper.selectById(sessionId);
        if (session == null || !userId.equals(session.getUserId())) {
            throw new BizException(404, "对话不存在");
        }
        return session;
    }

    private AssistantTurn loadOwnedTurn(Long userId, Long turnId) {
        if (turnId == null) {
            throw new BizException(400, "ASSISTANT_TURN_REQUIRED");
        }
        AssistantTurn turn = turnMapper.selectById(turnId);
        if (turn == null) {
            throw new BizException(404, "ASSISTANT_TURN_NOT_FOUND");
        }
        loadOwnedSession(userId, turn.getSessionId());
        return turn;
    }

    private void ensureRequestMatches(AssistantTurn turn, String question, Map<String, Object> request) {
        var payload = readPayload(turn);
        var storedRequest = payload.get("_request");
        if (!question.equals(turn.getQuestion())
                || (request == null && (storedRequest != null || payload.has("kind")))
                || (request != null && !normalizedRequest(request).equals(storedRequest))) {
            throw new BizException(409, "ASSISTANT_TURN_REQUEST_CONFLICT");
        }
    }

    private com.fasterxml.jackson.databind.JsonNode readPayload(AssistantTurn turn) {
        try {
            return objectMapper.readTree(StringUtils.hasText(turn.getResultPayload()) ? turn.getResultPayload() : "{}");
        } catch (Exception ex) {
            throw new BizException(500, "ASSISTANT_TURN_PAYLOAD_INVALID");
        }
    }

    private com.fasterxml.jackson.databind.JsonNode normalizedRequest(Map<String, Object> request) {
        try { return objectMapper.readTree(writeStructuredJson(request)); }
        catch (Exception ex) { throw new BizException(500, "ASSISTANT_TURN_PAYLOAD_SERIALIZE_FAILED"); }
    }

    private void ensureChatTurn(AssistantTurn turn) {
        var payload = readPayload(turn);
        if (payload.has("_request") || payload.has("kind")) {
            throw new BizException(409, "ASSISTANT_TURN_REQUEST_CONFLICT");
        }
    }

    private void insertTurnMessage(AssistantTurn turn,
                                   String role,
                                   String content,
                                   int ordinal,
                                   LocalDateTime createdAt,
                                   String evidence) {
        AssistantSessionMessage message = new AssistantSessionMessage();
        message.setSessionId(turn.getSessionId());
        message.setRole(role);
        message.setContent(content == null ? "" : content);
        message.setEvidence(evidence == null ? "[]" : evidence);
        message.setTurnId(turn.getId());
        message.setTurnOrdinal(ordinal);
        message.setCreatedAt(createdAt);
        messageMapper.insertTurnMessage(message);
    }

    private AiController.AssistantChatResponse normalizeResponse(
            AiController.AssistantChatResponse response) {
        return normalizeResponse(response, response == null ? null : response.finishReason(),
            response != null && Boolean.TRUE.equals(response.truncated()));
    }

    private AiController.AssistantChatResponse normalizeResponse(
            AiController.AssistantChatResponse response,
            String finishReason,
            boolean truncated) {
        if (response == null) {
            return new AiController.AssistantChatResponse("", List.of(), List.of(), List.of(), finishReason, truncated);
        }
        String effectiveFinish = finishReason != null ? finishReason : response.finishReason();
        boolean effectiveTruncated = truncated || Boolean.TRUE.equals(response.truncated())
            || "length".equalsIgnoreCase(effectiveFinish);
        return new AiController.AssistantChatResponse(
            response.answer() == null ? "" : response.answer(),
            response.sources() == null ? List.of() : response.sources(),
            response.evidence() == null ? List.of() : response.evidence(),
            response.memorySuggestions() == null ? List.of() : response.memorySuggestions(),
            effectiveFinish,
            effectiveTruncated);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String safeEvidenceJson(List<EvidenceItem> evidence) {
        String json = evidenceSupport.toJson(evidence);
        return StringUtils.hasText(json) ? json : "[]";
    }

    private int sourceCount(AiController.AssistantChatResponse response) {
        return (response.sources() == null ? 0 : response.sources().size())
            + (response.evidence() == null ? 0 : response.evidence().size());
    }

    private String writeJson(AiController.AssistantChatResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (Exception ex) {
            throw new BizException(500, "ASSISTANT_TURN_PAYLOAD_SERIALIZE_FAILED");
        }
    }

    private String writeStructuredJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload == null ? Map.of() : payload);
        } catch (Exception ex) {
            throw new BizException(500, "ASSISTANT_TURN_PAYLOAD_SERIALIZE_FAILED");
        }
    }

    private String required(String value, int maxLength, String code) {
        if (!StringUtils.hasText(value)) {
            throw new BizException(400, code);
        }
        String normalized = value.trim();
        if (normalized.length() > maxLength) {
            throw new BizException(400, code);
        }
        return normalized;
    }

    private String normalizeFailureCode(String value) {
        String normalized = StringUtils.hasText(value) ? value.trim() : "ASSISTANT_TURN_FAILED";
        return normalized.length() > 80 ? normalized.substring(0, 80) : normalized;
    }

    private static TurnView toView(AssistantTurn turn) {
        return new TurnView(
            turn.getId(), turn.getSessionId(), turn.getRequestId(), turn.getStatus(),
            turn.getQuestion(), turn.getAnswer(), turn.getFailureCode(), turn.getResultPayload(),
            turn.getCreatedAt(), turn.getUpdatedAt(), turn.getCompletedAt(),
            turn.getPartialContent(), turn.getFinishReason(), turn.getContinuationOfTurnId(),
            turn.getLastFlushedAt());
    }

    public record StartResult(TurnView turn, boolean created) {}

    public record CompletionResult(TurnView turn, boolean persisted) {}

    public record TurnView(Long id,
                           Long sessionId,
                           String requestId,
                           String status,
                           String question,
                           String answer,
                           String failureCode,
                           String resultPayload,
                           LocalDateTime createdAt,
                           LocalDateTime updatedAt,
                           LocalDateTime completedAt,
                           String partialContent,
                           String finishReason,
                           Long continuationOfTurnId,
                           LocalDateTime lastFlushedAt) {
        public TurnView(Long id,
                        Long sessionId,
                        String requestId,
                        String status,
                        String question,
                        String answer,
                        String failureCode,
                        String resultPayload,
                        LocalDateTime createdAt,
                        LocalDateTime updatedAt,
                        LocalDateTime completedAt) {
            this(id, sessionId, requestId, status, question, answer, failureCode, resultPayload,
                createdAt, updatedAt, completedAt, null, null, null, null);
        }
    }
}
