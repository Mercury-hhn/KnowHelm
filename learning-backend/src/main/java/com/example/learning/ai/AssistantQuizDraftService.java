package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.service.LearnService;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** Produces a student-owned, evidence-bound quiz draft turn. */
@Service
public class AssistantQuizDraftService {
    private static final int MAX_TOPIC = 500;
    private static final int MAX_COUNT = 5;

    private final AiModelInvoker invoker;
    private final EvidenceChainService evidenceChain;
    private final AssistantTurnService turns;
    private final AssistantActivityService activities;
    private final ObjectMapper mapper;
    private final SectionMapper sections;
    private final LearnService learning;
    private final AssistantFeatureRegistry features;

    public AssistantQuizDraftService(AiModelInvoker invoker,
                                     EvidenceChainService evidenceChain,
                                     AssistantTurnService turns,
                                     AssistantActivityService activities,
                                     ObjectMapper mapper, SectionMapper sections,
                                     LearnService learning, AssistantFeatureRegistry features) {
        this.invoker = invoker;
        this.evidenceChain = evidenceChain;
        this.turns = turns;
        this.activities = activities;
        this.mapper = mapper;
        this.sections = sections;
        this.learning = learning;
        this.features = features;
    }

    public DraftResult generate(Long userId, Request request) {
        if (request == null) throw new BizException(400, "ASSISTANT_QUIZ_DRAFT_REQUEST_INVALID");
        String requestId = required(request.requestId(), 128, "ASSISTANT_REQUEST_ID_INVALID");
        String topic = required(request.topic(), MAX_TOPIC, "ASSISTANT_QUIZ_DRAFT_TOPIC_INVALID");
        int count = request.count() == null ? 3 : request.count();
        if (count < 1 || count > MAX_COUNT) throw new BizException(400, "ASSISTANT_QUIZ_DRAFT_COUNT_INVALID");
        Long courseId = request.courseId();
        if (courseId == null || courseId < 1) throw new BizException(400, "ASSISTANT_QUIZ_DRAFT_COURSE_REQUIRED");
        String type = normalizeType(request.type());
        String difficulty = normalizeDifficulty(request.difficulty());
        validateAccess(userId, courseId, request.sectionId());
        Map<String, Object> fingerprint = ordered("capability", "QUIZ", "courseId", courseId,
            "sectionId", request.sectionId(), "topic", topic, "count", count, "type", type, "difficulty", difficulty);
        AssistantTurnService.StartResult started = turns.startStructuredTurn(
            userId, request.sessionId(), courseId, requestId, topic, fingerprint);
        if (!started.created()) {
            if (!"PERSISTED".equals(started.turn().status())) {
                throw new BizException(409, "ASSISTANT_QUIZ_DRAFT_TURN_NOT_REPLAYABLE");
            }
            return replay(started.turn());
        }

        AssistantActivityService.ActivityView activity = activities.start(
            started.turn().id(), "MODEL", "Generating evidence-bound quiz draft");
        if (activity == null) throw new BizException(409, "ASSISTANT_TURN_STOPPED");
        try {
            List<EvidenceItem> rawEvidence = evidenceChain.collectCourseEvidence(
                courseId, userId, topic);
            List<Map<String, Object>> evidence = normalizeEvidence(rawEvidence, courseId, request.sectionId());
            if (evidence.isEmpty()) throw new BizException(409, "ASSISTANT_QUIZ_DRAFT_EVIDENCE_REQUIRED");
            String raw = invoke(topic, count, type, difficulty, evidence);
            List<Map<String, Object>> questions = validateQuestions(raw, count, type, evidence);
            validateAccess(userId, courseId, request.sectionId());
            List<EvidenceItem> evidenceItems = evidence.stream()
                .map(item -> mapper.convertValue(item, EvidenceItem.class)).toList();
            Map<String, Object> payload = ordered(
                "kind", "QUIZ_DRAFT", "courseId", courseId,
                "sectionId", request.sectionId(), "topic", topic,
                "count", count, "type", type, "difficulty", difficulty,
                "questions", questions, "evidence", evidence);
            String answer = "已生成 " + questions.size() + " 道题目草稿，请核对引用后保存。";
            AssistantTurnService.CompletionResult completed = turns.completeStructuredTurn(
                userId, started.turn().id(), answer, payload, evidenceItems);
            if (!completed.persisted()) throw new BizException(409, "ASSISTANT_QUIZ_DRAFT_TURN_NOT_COMPLETED");
            activities.finish(activity, "COMPLETED", activity == null ? 0L : activity.elapsedMillis(), evidence.size(), null);
            return new DraftResult("QUIZ_DRAFT", started.turn().id(), started.turn().requestId(), "PERSISTED",
                courseId, request.sectionId(), answer, questions, evidence);
        } catch (RuntimeException ex) {
            try {
                activities.finish(activity, "FAILED", activity == null ? 0L : activity.elapsedMillis(), null, failure(ex));
                turns.failTurn(userId, started.turn().id(), failure(ex));
            } catch (RuntimeException ignored) {
                // Keep original cause if the session/turn was concurrently deleted
            }
            throw ex;
        }
    }

