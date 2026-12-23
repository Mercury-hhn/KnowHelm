package com.example.learning.modules.learn.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.KnowledgeMastery;
import com.example.learning.modules.learn.entity.KnowledgeMasteryEvent;
import com.example.learning.modules.learn.entity.KnowledgePoint;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.KnowledgeMasteryEventMapper;
import com.example.learning.modules.learn.mapper.KnowledgeMasteryMapper;
import com.example.learning.modules.learn.mapper.KnowledgePointMapper;
import com.example.learning.modules.learn.model.KnowledgeMasteryCourseView;
import com.example.learning.modules.learn.model.KnowledgeMasteryPointView;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.entity.QuizQuestion;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识点掌握度计算与事件写入服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeMasteryService {

    private final KnowledgeMasteryMapper knowledgeMasteryMapper;
    private final KnowledgeMasteryEventMapper knowledgeMasteryEventMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final SectionMapper sectionMapper;
    private final ResourceMapper resourceMapper;
    private final ObjectMapper objectMapper;

    @Transactional
    public void recordStudySession(StudySession session) {
        if (session == null || session.getUserId() == null || session.getCourseId() == null) {
            return;
        }
        int durationSeconds = session.getDurationSeconds() == null ? 0 : Math.max(0, session.getDurationSeconds());
        if (durationSeconds < 120) {
            return;
        }
        Long sectionId = resolveSectionId(session);
        List<KnowledgePoint> points = resolveKnowledgePoints(session.getCourseId(), sectionId, null, true);
        if (points.isEmpty()) {
            return;
        }

        // PERF-04 FIX: Batch load existing mastery records
        Set<Long> pointIds = points.stream().map(KnowledgePoint::getId).collect(Collectors.toSet());
        Map<Long, KnowledgeMastery> existingMasteries = knowledgeMasteryMapper.selectList(
            new LambdaQueryWrapper<KnowledgeMastery>()
                .eq(KnowledgeMastery::getUserId, session.getUserId())
                .in(KnowledgeMastery::getKnowledgePointId, pointIds)
        ).stream().collect(Collectors.toMap(KnowledgeMastery::getKnowledgePointId, m -> m));

        double delta = Math.min(6d, Math.max(1d, durationSeconds / 600d * 2d));
        long perPointStudySeconds = durationSeconds / Math.max(points.size(), 1);

        for (KnowledgePoint point : points) {
            applyEventBatched(
                session.getUserId(),
                session.getCourseId(),
                point.getSectionId(),
                point,
                "study_session",
                session.getId(),
                delta,
                perPointStudySeconds,
                0,
                0,
                0,
                Map.of(
                    "durationSeconds", durationSeconds,
                    "source", defaultText(session.getSource()),
                    "status", String.valueOf(session.getStatus())
                ),
                existingMasteries
            );
        }
    }

    @Transactional
    public void recordWrongQuestionAdded(WrongQuestion wrongQuestion) {
        if (wrongQuestion == null || wrongQuestion.getUserId() == null || wrongQuestion.getCourseId() == null) {
            return;
        }
        List<KnowledgePoint> points = resolveKnowledgePoints(
            wrongQuestion.getCourseId(),
            null,
            wrongQuestion.getQuestionContent(),
            false
        );
        if (points.isEmpty()) {
            return;
        }

        // PERF-04 FIX: Batch load existing mastery records
        Set<Long> pointIds = points.stream().map(KnowledgePoint::getId).collect(Collectors.toSet());
        Map<Long, KnowledgeMastery> existingMasteries = knowledgeMasteryMapper.selectList(
            new LambdaQueryWrapper<KnowledgeMastery>()
                .eq(KnowledgeMastery::getUserId, wrongQuestion.getUserId())
                .in(KnowledgeMastery::getKnowledgePointId, pointIds)
        ).stream().collect(Collectors.toMap(KnowledgeMastery::getKnowledgePointId, m -> m));

        for (KnowledgePoint point : points) {
            applyEventBatched(wrongQuestion.getUserId(),
                wrongQuestion.getCourseId(),
                point.getSectionId(),
                point,
                "wrong_question",
                wrongQuestion.getId(),
                -12d,
                0,
                0,
                1,
                0,
                wrongQuestionPayload(wrongQuestion),
                existingMasteries);
        }
    }

    @Transactional
    public void recordWrongQuestionMastery(WrongQuestion wrongQuestion, boolean mastered) {
        if (wrongQuestion == null || wrongQuestion.getUserId() == null || wrongQuestion.getCourseId() == null) {
            return;
        }
        List<KnowledgePoint> points = resolveKnowledgePoints(
            wrongQuestion.getCourseId(),
            null,
            wrongQuestion.getQuestionContent(),
            false
        );
        if (points.isEmpty()) {
            return;
        }

        // PERF-04 FIX: Batch load existing mastery records
        Set<Long> pointIds = points.stream().map(KnowledgePoint::getId).collect(Collectors.toSet());
        Map<Long, KnowledgeMastery> existingMasteries = knowledgeMasteryMapper.selectList(
            new LambdaQueryWrapper<KnowledgeMastery>()
                .eq(KnowledgeMastery::getUserId, wrongQuestion.getUserId())
                .in(KnowledgeMastery::getKnowledgePointId, pointIds)
        ).stream().collect(Collectors.toMap(KnowledgeMastery::getKnowledgePointId, m -> m));

        // P1-02: 采用对称分值（+12 / -12），防止反复切换 mastered 状态套利刷分
        double delta = mastered ? 12d : -12d;
        for (KnowledgePoint point : points) {
            applyEventBatched(wrongQuestion.getUserId(),
                wrongQuestion.getCourseId(),
                point.getSectionId(),
                point,
                mastered ? "wrong_question_mastered" : "wrong_question_review",
                wrongQuestion.getId(),
                delta,
                0,
                0,
                mastered ? 0 : 1,
                1,
                Map.of(
                    "mastered", mastered,
                    "reviewCount", safeInt(wrongQuestion.getReviewCount())
                ),
                existingMasteries);
        }
    }

    @Transactional
    public void recordQuizSubmission(Long userId,
                                     Quiz quiz,
                                     List<QuizQuestion> questions,
                                     Map<String, Object> answers) {
        if (userId == null || quiz == null || quiz.getId() == null || quiz.getCourseId() == null || questions == null || questions.isEmpty()) {
            return;
        }
        Map<String, Object> safeAnswers = answers == null ? Map.of() : answers;

        // PERF-04 FIX: Collect all knowledge points first, then batch load masteries
        Set<Long> allPointIds = new LinkedHashSet<>();
        Map<QuizQuestion, List<KnowledgePoint>> questionPointsMap = new LinkedHashMap<>();

        for (QuizQuestion question : questions) {
            if (question == null || question.getId() == null || !StringUtils.hasText(question.getContent())) {
                continue;
            }
            if ("SHORT".equalsIgnoreCase(defaultText(question.getType()))) {
                continue;
            }
            List<KnowledgePoint> points = resolveKnowledgePoints(
                quiz.getCourseId(),
                quiz.getSectionId(),
                question.getContent(),
                quiz.getSectionId() != null
            );
            questionPointsMap.put(question, points);
            points.stream().map(KnowledgePoint::getId).forEach(allPointIds::add);
        }

        // Batch load all masteries at once
        Map<Long, KnowledgeMastery> existingMasteries = allPointIds.isEmpty() ? Map.of() :
            knowledgeMasteryMapper.selectList(
                new LambdaQueryWrapper<KnowledgeMastery>()
                    .eq(KnowledgeMastery::getUserId, userId)
                    .in(KnowledgeMastery::getKnowledgePointId, allPointIds)
            ).stream().collect(Collectors.toMap(KnowledgeMastery::getKnowledgePointId, m -> m));

        // Now apply events with pre-loaded masteries
        for (Map.Entry<QuizQuestion, List<KnowledgePoint>> entry : questionPointsMap.entrySet()) {
            QuizQuestion question = entry.getKey();
            List<KnowledgePoint> points = entry.getValue();
            boolean correct = isQuestionCorrect(question, safeAnswers);

            for (KnowledgePoint point : points) {
                applyEventBatched(userId,
                    quiz.getCourseId(),
                    point.getSectionId(),
                    point,
                    correct ? "quiz_correct" : "quiz_wrong",
                    quiz.getId(),
                    correct ? 8d : -10d,
                    0,
                    correct ? 1 : 0,
                    correct ? 0 : 1,
                    0,
                    Map.of(
                        "quizId", quiz.getId(),
                        "questionId", question.getId(),
                        "questionType", defaultText(question.getType())
                    ),
                    existingMasteries);
            }
        }
    }

    @Transactional
    public void recordQuizReview(Long userId,
                                 Quiz quiz,
                                 List<QuizQuestion> questions,
                                 Map<Long, Integer> questionScores) {
        if (userId == null || quiz == null || quiz.getCourseId() == null || questions == null || questionScores == null) return;

        // PERF-04 FIX: Collect all knowledge points first, then batch load masteries
        Set<Long> allPointIds = new LinkedHashSet<>();
        Map<QuizQuestion, List<KnowledgePoint>> questionPointsMap = new LinkedHashMap<>();

        for (QuizQuestion question : questions) {
            if (question == null || question.getId() == null || !"SHORT".equalsIgnoreCase(defaultText(question.getType()))) continue;
            Integer awarded = questionScores.get(question.getId());
            if (awarded == null || question.getScore() == null) continue;

            List<KnowledgePoint> points = resolveKnowledgePoints(quiz.getCourseId(), quiz.getSectionId(), question.getContent(), quiz.getSectionId() != null);
            questionPointsMap.put(question, points);
            points.stream().map(KnowledgePoint::getId).forEach(allPointIds::add);
        }

        // Batch load all masteries at once
        Map<Long, KnowledgeMastery> existingMasteries = allPointIds.isEmpty() ? Map.of() :
            knowledgeMasteryMapper.selectList(
                new LambdaQueryWrapper<KnowledgeMastery>()
                    .eq(KnowledgeMastery::getUserId, userId)
                    .in(KnowledgeMastery::getKnowledgePointId, allPointIds)
            ).stream().collect(Collectors.toMap(KnowledgeMastery::getKnowledgePointId, m -> m));

        // Now apply events with pre-loaded masteries
        for (Map.Entry<QuizQuestion, List<KnowledgePoint>> entry : questionPointsMap.entrySet()) {
            QuizQuestion question = entry.getKey();
            List<KnowledgePoint> points = entry.getValue();
            Integer awarded = questionScores.get(question.getId());
            int max = Math.max(0, question.getScore());
            boolean correct = awarded * 100L >= max * 60L;

            for (KnowledgePoint point : points) {
                applyEventBatched(userId, quiz.getCourseId(), point.getSectionId(), point,
                    correct ? "quiz_review_correct" : "quiz_review_wrong", quiz.getId(),
                    correct ? 8d : -10d, 0, correct ? 1 : 0, correct ? 0 : 1, 0,
                    Map.of("quizId", quiz.getId(), "questionId", question.getId(), "questionType", "SHORT", "awarded", awarded, "max", max),
                    existingMasteries);
            }
        }
    }

    public KnowledgeMasteryCourseView getCourseMastery(Long userId, Long courseId) {
        List<KnowledgePoint> knowledgePoints = knowledgePointMapper.findByCourse(courseId);
        if (knowledgePoints.isEmpty()) {
            return new KnowledgeMasteryCourseView(courseId, 0, 0, 0d, List.of());
        }
        Map<Long, KnowledgeMastery> masteryByPoint = knowledgeMasteryMapper.findByUserAndCourse(userId, courseId).stream()
            .collect(Collectors.toMap(KnowledgeMastery::getKnowledgePointId, item -> item, (left, right) -> right, LinkedHashMap::new));
        Map<Long, String> sectionTitles = loadSectionTitles(knowledgePoints);
        List<KnowledgeMasteryPointView> points = new ArrayList<>(knowledgePoints.size());
        for (KnowledgePoint point : knowledgePoints) {
            KnowledgeMastery mastery = masteryByPoint.get(point.getId());
            double score = mastery != null && mastery.getMasteryScore() != null ? mastery.getMasteryScore() : 0d;
            points.add(new KnowledgeMasteryPointView(
                point.getId(),
                point.getSectionId(),
                sectionTitles.get(point.getSectionId()),
                point.getName(),
                point.getDescription(),
                point.getDifficulty(),
                point.getEstimatedMinutes(),
                round(score),
                mastery != null && mastery.getStudySeconds() != null ? mastery.getStudySeconds() : 0L,
                mastery != null && mastery.getCorrectCount() != null ? mastery.getCorrectCount() : 0,
                mastery != null && mastery.getWrongCount() != null ? mastery.getWrongCount() : 0,
                mastery != null && mastery.getReviewCount() != null ? mastery.getReviewCount() : 0,
                resolveLevel(score),
                mastery != null ? mastery.getUpdatedAt() : null
            ));
        }
        points.sort(Comparator.comparing(KnowledgeMasteryPointView::masteryScore).reversed()
            .thenComparing(KnowledgeMasteryPointView::knowledgePointId));
        int masteredPoints = (int) points.stream().filter(item -> item.masteryScore() >= 80d).count();
        double averageScore = points.stream().mapToDouble(KnowledgeMasteryPointView::masteryScore).average().orElse(0d);
        return new KnowledgeMasteryCourseView(courseId, points.size(), masteredPoints, round(averageScore), points);
    }

    private Map<Long, String> loadSectionTitles(Collection<KnowledgePoint> points) {
        Set<Long> sectionIds = points.stream()
            .map(KnowledgePoint::getSectionId)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        if (sectionIds.isEmpty()) {
            return Map.of();
        }
        return sectionMapper.selectBatchIds(sectionIds).stream()
            .filter(Objects::nonNull)
            .collect(Collectors.toMap(Section::getId, Section::getTitle, (left, right) -> left, LinkedHashMap::new));
    }

    private Long resolveSectionId(StudySession session) {
        if (session.getSectionId() != null) {
            return session.getSectionId();
        }
        if (session.getResourceId() == null) {
            return null;
        }
        Resource resource = resourceMapper.selectById(session.getResourceId());
        return resource != null ? resource.getSectionId() : null;
    }

    private List<KnowledgePoint> resolveKnowledgePoints(Long courseId,
                                                        Long sectionId,
                                                        String text,
                                                        boolean fallbackToSection) {
        List<KnowledgePoint> candidates = sectionId != null
            ? knowledgePointMapper.findBySection(sectionId)
            : knowledgePointMapper.findByCourse(courseId);
        if (candidates.isEmpty()) {
            return List.of();
        }
        if (!StringUtils.hasText(text)) {
            return sectionId != null ? candidates : List.of();
        }
        String normalizedText = normalize(text);
        List<KnowledgePoint> matched = candidates.stream()
            .filter(point -> matchesPoint(normalizedText, point))
            .toList();
        if (!matched.isEmpty()) {
            return matched;
        }
        if (fallbackToSection && sectionId != null) {
            return candidates;
        }
        return List.of();
    }

    private boolean matchesPoint(String normalizedText, KnowledgePoint point) {
        if (!StringUtils.hasText(normalizedText) || point == null) {
            return false;
        }
        if (containsToken(normalizedText, point.getName())) {
            return true;
        }
        if (!StringUtils.hasText(point.getTags())) {
            return false;
        }
        for (String tag : point.getTags().split(",")) {
            if (containsToken(normalizedText, tag)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsToken(String normalizedText, String rawToken) {
        String token = normalize(rawToken);
        return StringUtils.hasText(token) && token.length() >= 2 && normalizedText.contains(token);
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private boolean isQuestionCorrect(QuizQuestion question, Map<String, Object> answers) {
        Object actualAnswer = answers.get(String.valueOf(question.getId()));
        if (actualAnswer == null || !StringUtils.hasText(question.getAnswer())) {
            return false;
        }
        String normalizedType = defaultText(question.getType()).toUpperCase(Locale.ROOT);
        try {
            if ("MULTI".equals(normalizedType)) {
                List<String> correct = objectMapper.readValue(
                    question.getAnswer(),
                    objectMapper.getTypeFactory().constructCollectionType(List.class, String.class)
                );
                List<String> actual = actualAnswer instanceof Collection<?> collection
                    ? collection.stream().map(String::valueOf).sorted().toList()
                    : List.of(String.valueOf(actualAnswer));
                return correct.stream().sorted().toList().equals(actual);
            }
            String correct = objectMapper.readValue(question.getAnswer(), String.class);
            return Objects.equals(correct, String.valueOf(actualAnswer));
        } catch (Exception ex) {
            log.debug("[MASTERY][QUIZ] answer parse failed questionId={} msg={}", question.getId(), ex.getMessage());
            return false;
        }
    }

    private void applyEvent(Long userId,
                            Long courseId,
                            Long sectionId,
                            KnowledgePoint point,
                            String sourceType,
                            Long sourceId,
                            double deltaScore,
                            long studySecondsIncrement,
                            int correctIncrement,
                            int wrongIncrement,
                            int reviewIncrement,
                            Map<String, Object> payload) {
        if (point == null || point.getId() == null) {
            return;
        }
        KnowledgeMastery mastery = knowledgeMasteryMapper.selectOne(new LambdaQueryWrapper<KnowledgeMastery>()
            .eq(KnowledgeMastery::getUserId, userId)
            .eq(KnowledgeMastery::getKnowledgePointId, point.getId())
            .last("LIMIT 1"));
        applyEventCore(userId, courseId, sectionId, point, sourceType, sourceId,
            deltaScore, studySecondsIncrement, correctIncrement, wrongIncrement, reviewIncrement,
            payload, mastery);
    }

    // PERF-04 FIX: Batched version that accepts pre-loaded mastery map
    private void applyEventBatched(Long userId,
                                   Long courseId,
                                   Long sectionId,
                                   KnowledgePoint point,
                                   String sourceType,
                                   Long sourceId,
                                   double deltaScore,
                                   long studySecondsIncrement,
                                   int correctIncrement,
                                   int wrongIncrement,
                                   int reviewIncrement,
                                   Map<String, Object> payload,
                                   Map<Long, KnowledgeMastery> existingMasteries) {
        if (point == null || point.getId() == null) {
            return;
        }
        KnowledgeMastery mastery = existingMasteries.get(point.getId());
        applyEventCore(userId, courseId, sectionId, point, sourceType, sourceId,
            deltaScore, studySecondsIncrement, correctIncrement, wrongIncrement, reviewIncrement,
            payload, mastery);
    }

    private void applyEventCore(Long userId,
                                Long courseId,
                                Long sectionId,
                                KnowledgePoint point,
                                String sourceType,
                                Long sourceId,
                                double deltaScore,
                                long studySecondsIncrement,
                                int correctIncrement,
                                int wrongIncrement,
                                int reviewIncrement,
                                Map<String, Object> payload,
                                KnowledgeMastery mastery) {
        LocalDateTime now = LocalDateTime.now();

        // P0-3 FIX: Use atomic upsert operation instead of read-modify-write
        // This prevents lost updates in concurrent scenarios
        if (mastery == null) {
            // No existing record - use atomic upsert
            knowledgeMasteryMapper.upsertAtomic(
                userId,
                courseId,
                sectionId != null ? sectionId : point.getSectionId(),
                point.getId(),
                deltaScore,
                studySecondsIncrement,
                correctIncrement,
                wrongIncrement,
                reviewIncrement,
                sourceType,
                now
            );
        } else {
            // Existing record - use atomic increment
            knowledgeMasteryMapper.incrementCountersAtomic(
                mastery.getId(),
                deltaScore,
                studySecondsIncrement,
                correctIncrement,
                wrongIncrement,
                reviewIncrement,
                sourceType,
                now,
                now
            );
        }

        // Record the event
        KnowledgeMasteryEvent event = new KnowledgeMasteryEvent();
        event.setUserId(userId);
        event.setCourseId(courseId);
        event.setSectionId(sectionId != null ? sectionId : point.getSectionId());
        event.setKnowledgePointId(point.getId());
        event.setSourceType(sourceType);
        event.setSourceId(sourceId);
        event.setDeltaScore(round(deltaScore));
        event.setPayload(writePayload(payload));
        event.setEventTime(now);
        event.setCreatedAt(now);
        knowledgeMasteryEventMapper.insertJsonb(event);
    }

    private String writePayload(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload == null ? Map.of() : payload);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }

    private Map<String, Object> wrongQuestionPayload(WrongQuestion wrongQuestion) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (wrongQuestion.getAssignmentId() != null) {
            payload.put("assignmentId", wrongQuestion.getAssignmentId());
        }
        payload.put("questionPreview", truncate(wrongQuestion.getQuestionContent(), 120));
        return payload;
    }

    private double clampScore(double value) {
        return Math.max(0d, Math.min(100d, round(value)));
    }

    private double round(double value) {
        return Math.round(value * 10d) / 10d;
    }

    private String resolveLevel(double score) {
        if (score >= 85d) {
            return "mastered";
        }
        if (score >= 60d) {
            return "in-progress";
        }
        return "pending";
    }

    private String defaultText(String value) {
        return value == null ? "" : value;
    }

    private int safeInt(Integer value) {
        return value == null ? 0 : value;
    }

    private int defaultInt(Integer value) {
        return value == null ? 0 : value;
    }

    private long defaultLong(Long value) {
        return value == null ? 0L : value;
    }

    private double defaultDouble(Double value) {
        return value == null ? 0d : value;
    }

    private String truncate(String value, int maxLength) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String text = value.trim();
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...";
    }
}
