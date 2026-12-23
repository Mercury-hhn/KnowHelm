package com.example.learning.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.service.LearnService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AssistantSavedAssetService {

    private static final Set<String> KINDS = Set.of("NOTEBOOK", "QUESTION_BANK_DRAFT");
    private static final Set<String> NOTEBOOK_CAPABILITIES = Set.of("CHAT", "RESEARCH");
    private static final Set<String> QUESTION_BANK_CAPABILITIES = Set.of("QUIZ", "SOLVE");

    private final AssistantSavedAssetMapper assetMapper;
    private final AssistantSessionMapper sessionMapper;
    private final AssistantTurnMapper turnMapper;
    private final AssistantActivityService activities;
    private final LearnService learnService;
    private final CourseMapper courseMapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate saveTransaction;

    public AssistantSavedAssetService(AssistantSavedAssetMapper assetMapper,
                                      AssistantSessionMapper sessionMapper,
                                      AssistantTurnMapper turnMapper,
                                      AssistantActivityService activities,
                                      LearnService learnService,
                                      CourseMapper courseMapper,
                                      ObjectMapper objectMapper,
                                      PlatformTransactionManager transactionManager) {
        this.assetMapper = assetMapper;
        this.sessionMapper = sessionMapper;
        this.turnMapper = turnMapper;
        this.activities = activities;
        this.learnService = learnService;
        this.courseMapper = courseMapper;
        this.objectMapper = objectMapper;
        this.saveTransaction = new TransactionTemplate(transactionManager);
    }

    public SavedAssetView save(Long userId, Long sessionId, String idempotencyKey, SaveCommand command) {
        String safeKey = required(idempotencyKey, 160, "ASSISTANT_IDEMPOTENCY_KEY_REQUIRED");
        SaveCommand input = command == null ? null : command.normalized();
        if (input == null) {
            throw new BizException(400, "ASSISTANT_SAVED_ASSET_REQUEST_INVALID");
        }

        AssistantSavedAsset replay = assetMapper.findByIdempotencyKey(userId, safeKey);
        if (replay != null) {
            ensureHash(replay.getRequestHash(), requestHash(sessionId, input));
            return toView(replay);
        }

        AssistantSession session = loadOwnedSession(userId, sessionId);
        validateCourseAccess(userId, session.getCourseId());
        AssistantTurn turn = loadSourceTurn(session.getId(), input.sourceTurnId());

        activities.record(turn.getId(), "PERSIST_STARTED", "Saving assistant asset", 0L, null, null);
        try {
            return saveTransaction.execute(status -> saveLocked(userId, sessionId, safeKey, input));
        } catch (RuntimeException error) {
            recordFailure(turn.getId(), error);
            throw error;
        }
    }

    private SavedAssetView saveLocked(Long userId, Long sessionId, String safeKey, SaveCommand input) {
        // Serialize with session deletion before writing a retained source snapshot.
        AssistantSession session = sessionMapper.lockOwned(sessionId, userId);
        if (session == null) throw new BizException(404, "对话不存在");
        if (session.getCourseId() == null) throw new BizException(409, "ASSISTANT_SESSION_COURSE_REQUIRED");
        validateCourseAccess(userId, session.getCourseId());
        AssistantTurn turn = loadSourceTurn(sessionId, input.sourceTurnId());
        AssistantSavedAsset replay = assetMapper.findByIdempotencyKey(userId, safeKey);
        if (replay != null) {
            ensureHash(replay.getRequestHash(), requestHash(sessionId, input));
            return toView(replay);
        }
        if (!"PERSISTED".equals(turn.getStatus())) {
            throw new BizException(409, "ASSISTANT_SAVED_ASSET_SOURCE_NOT_PERSISTED");
        }
        DerivedAsset derived = derive(input, session, turn);
        String requestHash = requestHash(sessionId, input);
        String duplicateHash = duplicateHash(session, turn, input, derived);
        AssistantSavedAsset duplicate = assetMapper.findByDuplicateHash(userId, duplicateHash);
        if (duplicate != null) {
            activities.record(turn.getId(), "PERSIST_COMPLETED", "Assistant asset already saved", 0L, 1, null);
            return toView(duplicate);
        }

        AssistantSavedAsset asset = newAsset(userId, session, turn, input, derived, safeKey, requestHash, duplicateHash);
        if (assetMapper.insertJsonb(asset) != 1) {
            replay = assetMapper.findByIdempotencyKey(userId, safeKey);
            if (replay != null) {
                ensureHash(replay.getRequestHash(), requestHash);
                activities.record(turn.getId(), "PERSIST_COMPLETED", "Assistant asset replayed", 0L, 1, null);
                return toView(replay);
            }
            duplicate = assetMapper.findByDuplicateHash(userId, duplicateHash);
            if (duplicate != null) {
                activities.record(turn.getId(), "PERSIST_COMPLETED", "Assistant asset already saved", 0L, 1, null);
                return toView(duplicate);
            }
            throw new BizException(409, "ASSISTANT_SAVED_ASSET_INSERT_CONFLICT");
        }
        AssistantSavedAsset saved = assetMapper.findByIdempotencyKey(userId, safeKey);
        activities.record(turn.getId(), "PERSIST_COMPLETED", "Assistant asset saved", 0L, 1, null);
        return toView(saved == null ? asset : saved);
    }

    public List<SavedAssetView> list(Long userId, Long courseId, String kind) {
        validateCourseAccess(userId, courseId);
        String normalizedKind = StringUtils.hasText(kind) ? normalizeKind(kind) : null;
        LambdaQueryWrapper<AssistantSavedAsset> scope = new LambdaQueryWrapper<AssistantSavedAsset>()
            .eq(AssistantSavedAsset::getUserId, userId)
            .isNull(AssistantSavedAsset::getDeletedAt)
            .eq(courseId != null, AssistantSavedAsset::getCourseId, courseId)
            .eq(normalizedKind != null, AssistantSavedAsset::getKind, normalizedKind)
            .orderByDesc(AssistantSavedAsset::getCreatedAt)
            .orderByDesc(AssistantSavedAsset::getId);
        return assetMapper.selectList(scope).stream().map(this::toView).toList();
    }

    public List<SavedAssetView> listTrash(Long userId) {
        LambdaQueryWrapper<AssistantSavedAsset> scope = new LambdaQueryWrapper<AssistantSavedAsset>()
            .eq(AssistantSavedAsset::getUserId, userId)
            .isNotNull(AssistantSavedAsset::getDeletedAt)
            .orderByDesc(AssistantSavedAsset::getDeletedAt)
            .orderByDesc(AssistantSavedAsset::getId);
        return assetMapper.selectList(scope).stream().map(this::toView).toList();
    }

    public void softDelete(Long userId, Long assetId) {
        AssistantSavedAsset asset = loadOwnedAsset(userId, assetId, false);
        LocalDateTime now = LocalDateTime.now();
        asset.setDeletedAt(now);
        asset.setUpdatedAt(now);
        assetMapper.updateById(asset);
    }

    public SavedAssetView restore(Long userId, Long assetId) {
        AssistantSavedAsset asset = loadOwnedAsset(userId, assetId, true);
        asset.setDeletedAt(null);
        asset.setUpdatedAt(LocalDateTime.now());
        assetMapper.updateById(asset);
        return toView(asset);
    }

    public void permanentlyDelete(Long userId, Long assetId) {
        AssistantSavedAsset asset = loadOwnedAsset(userId, assetId, true);
        assetMapper.deleteById(asset.getId());
    }

    private AssistantSavedAsset loadOwnedAsset(Long userId, Long assetId, boolean includeTrashed) {
        AssistantSavedAsset asset = assetMapper.selectById(assetId);
        if (asset == null || !userId.equals(asset.getUserId())) {
            throw new BizException(404, "资产不存在");
        }
        if (!includeTrashed && asset.getDeletedAt() != null) {
            throw new BizException(404, "资产不存在");
        }
        return asset;
    }

    private AssistantSavedAsset newAsset(Long userId, AssistantSession session, AssistantTurn turn,
                                         SaveCommand input, DerivedAsset derived, String safeKey,
                                         String requestHash, String duplicateHash) {
        LocalDateTime now = LocalDateTime.now();
        AssistantSavedAsset asset = new AssistantSavedAsset();
        asset.setUserId(userId);
        asset.setCourseId(session.getCourseId());
        asset.setSourceSessionId(session.getId());
        asset.setSourceTurnId(turn.getId());
        asset.setSourceRequestId(turn.getRequestId());
        asset.setSourceCapability(derived.capability());
        asset.setKind(input.kind());
        asset.setStatus(derived.status());
        asset.setTitle(input.title());
        asset.setSelectedText(derived.selectedText());
        asset.setSourceDeleted(false);
        asset.setSourceDeletedAt(null);
        asset.setCreatorUserId(userId);
        asset.setIdempotencyKey(safeKey);
        asset.setRequestHash(requestHash);
        asset.setDuplicateHash(duplicateHash);
        asset.setSourcePayload(json(derived.sourcePayload()));
        asset.setCitations(json(derived.citations()));
        asset.setPayload(json(derived.payload()));
        asset.setCreatedAt(now);
        asset.setUpdatedAt(now);
        return asset;
    }

    private DerivedAsset derive(SaveCommand input, AssistantSession session, AssistantTurn turn) {
        Map<String, Object> source = readMap(turn.getResultPayload());
        String capability = deriveCapability(source);
        if ("NOTEBOOK".equals(input.kind())) {
            if (!NOTEBOOK_CAPABILITIES.contains(capability)) {
                throw new BizException(409, "ASSISTANT_NOTEBOOK_SOURCE_UNTRUSTED");
            }
            String sourceText = "RESEARCH".equals(capability) ? text(source.get("conclusion")) : turn.getAnswer();
            if (!StringUtils.hasText(sourceText)) {
                throw new BizException(409, "ASSISTANT_NOTEBOOK_SOURCE_UNTRUSTED");
            }
            String selected = required(input.selectedText(), 24_000, "ASSISTANT_NOTEBOOK_SELECTION_INVALID");
            if (!sourceText.contains(selected)) {
                throw new BizException(409, "ASSISTANT_NOTEBOOK_SELECTION_NOT_SOURCE_SUBSTRING");
            }
            List<Map<String, Object>> citations = citations(source);
            Map<String, Object> sourcePayload = ordered(
                "answer", turn.getAnswer(),
                "resultPayload", source,
                "requestId", turn.getRequestId(),
                "courseId", session.getCourseId());
            Map<String, Object> payload = ordered(
                "kind", "NOTEBOOK",
                "status", "SAVED",
                "title", input.title(),
                "content", selected);
            return new DerivedAsset(capability, "SAVED", selected, sourcePayload, citations, payload);
        }
        if (!QUESTION_BANK_CAPABILITIES.contains(capability)) {
            throw new BizException(409, "ASSISTANT_QUESTION_BANK_SOURCE_UNTRUSTED");
        }
        requireArtifactCourse(source, session.getCourseId());
        Map<String, Object> draft = questionBankDraft(capability, source);
        if (draft.isEmpty()) {
            throw new BizException(409, "ASSISTANT_QUESTION_BANK_SOURCE_UNTRUSTED");
        }
        Map<String, Object> payload = ordered(
            "kind", "QUESTION_BANK_DRAFT",
            "status", "DRAFT",
            "title", input.title(),
            "sourceKind", text(source.get("kind")),
            "draft", draft);
        return new DerivedAsset(capability, "DRAFT", null, source, evidence(source), payload);
    }

    private String deriveCapability(Map<String, Object> source) {
        String kind = text(source.get("kind"));
        if ("RESEARCH_REPORT".equals(kind)) return "RESEARCH";
        if ("QUIZ_DRAFT".equals(kind)) return "QUIZ";
        if ("SOLVE_DRAFT".equals(kind)) return "SOLVE";
        return "CHAT";
    }

    private Map<String, Object> questionBankDraft(String capability, Map<String, Object> source) {
        if ("QUIZ".equals(capability)) {
            List<Map<String, Object>> evidence = evidence(source);
            Object rawQuestions = source.get("questions");
            if (!(rawQuestions instanceof List<?> questions) || questions.isEmpty()) return Map.of();
            List<Map<String, Object>> drafts = questions.stream()
                .map(item -> quizQuestionDraft(item, evidence))
                .toList();
            if (drafts.stream().anyMatch(Map::isEmpty)) return Map.of();
            return ordered("questions", drafts, "evidence", evidence);
        }
        if ("SOLVE".equals(capability)) {
            List<Map<String, Object>> evidence = evidence(source);
            Map<String, Object> wrong = mapValue(source.get("wrongQuestionDraft"));
            List<String> citationIds = stringList(source.get("citationIds"));
            if (wrong.isEmpty() || citationIds.isEmpty() || !citationsCovered(citationIds, evidence)) {
                return Map.of();
            }
            String question = text(wrong.get("question"));
            String answer = text(wrong.get("answer"));
            String explanation = text(wrong.get("explanation"));
            if (!StringUtils.hasText(question) || !StringUtils.hasText(answer)
                || !StringUtils.hasText(explanation)) {
                return Map.of();
            }
            return ordered("questions", List.of(ordered(
                "type", "text",
                "stem", question,
                "answer", answer,
                "explanation", explanation,
                "citationIds", citationIds,
                "sourceFinalAnswer", text(source.get("finalAnswer")))),
                "evidence", evidence);
        }
        return Map.of();
    }

    private Map<String, Object> quizQuestionDraft(Object raw, List<Map<String, Object>> evidence) {
        Map<String, Object> question = mapValue(raw);
        String stem = text(question.get("stem"));
        String answer = text(question.get("answer"));
        String explanation = text(question.get("explanation"));
        List<String> citationIds = stringList(question.get("citationIds"));
        if (!StringUtils.hasText(stem) || !StringUtils.hasText(answer)
            || !StringUtils.hasText(explanation) || citationIds.isEmpty()
            || !citationsCovered(citationIds, evidence)) {
            return Map.of();
        }
        return ordered(
            "type", text(question.get("type")),
            "stem", stem,
            "options", question.get("options") instanceof List<?> options ? options : List.of(),
            "answer", answer,
            "explanation", explanation,
            "citationIds", citationIds);
    }

    private List<Map<String, Object>> evidence(Map<String, Object> source) {
        Object raw = source.get("evidence");
        if (!(raw instanceof List<?> values) || values.isEmpty()) return List.of();
        List<Map<String, Object>> result = values.stream()
            .map(this::mapValue)
            .filter(item -> StringUtils.hasText(text(item.get("evidenceId")))
                && (StringUtils.hasText(text(item.get("snippet")))
                    || StringUtils.hasText(text(item.get("sourceTitle")))
                    || StringUtils.hasText(text(item.get("title")))))
            .toList();
        return result.size() == values.size() ? result : List.of();
    }

    private List<Map<String, Object>> citations(Map<String, Object> source) {
        Object raw = source.get("evidence");
        if (raw instanceof List<?>) {
            return evidence(source);
        }
        raw = source.get("sources");
        if (!(raw instanceof List<?> values)) {
            return List.of();
        }
        return values.stream().map(this::mapValue).filter(item -> !item.isEmpty()).toList();
    }

    private boolean citationsCovered(List<String> citationIds, List<Map<String, Object>> evidence) {
        Set<String> ids = evidence.stream()
            .map(item -> text(item.get("evidenceId")))
            .filter(StringUtils::hasText)
            .collect(Collectors.toSet());
        return !ids.isEmpty() && ids.containsAll(citationIds);
    }

    private AssistantSession loadOwnedSession(Long userId, Long sessionId) {
        if (sessionId == null) {
            throw new BizException(400, "ASSISTANT_SESSION_REQUIRED");
        }
        AssistantSession session = sessionMapper.selectById(sessionId);
        if (session == null || !userId.equals(session.getUserId())) {
            throw new BizException(404, "对话不存在");
        }
        if (session.getCourseId() == null) {
            throw new BizException(409, "ASSISTANT_SESSION_COURSE_REQUIRED");
        }
        return session;
    }

    private AssistantTurn loadSourceTurn(Long sessionId, Long sourceTurnId) {
        if (sourceTurnId == null) {
            throw new BizException(400, "ASSISTANT_TURN_REQUIRED");
        }
        AssistantTurn turn = turnMapper.selectById(sourceTurnId);
        if (turn == null || !sessionId.equals(turn.getSessionId())) {
            throw new BizException(404, "ASSISTANT_TURN_NOT_FOUND");
        }
        return turn;
    }

    private void validateCourseAccess(Long userId, Long courseId) {
        if (courseId == null) {
            return;
        }
        if (courseMapper.selectById(courseId) == null) {
            throw new BizException(404, "课程不存在");
        }
        if (!learnService.enrolled(userId, courseId)) {
            throw new BizException(403, "未报名该课程");
        }
    }

    private void requireArtifactCourse(Map<String, Object> source, Long courseId) {
        Long sourceCourseId = longValue(source.get("courseId"));
        if (!courseId.equals(sourceCourseId)) {
            throw new BizException(409, "ASSISTANT_SAVED_ASSET_SOURCE_SCOPE_MISMATCH");
        }
    }

    private void recordFailure(Long turnId, RuntimeException original) {
        try {
            activities.record(turnId, "PERSIST_FAILED", "Assistant asset save failed", 0L, null, "PERSIST_FAILED");
        } catch (RuntimeException activityFailure) {
            original.addSuppressed(activityFailure);
        }
    }

    private String requestHash(Long sessionId, SaveCommand input) {
        return hash(json(ordered(
            "sessionId", sessionId,
            "sourceTurnId", input.sourceTurnId(),
            "kind", input.kind(),
            "title", input.title(),
            "selectedText", input.selectedText() == null ? "" : input.selectedText())));
    }

    private String duplicateHash(AssistantSession session, AssistantTurn turn, SaveCommand input, DerivedAsset derived) {
        return hash(json(ordered(
            "courseId", session.getCourseId(),
            "sourceTurnId", turn.getId(),
            "kind", input.kind(),
            "selectedText", derived.selectedText() == null ? "" : derived.selectedText(),
            "draft", duplicateDraft(derived.payload()))));
    }

    private Object duplicateDraft(Map<String, Object> payload) {
        Object draft = payload.get("draft");
        return draft == null ? payload.get("content") : draft;
    }

    private void ensureHash(String stored, String current) {
        if (!current.equals(stored)) {
            throw new BizException(409, "ASSISTANT_IDEMPOTENCY_PAYLOAD_MISMATCH");
        }
    }

    private String normalizeKind(String value) {
        String normalized = required(value, 32, "ASSISTANT_SAVED_ASSET_KIND_INVALID")
            .toUpperCase(Locale.ROOT);
        if (!KINDS.contains(normalized)) {
            throw new BizException(400, "ASSISTANT_SAVED_ASSET_KIND_INVALID");
        }
        return normalized;
    }

    private String required(String value, int maxLength, String code) {
        if (!StringUtils.hasText(value)) throw new BizException(400, code);
        String normalized = value.trim();
        if (normalized.length() > maxLength) throw new BizException(400, code);
        return normalized;
    }

    private Long longValue(Object raw) {
        if (raw instanceof Number number) return number.longValue();
        if (raw == null) return null;
        try {
            return Long.valueOf(raw.toString());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String text(Object raw) {
        return raw instanceof String text ? text.trim() : raw == null ? null : raw.toString().trim();
    }

    private Map<String, Object> mapValue(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) return Map.of();
        LinkedHashMap<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }

    private List<String> stringList(Object raw) {
        if (!(raw instanceof List<?> values)) return List.of();
        return values.stream().map(this::text).filter(StringUtils::hasText).distinct().toList();
    }

    private Map<String, Object> ordered(Object... pairs) {
        LinkedHashMap<String, Object> values = new LinkedHashMap<>();
        for (int index = 0; index + 1 < pairs.length; index += 2) {
            values.put(String.valueOf(pairs[index]), pairs[index + 1]);
        }
        return values;
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value == null ? Map.of() : value);
        } catch (Exception error) {
            throw new BizException(500, "ASSISTANT_SAVED_ASSET_SERIALIZATION_FAILED");
        }
    }

    private Map<String, Object> readMap(String raw) {
        if (!StringUtils.hasText(raw)) return Map.of();
        try {
            return objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {});
        } catch (Exception error) {
            throw new BizException(500, "ASSISTANT_SAVED_ASSET_SOURCE_PAYLOAD_INVALID");
        }
    }

    private List<Map<String, Object>> readList(String raw) {
        if (!StringUtils.hasText(raw)) return List.of();
        try {
            return objectMapper.readValue(raw, new TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception error) {
            return List.of();
        }
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte item : bytes) builder.append(String.format("%02x", item));
            return builder.toString();
        } catch (Exception error) {
            throw new BizException(500, "ASSISTANT_SAVED_ASSET_HASH_FAILED");
        }
    }

    private SavedAssetView toView(AssistantSavedAsset asset) {
        return new SavedAssetView(
            asset.getId(),
            asset.getCourseId(),
            asset.getSourceSessionId(),
            asset.getSourceTurnId(),
            asset.getSourceRequestId(),
            asset.getSourceCapability(),
            asset.getKind(),
            asset.getStatus(),
            asset.getTitle(),
            asset.getSelectedText(),
            Boolean.TRUE.equals(asset.getSourceDeleted()),
            asset.getSourceDeletedAt(),
            Boolean.TRUE.equals(asset.getSourceDeleted()) ? "DELETED" : "ACTIVE",
            asset.getCreatorUserId(),
            readMap(asset.getSourcePayload()),
            readList(asset.getCitations()),
            readMap(asset.getPayload()),
            asset.getCreatedAt(),
            asset.getUpdatedAt());
    }

    public record SaveCommand(Long sourceTurnId, String kind, String title, String selectedText) {
        SaveCommand normalized() {
            if (sourceTurnId == null || sourceTurnId < 1L) {
                throw new BizException(400, "ASSISTANT_SAVED_ASSET_REQUEST_INVALID");
            }
            String safeKind = kind == null ? null : kind.trim().toUpperCase(Locale.ROOT);
            if (!KINDS.contains(safeKind)) {
                throw new BizException(400, "ASSISTANT_SAVED_ASSET_KIND_INVALID");
            }
            String safeTitle = StringUtils.hasText(title) ? title.trim() : defaultTitle(safeKind);
            if (safeTitle.length() > 120) safeTitle = safeTitle.substring(0, 120);
            String safeSelection = StringUtils.hasText(selectedText) ? selectedText.trim() : null;
            return new SaveCommand(sourceTurnId, safeKind, safeTitle, safeSelection);
        }

        private String defaultTitle(String kind) {
            return "NOTEBOOK".equals(kind) ? "Saved note" : "Question bank draft";
        }
    }

    private record DerivedAsset(String capability, String status, String selectedText,
                                Map<String, Object> sourcePayload,
                                List<Map<String, Object>> citations,
                                Map<String, Object> payload) {
    }

    public record SavedAssetView(
        Long id,
        Long courseId,
        Long sourceSessionId,
        Long sourceTurnId,
        String sourceRequestId,
        String sourceCapability,
        String kind,
        String status,
        String title,
        String selectedText,
        boolean sourceDeleted,
        LocalDateTime sourceDeletedAt,
        String sourceStatus,
        Long creatorUserId,
        Map<String, Object> sourcePayload,
        List<Map<String, Object>> citations,
        Map<String, Object> payload,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
    ) {
    }
}