    private DraftResult replay(AssistantTurnService.TurnView turn) {
        try {
            Map<String, Object> payload = mapper.readValue(turn.resultPayload(), new TypeReference<>() {});
            if (!"QUIZ_DRAFT".equals(payload.get("kind"))) throw new IllegalStateException("Wrong artifact kind");
            return new DraftResult("QUIZ_DRAFT", turn.id(), turn.requestId(), turn.status(),
                longValue(payload.get("courseId")), longValue(payload.get("sectionId")),
                turn.answer(), list(payload.get("questions")), list(payload.get("evidence")));
        } catch (Exception ex) {
            throw new BizException(500, "ASSISTANT_QUIZ_DRAFT_PAYLOAD_INVALID");
        }
    }

    private String invoke(String topic, int count, String type, String difficulty,
                          List<Map<String, Object>> evidence) {
        invoker.ensureCapability("AI 题库草稿生成");
        if (invoker.getChatModel() == null) throw new BizException(503, "AI 题库草稿模型不可用");
        String evidenceJson;
        try { evidenceJson = mapper.writeValueAsString(evidence); }
        catch (Exception ex) { throw new BizException(500, "ASSISTANT_QUIZ_DRAFT_EVIDENCE_SERIALIZE_FAILED"); }
        String prompt = "仅依据以下证据生成 JSON 对象 {questions:[{type,stem,options,answer,explanation,citationIds}]}，不输出额外字段或Markdown。"
            + "每个文本字段必须为字符串。choice的options为2至6个带A. B.等顺序标签的不同选项，answer为对应单个大写字母；text的options为空数组。"
            + "不要添加证据之外的事实；每题 citationIds 必须引用 evidenceId。题数=" + count
            + "，题型=" + type + "，难度=" + difficulty + "，主题=" + topic + "。证据=" + evidenceJson;
        return invoker.callWithTimeout("assistant-quiz-draft", () -> invoker.getChatModel()
            .call(new Prompt(List.of(new SystemMessage("你是严格的教学题库生成器，只返回合法 JSON。"), new UserMessage(prompt))))
            .getResult().getOutput().getText());
    }

    private List<Map<String, Object>> validateQuestions(String raw, int count, String type,
                                                         List<Map<String, Object>> evidence) {
        if (!StringUtils.hasText(raw) || raw.length() > 64_000) throw invalidOutput();
        JsonNode root;
        try (JsonParser parser = mapper.getFactory().createParser(raw)) {
            parser.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
            root = mapper.readTree(parser);
            if (parser.nextToken() != null) throw invalidOutput();
        } catch (Exception ex) { throw invalidOutput(); }
        if (root == null || !root.isObject() || root.size() != 1 || !root.path("questions").isArray()
                || root.path("questions").size() != count) throw invalidOutput();
        java.util.Set<String> ids = evidence.stream().map(item -> String.valueOf(item.get("evidenceId"))).collect(java.util.stream.Collectors.toSet());
        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> stems = new HashSet<>();
        for (JsonNode item : root.path("questions")) {
            Set<String> fields = new HashSet<>(); item.fieldNames().forEachRemaining(fields::add);
            if (!fields.equals(Set.of("type", "stem", "options", "answer", "explanation", "citationIds"))) throw invalidOutput();
            String stem = outputText(item.get("stem"), 3000);
            String answer = outputText(item.get("answer"), 3000);
            String explanation = outputText(item.get("explanation"), 6000);
            String actualType = outputText(item.get("type"), 10);
            List<String> citations = outputStrings(item.get("citationIds"), 20, 80);
            List<String> options = outputStrings(item.get("options"), 6, 1000);
            if (!type.equals(actualType) || !stems.add(stem) || citations.isEmpty() || !ids.containsAll(citations)) throw invalidOutput();
            if ("choice".equals(type)) {
                if (options.size() < 2 || answer.length() != 1 || answer.charAt(0) < 'A'
                        || answer.charAt(0) >= 'A' + options.size()) throw invalidOutput();
                for (int i = 0; i < options.size(); i++) {
                    if (!options.get(i).matches("^" + (char) ('A' + i) + "[.、)]\\s*\\S.*")) throw invalidOutput();
                }
            } else if (!options.isEmpty()) throw invalidOutput();
            result.add(ordered("type", actualType, "stem", stem, "options", options,
                "answer", answer, "explanation", explanation, "citationIds", citations));
        }
        return result;
    }

    private List<Map<String, Object>> normalizeEvidence(List<EvidenceItem> source, Long courseId, Long sectionId) {
        if (source == null) return List.of();
        List<Map<String, Object>> result = new ArrayList<>();
        for (EvidenceItem item : source) {
            // Section/resource fallback snippets describe navigation, not subject evidence.
            if (item == null || !Set.of("rag_chunk", "knowledge_entity").contains(item.type())
                || !courseId.equals(item.courseId()) || (sectionId != null && !sectionId.equals(item.sectionId()))
                || Boolean.FALSE.equals(item.valid()) || !StringUtils.hasText(item.snippet())
                || item.snippet().trim().equals(text(item.title()))) continue;
            Map<String, Object> mapped = mapper.convertValue(item, new TypeReference<>() {});
            mapped.put("evidenceId", evidenceId(item));
            mapped.remove("valid"); mapped.remove("invalidReason");
            if (result.stream().noneMatch(existing -> existing.get("evidenceId").equals(mapped.get("evidenceId")))) result.add(mapped);
            if (result.size() == 12) break;
        }
        return result;
    }

    private String evidenceId(EvidenceItem item) {
        String value = String.join("|", text(item.type()), String.valueOf(item.courseId()), String.valueOf(item.sectionId()),
            String.valueOf(item.sourceId()), text(item.title()), text(item.snippet()));
        try { byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(); for (byte b : digest) out.append(String.format(Locale.ROOT, "%02x", b)); return out.substring(0, 24);
        } catch (Exception ex) { throw new BizException(500, "ASSISTANT_QUIZ_DRAFT_EVIDENCE_ID_FAILED"); }
    }

    private void validateAccess(Long userId, Long courseId, Long sectionId) {
        features.requireWorkspaceWrite();
        invoker.ensureCapability("AI 题库草稿生成");
        if (!learning.enrolled(userId, courseId)) throw new BizException(403, "未报名该课程");
        if (sectionId != null) {
            var section = sections.selectById(sectionId);
            if (section == null || !courseId.equals(section.getCourseId())) throw new BizException(404, "章节不存在");
        }
    }
    private BizException invalidOutput() { return new BizException(409, "ASSISTANT_QUIZ_DRAFT_OUTPUT_INVALID"); }
    private String outputText(JsonNode node, int max) {
        if (node == null || !node.isTextual() || node.asText().isBlank() || node.asText().length() > max) throw invalidOutput();
        return node.asText().trim();
    }
    private List<String> outputStrings(JsonNode node, int maxItems, int maxLength) {
        if (node == null || !node.isArray() || node.size() > maxItems) throw invalidOutput();
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) values.add(outputText(item, maxLength));
        if (new HashSet<>(values).size() != values.size()) throw invalidOutput();
        return values;
    }
    private String normalizeType(String value) { String type = StringUtils.hasText(value) ? value.trim().toLowerCase(Locale.ROOT) : "choice"; if (!List.of("choice", "text").contains(type)) throw new BizException(400, "ASSISTANT_QUIZ_DRAFT_TYPE_INVALID"); return type; }
    private String normalizeDifficulty(String value) { String difficulty = StringUtils.hasText(value) ? value.trim().toLowerCase(Locale.ROOT) : "medium"; if (!List.of("easy", "medium", "hard").contains(difficulty)) throw new BizException(400, "ASSISTANT_QUIZ_DRAFT_DIFFICULTY_INVALID"); return difficulty; }
    private String required(String value, int max, String code) { if (!StringUtils.hasText(value) || value.trim().length() > max) throw new BizException(400, code); return value.trim(); }
    private String text(Object value) { return value == null ? "" : String.valueOf(value).trim(); }
    private Long longValue(Object value) { try { return value == null ? null : Long.valueOf(String.valueOf(value)); } catch (Exception ex) { return null; } }
    @SuppressWarnings("unchecked") private List<Map<String, Object>> list(Object value) { return value instanceof List<?> list ? (List<Map<String,Object>>) (List<?>) list : List.of(); }
    private Map<String,Object> ordered(Object... values) { Map<String,Object> result = new LinkedHashMap<>(); for (int i=0;i+1<values.length;i+=2) result.put(String.valueOf(values[i]), values[i+1]); return result; }
    private String failure(RuntimeException ex) { return ex instanceof BizException biz ? "AI_QUIZ_DRAFT_" + biz.getCode() : "AI_QUIZ_DRAFT_FAILED"; }

    public record Request(Long sessionId, Long courseId, Long sectionId, String requestId, String topic,
                          Integer count, String type, String difficulty) {}
    public record DraftResult(String kind, Long turnId, String requestId, String status, Long courseId, Long sectionId,
                              String answer, List<Map<String,Object>> questions, List<Map<String,Object>> evidence) {}
}
