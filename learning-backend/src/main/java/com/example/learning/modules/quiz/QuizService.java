package com.example.learning.modules.quiz;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.entity.QuizAttempt;
import com.example.learning.modules.quiz.entity.QuizQuestion;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.quiz.mapper.QuizQuestionMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class QuizService {

    private final QuizMapper quizMapper;
    private final QuizQuestionMapper questionMapper;
    private final QuizAttemptMapper attemptMapper;
    private final CourseMapper courseMapper;
    private final EnrollMapper enrollMapper;
    private final ClassMemberMapper classMemberMapper;
    private final KnowledgeMasteryService knowledgeMasteryService;
    private final ObjectMapper objectMapper;
    private final ClassroomMapper classroomMapper;
    private final SectionMapper sectionMapper;

    public Quiz create(Long creatorId, boolean isAdmin, Map<String, Object> body) {
        Quiz quiz = new Quiz();
        quiz.setCourseId(body.containsKey("courseId") ? toLong(body.get("courseId")) : null);
        quiz.setClassId(body.containsKey("classId") ? toLong(body.get("classId")) : null);
        quiz.setSectionId(body.containsKey("sectionId") ? toLong(body.get("sectionId")) : null);
        if (quiz.getCourseId() == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        assertTeacherCanManageCourse(creatorId, isAdmin, quiz.getCourseId());
        if (quiz.getClassId() != null) {
            Classroom classroom = classroomMapper.selectById(quiz.getClassId());
            if (classroom == null) throw new BizException(404, "班级不存在");
            if (!isAdmin && !Objects.equals(classroom.getTeacherId(), creatorId)) {
                throw new BizException(403, "无权操作该班级");
            }
        }
        if (quiz.getSectionId() != null) {
            Section section = sectionMapper.selectById(quiz.getSectionId());
            if (section == null || !Objects.equals(section.getCourseId(), quiz.getCourseId())) {
                throw new BizException(400, "章节不属于该课程");
            }
        }
        quiz.setTitle((String) body.get("title"));
        quiz.setDescription((String) body.get("description"));
        int durationMinutes = body.containsKey("durationMinutes") ? toInt(body.get("durationMinutes"), 60) : 60;
        if (durationMinutes <= 0 || durationMinutes > 24 * 60) {
            throw new BizException(400, "测验时长必须在 1 到 1440 分钟之间");
        }
        quiz.setDurationMinutes(durationMinutes);
        quiz.setStartAt(parseDateTime(body.get("startAt")));
        quiz.setEndAt(parseDateTime(body.get("endAt")));
        if (quiz.getStartAt() != null && quiz.getEndAt() != null && !quiz.getStartAt().isBefore(quiz.getEndAt())) {
            throw new BizException(400, "测验开始时间必须早于结束时间");
        }
        quiz.setShuffleQuestions(body.containsKey("shuffleQuestions") && Boolean.TRUE.equals(body.get("shuffleQuestions")));
        quiz.setStatus("DRAFT");
        quiz.setCreatedBy(creatorId);
        quiz.setCreatedAt(LocalDateTime.now());
        quizMapper.insert(quiz);
        return quiz;
    }

    /** Creates an unpublished quiz and its questions atomically. */
    @Transactional
    public Quiz createDraft(Long creatorId, boolean isAdmin, Map<String, Object> body,
                            List<Map<String, Object>> questions) {
        if (body == null || !(body.get("title") instanceof String title) || title.isBlank() || title.length() > 255) {
            throw new BizException(400, "测验标题不能为空且不能超过255字");
        }
        if (questions == null || questions.isEmpty()) throw new BizException(400, "草稿至少需要一道题目");
        Quiz quiz = create(creatorId, isAdmin, body);
        // The outer transaction covers both calls, including failures during JSONB writes.
        addQuestions(creatorId, isAdmin, quiz.getId(), questions);
        return quiz;
    }

    @Transactional
    public List<QuizQuestion> addQuestions(Long operatorId, boolean isAdmin, Long quizId, List<Map<String, Object>> questions) {
        Quiz quiz = lockManagedQuiz(operatorId, isAdmin, quizId);
        if (!"DRAFT".equals(quiz.getStatus())) throw new BizException(400, "只能修改草稿状态的测验");

        if (questions == null) throw new BizException(400, "题目列表不能为空");
        List<QuizQuestion> saved = new ArrayList<>();
        long totalScore = 0;
        for (int i = 0; i < questions.size(); i++) {
            Map<String, Object> q = questions.get(i);
            if (q == null) throw new BizException(400, "题目不能为空");
            QuizQuestion qq = new QuizQuestion();
            qq.setQuizId(quizId);
            qq.setType(normalizeQuestionType(q.get("type")));
            if (!(q.get("content") instanceof String content) || content.isBlank()) {
                throw new BizException(400, "题目内容必须是非空文字");
            }
            qq.setContent(content);
            qq.setOptions(questionJson(q.get("options")));
            qq.setAnswer(questionJson(q.get("answer")));
            qq.setScore(q.containsKey("score") ? toInt(q.get("score"), 10) : 10);
            if (qq.getScore() < 0) throw new BizException(400, "题目分数必须是非负整数");
            totalScore += qq.getScore();
            if (totalScore > Integer.MAX_VALUE) throw new BizException(400, "测验总分超出支持范围");
            qq.setSort(i);
            saved.add(qq);
        }
        questionMapper.delete(new LambdaQueryWrapper<QuizQuestion>().eq(QuizQuestion::getQuizId, quizId));
        for (QuizQuestion question : saved) questionMapper.insertJsonb(question);
        return saved;
    }

    @Transactional
    public Quiz publish(Long operatorId, boolean isAdmin, Long quizId) {
        Quiz quiz = lockManagedQuiz(operatorId, isAdmin, quizId);
        if ("PUBLISHED".equals(quiz.getStatus())) return quiz;
        if (!"DRAFT".equals(quiz.getStatus())) throw new BizException(400, "只能发布草稿状态的测验");
        validatePublicationQuestions(questionMapper.selectList(new LambdaQueryWrapper<QuizQuestion>()
            .eq(QuizQuestion::getQuizId, quizId).orderByAsc(QuizQuestion::getSort)));
        quiz.setStatus("PUBLISHED");
        quizMapper.updateById(quiz);
        return quiz;
    }

    private void validatePublicationQuestions(List<QuizQuestion> questions) {
        if (questions == null || questions.isEmpty()) throw new BizException(400, "测验至少需要一道题目才能发布");
        long totalScore = 0;
        for (int i = 0; i < questions.size(); i++) {
            QuizQuestion question = questions.get(i);
            String prefix = "第" + (i + 1) + "题：";
            if (question == null || question.getContent() == null || question.getContent().isBlank()) {
                throw new BizException(400, prefix + "题目内容不能为空");
            }
            Integer score = question.getScore();
            if (score == null || score < 0) {
                throw new BizException(400, prefix + "分数必须是非负整数");
            }
            totalScore += score;
            if (totalScore > Integer.MAX_VALUE) throw new BizException(400, "测验总分超出支持范围");
            String type = question.getType();
            if ("SHORT".equals(type)) continue; // Teacher grading does not require a reference answer.
            if (!"SINGLE".equals(type) && !"MULTI".equals(type)) {
                throw new BizException(400, prefix + "不支持的题型，请编辑后重新保存");
            }
            JsonNode options = publicationJson(question.getOptions(), prefix + "选项");
            if (!options.isArray() || options.size() < 2 || options.size() > 26) {
                throw new BizException(400, prefix + "选择题需要2到26个选项");
            }
            for (JsonNode option : options) {
                if (!option.isTextual() || option.asText().isBlank()) throw new BizException(400, prefix + "选项必须是非空文字");
            }
            JsonNode answer = publicationJson(question.getAnswer(), prefix + "答案");
            if ("SINGLE".equals(type)) {
                if (!isOptionLetter(answer, options.size())) throw new BizException(400, prefix + "单选答案必须对应一个有效选项字母");
            } else {
                if (!answer.isArray() || answer.isEmpty()) throw new BizException(400, prefix + "多选答案必须包含有效选项字母");
                var selected = new java.util.HashSet<String>();
                for (JsonNode value : answer) {
                    if (!isOptionLetter(value, options.size()) || !selected.add(value.asText())) {
                        throw new BizException(400, prefix + "多选答案包含无效或重复选项");
                    }
                }
            }
        }
    }

    private JsonNode publicationJson(String value, String field) {
        try {
            if (value == null) throw new IllegalArgumentException();
            JsonNode node = objectMapper.reader()
                .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(value);
            if (node == null || node.isNull()) throw new IllegalArgumentException();
            return node;
        } catch (Exception ex) {
            throw new BizException(400, field + "格式不正确，请编辑后重新保存");
        }
    }

    private boolean isOptionLetter(JsonNode value, int optionCount) {
        if (!value.isTextual()) return false;
        String letter = value.asText();
        return letter.length() == 1 && letter.charAt(0) >= 'A' && letter.charAt(0) < 'A' + optionCount;
    }

    private Quiz lockManagedQuiz(Long operatorId, boolean isAdmin, Long quizId) {
        Quiz current = quizMapper.selectById(quizId);
        if (current == null) throw new BizException(404, "测验不存在");
        assertTeacherCanManageQuiz(operatorId, isAdmin, current);
        Quiz locked = quizMapper.selectForUpdate(quizId);
        if (locked == null) throw new BizException(404, "测验不存在");
        assertTeacherCanManageQuiz(operatorId, isAdmin, locked);
        return locked;
    }

    /** Read an owned attempt without starting or extending a quiz window. */
    public QuizAttempt getMyAttempt(Long userId, Long quizId) {
        Quiz quiz = quizMapper.selectById(quizId);
        if (quiz == null) throw new BizException(404, "测验不存在");
        if (!"PUBLISHED".equals(quiz.getStatus())) throw new BizException(400, "测验未发布");
        assertStudentCanAccessQuiz(userId, quiz);
        QuizAttempt attempt = attemptMapper.selectOne(new LambdaQueryWrapper<QuizAttempt>()
            .eq(QuizAttempt::getQuizId, quizId).eq(QuizAttempt::getUserId, userId));
        return attempt == null ? null : withRemainingTime(attempt, quiz);
    }

    @Transactional
    public QuizAttempt startAttempt(Long userId, Long quizId) {
        // BUG-03 FIX: Get timestamp once at transaction start to avoid TOCTOU
        LocalDateTime now = LocalDateTime.now();

        Quiz quiz = quizMapper.selectById(quizId);
        if (quiz == null) throw new BizException(404, "测验不存在");
        if (!"PUBLISHED".equals(quiz.getStatus())) throw new BizException(400, "测验未发布");
        assertStudentCanAccessQuiz(userId, quiz);
        assertWithinQuizWindow(quiz, now);

        QuizAttempt existing = attemptMapper.selectOne(
            new LambdaQueryWrapper<QuizAttempt>()
                .eq(QuizAttempt::getQuizId, quizId)
                .eq(QuizAttempt::getUserId, userId));
        if (existing != null) return withRemainingTime(existing, quiz, now);

        QuizAttempt attempt = new QuizAttempt();
        attempt.setQuizId(quizId);
        attempt.setUserId(userId);
        attempt.setStatus("IN_PROGRESS");
        attempt.setStartedAt(now);
        if (attemptMapper.insertIfAbsent(attempt) == 1) return withRemainingTime(attempt, quiz);
        // Conflict does not abort the transaction or reset the winner's timer/answers.
        QuizAttempt concurrent = attemptMapper.selectOne(
            new LambdaQueryWrapper<QuizAttempt>().eq(QuizAttempt::getQuizId, quizId).eq(QuizAttempt::getUserId, userId));
        if (concurrent != null) return withRemainingTime(concurrent, quiz);
        throw new BizException(409, "答卷状态已变化，请刷新后重试");
    }

    private QuizAttempt withRemainingTime(QuizAttempt attempt, Quiz quiz) {
        return withRemainingTime(attempt, quiz, LocalDateTime.now());
    }

    // BUG-03 FIX: Accept timestamp parameter to avoid TOCTOU
    private QuizAttempt withRemainingTime(QuizAttempt attempt, Quiz quiz, LocalDateTime now) {
        long remaining = 0;
        if ("IN_PROGRESS".equals(attempt.getStatus()) && attempt.getStartedAt() != null
                && quiz.getDurationMinutes() != null && quiz.getDurationMinutes() > 0) {
            LocalDateTime deadline = attempt.getStartedAt().plusMinutes(quiz.getDurationMinutes());
            if (quiz.getEndAt() != null && quiz.getEndAt().isBefore(deadline)) deadline = quiz.getEndAt();
            remaining = Math.max(0L, java.time.Duration.between(now, deadline).getSeconds());
        }
        attempt.setRemainingSeconds(remaining);
        return attempt;
    }

    @Transactional
    public QuizAttempt submit(Long userId, Long quizId, Map<String, Object> answers) {
        Quiz quiz = quizMapper.selectById(quizId);
        if (quiz == null) throw new BizException(404, "测验不存在");
        if (!"PUBLISHED".equals(quiz.getStatus())) throw new BizException(400, "测验未发布");
        assertStudentCanAccessQuiz(userId, quiz);

        // SECURITY-02 FIX: Use FOR UPDATE to prevent concurrent submissions
        QuizAttempt attempt = attemptMapper.selectForUpdate(quizId, userId);

        if (attempt == null) throw new BizException(404, "未找到答题记录");
        if ("SUBMITTED".equals(attempt.getStatus())) throw new BizException(400, "已提交，不能重复提交");
        if ("PENDING_REVIEW".equals(attempt.getStatus())) throw new BizException(400, "该答卷正在待批阅，不能重复提交");
        if (!"IN_PROGRESS".equals(attempt.getStatus())) throw new BizException(400, "答卷当前状态不允许提交");

        LocalDateTime submittedAt = LocalDateTime.now();
        assertWithinQuizWindow(quiz, submittedAt);
        if (attempt.getStartedAt() == null || quiz.getDurationMinutes() == null
            || submittedAt.isAfter(attempt.getStartedAt().plusMinutes(quiz.getDurationMinutes()))) {
            throw new BizException(400, "答题已超时");
        }
        List<QuizQuestion> questions = questionMapper.selectList(
            new LambdaQueryWrapper<QuizQuestion>().eq(QuizQuestion::getQuizId, quizId));
        validateAnswerKeys(questions, answers);

        attempt.setAnswers(toJson(answers));
        attempt.setScore(autoGrade(quizId, answers));
        boolean hasShortAnswer = questions.stream().anyMatch(q -> "SHORT".equals(normalizeQuestionType(q.getType())));
        attempt.setStatus(hasShortAnswer ? "PENDING_REVIEW" : "SUBMITTED");
        attempt.setSubmittedAt(submittedAt);
        if (attemptMapper.updateSubmissionJsonb(attempt) != 1) {
            throw new BizException(409, "答卷状态已变化，请刷新后重试");
        }
        knowledgeMasteryService.recordQuizSubmission(userId, quiz, questions, answers);
        return attempt;
    }

    public Map<String, Object> getQuizWithQuestions(Long quizId, Long userId, String role, boolean isAdmin) {
        Quiz quiz = quizMapper.selectById(quizId);
        if (quiz == null) throw new BizException(404, "测验不存在");
        boolean includeAnswers = isAdmin || "TEACHER".equalsIgnoreCase(role);
        boolean attemptRequired = false;
        if (includeAnswers) {
            assertTeacherCanManageQuiz(userId, isAdmin, quiz);
        } else {
            if (!"STUDENT".equalsIgnoreCase(role)) {
                throw new BizException(403, "无权访问该测验");
            }
            if (!"PUBLISHED".equals(quiz.getStatus())) throw new BizException(400, "测验未发布");
            assertStudentCanAccessQuiz(userId, quiz);
            LocalDateTime now = LocalDateTime.now();
            if (quiz.getStartAt() != null && now.isBefore(quiz.getStartAt())) {
                throw new BizException(403, "测验尚未开始，暂不可查看试题");
            }
            if (quiz.getDurationMinutes() != null && quiz.getDurationMinutes() > 0) {
                QuizAttempt existingAttempt = attemptMapper.selectOne(new LambdaQueryWrapper<QuizAttempt>()
                    .eq(QuizAttempt::getQuizId, quizId)
                    .eq(QuizAttempt::getUserId, userId));
                if (existingAttempt == null) {
                    attemptRequired = true;
                }
            }
        }
        List<QuizQuestion> questions = attemptRequired
            ? List.of()
            : questionMapper.selectList(
                new LambdaQueryWrapper<QuizQuestion>()
                    .eq(QuizQuestion::getQuizId, quizId)
                    .orderByAsc(QuizQuestion::getSort));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("quiz", quiz);
        result.put("questions", questions.stream().map(q -> toQuestionView(q, includeAnswers)).toList());
        if (attemptRequired) {
            result.put("attemptRequired", true);
        }
        return result;
    }

    public List<Map<String, Object>> listByCourse(Long courseId, Long userId, String role, boolean isAdmin) {
        LambdaQueryWrapper<Quiz> query = new LambdaQueryWrapper<Quiz>()
            .eq(Quiz::getCourseId, courseId)
            .orderByDesc(Quiz::getCreatedAt);
        java.util.Set<Long> studentClassIds = null;
        if (isAdmin || "TEACHER".equalsIgnoreCase(role)) {
            assertTeacherCanManageCourse(userId, isAdmin, courseId);
        } else if ("STUDENT".equalsIgnoreCase(role)) {
            assertStudentEnrolled(userId, courseId);
            query.eq(Quiz::getStatus, "PUBLISHED");
            studentClassIds = classMemberMapper.selectList(new LambdaQueryWrapper<ClassMember>()
                    .eq(ClassMember::getUserId, userId))
                .stream()
                .map(ClassMember::getClassId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        } else {
            throw new BizException(403, "无权访问该课程测验");
        }
        List<Quiz> quizzes = quizMapper.selectList(query);
        if (studentClassIds != null) {
            java.util.Set<Long> allowedClassIds = studentClassIds;
            quizzes = quizzes.stream()
                .filter(q -> q.getClassId() == null || allowedClassIds.contains(q.getClassId()))
                .toList();
        }
        return quizzes.stream().map(q -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", q.getId());
            m.put("title", q.getTitle());
            m.put("status", q.getStatus());
            m.put("sectionId", q.getSectionId());
            m.put("durationMinutes", q.getDurationMinutes());
            m.put("startAt", q.getStartAt());
            m.put("endAt", q.getEndAt());
            long count = questionMapper.selectCount(new LambdaQueryWrapper<QuizQuestion>().eq(QuizQuestion::getQuizId, q.getId()));
            m.put("questionCount", count);
            return m;
        }).collect(Collectors.toList());
    }

    public List<Map<String, Object>> getResults(Long operatorId, boolean isAdmin, Long quizId) {
        Quiz quiz = quizMapper.selectById(quizId);
        if (quiz == null) throw new BizException(404, "测验不存在");
        assertTeacherCanManageQuiz(operatorId, isAdmin, quiz);
        List<QuizAttempt> attempts = attemptMapper.selectList(
            new LambdaQueryWrapper<QuizAttempt>()
                .eq(QuizAttempt::getQuizId, quizId)
                .in(QuizAttempt::getStatus, List.of("SUBMITTED", "PENDING_REVIEW"))
                .orderByDesc(QuizAttempt::getSubmittedAt));
        return attempts.stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("userId", a.getUserId());
            m.put("attemptId", a.getId());
            m.put("score", a.getScore());
            m.put("status", a.getStatus());
            m.put("answers", a.getAnswers());
            m.put("feedback", a.getFeedback());
            m.put("submittedAt", a.getSubmittedAt());
            return m;
        }).collect(Collectors.toList());
    }

    @Transactional
    public QuizAttempt gradeAttempt(Long operatorId, boolean isAdmin, Long attemptId, Integer score, String feedback,
                                    Map<Long, Integer> questionScores) {
        QuizAttempt attempt = attemptMapper.selectById(attemptId);
        if (attempt == null) throw new BizException(404, "答卷不存在");
        Quiz quiz = quizMapper.selectById(attempt.getQuizId());
        if (quiz == null) throw new BizException(404, "测验不存在");
        assertTeacherCanManageQuiz(operatorId, isAdmin, quiz);
        if (!"PENDING_REVIEW".equals(attempt.getStatus())) throw new BizException(400, "该答卷不在待批阅状态");
        List<QuizQuestion> questions = questionMapper.selectList(new LambdaQueryWrapper<QuizQuestion>().eq(QuizQuestion::getQuizId, quiz.getId()));
        long maxScore = questions.stream().mapToLong(q -> q.getScore() == null ? 0 : q.getScore()).sum();
        if (score == null || score < 0 || score > maxScore) throw new BizException(400, "批阅分数超出测验总分范围");
        if (questionScores != null) {
            java.util.Set<Long> shortQuestionIds = questions.stream()
                .filter(q -> "SHORT".equals(normalizeQuestionType(q.getType())))
                .map(QuizQuestion::getId).collect(Collectors.toSet());
            if (!questionScores.keySet().equals(shortQuestionIds)) {
                throw new BizException(400, "逐题分数必须且只能包含本测验的全部简答题");
            }
            long shortTotal = 0;
            for (QuizQuestion q : questions) {
                if (!"SHORT".equals(normalizeQuestionType(q.getType()))) continue;
                Integer qScore = questionScores.get(q.getId());
                if (qScore == null || qScore < 0 || qScore > (q.getScore() == null ? 0 : q.getScore())) {
                    throw new BizException(400, "简答题分数超出题目范围");
                }
                shortTotal += qScore;
            }
            if (shortTotal + (attempt.getScore() == null ? 0 : attempt.getScore()) != score) {
                throw new BizException(400, "答卷总分必须等于客观题得分与简答题得分之和");
            }
        }
        attempt.setScore(score);
        attempt.setFeedback(feedback == null ? null : feedback.trim());
        attempt.setGradedBy(operatorId);
        attempt.setGradedAt(LocalDateTime.now());
        if (attemptMapper.updateGrade(attempt) != 1) {
            throw new BizException(409, "答卷已被批阅，请刷新后查看结果");
        }
        if (questionScores != null) knowledgeMasteryService.recordQuizReview(attempt.getUserId(), quiz, questions, questionScores);
        return attemptMapper.selectById(attemptId);
    }

    private int autoGrade(Long quizId, Map<String, Object> answers) {
        List<QuizQuestion> questions = questionMapper.selectList(
            new LambdaQueryWrapper<QuizQuestion>().eq(QuizQuestion::getQuizId, quizId));
        int total = 0;
        for (QuizQuestion q : questions) {
            if ("SHORT".equals(q.getType())) continue;
            Object studentAnswer = answers.get(String.valueOf(q.getId()));
            if (studentAnswer == null) continue;
            String correctJson = q.getAnswer();
            if (correctJson == null) continue;
            try {
                String type = normalizeQuestionType(q.getType());
                if ("SINGLE".equals(type)) {
                    String correct = objectMapper.readValue(correctJson, String.class);
                    if (correct.equals(String.valueOf(studentAnswer))) total += q.getScore();
                } else if ("MULTI".equals(type)) {
                    List<String> correct = objectMapper.readValue(correctJson, new TypeReference<>() {});
                    List<String> student = toStringList(studentAnswer);
                    if (hasNoDuplicates(student) && correct.size() == student.size() && correct.containsAll(student)) total += q.getScore();
                }
            } catch (Exception ignored) {
                // FUNC-014 FIX: 补充日志记录
                log.warn("[QUIZ] Failed to parse answer for question {}", q.getId());
            }
        }
        return total;
    }

    private Map<String, Object> toQuestionView(QuizQuestion q, boolean includeAnswer) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", q.getId());
        item.put("quizId", q.getQuizId());
        item.put("type", q.getType());
        item.put("content", q.getContent());
        item.put("options", q.getOptions());
        item.put("score", q.getScore());
        item.put("sort", q.getSort());
        if (includeAnswer) {
            item.put("answer", q.getAnswer());
        }
        return item;
    }

    private void assertTeacherCanManageQuiz(Long operatorId, boolean isAdmin, Quiz quiz) {
        if (quiz.getCourseId() != null) {
            assertTeacherCanManageCourse(operatorId, isAdmin, quiz.getCourseId());
            return;
        }
        if (!isAdmin && !Objects.equals(operatorId, quiz.getCreatedBy())) {
            throw new BizException(403, "无权操作该测验");
        }
    }

    private void assertTeacherCanManageCourse(Long operatorId, boolean isAdmin, Long courseId) {
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        if (!isAdmin && !Objects.equals(operatorId, course.getTeacherId())) {
            throw new BizException(403, "无权操作该课程");
        }
    }

    private void assertStudentCanAccessQuiz(Long userId, Quiz quiz) {
        if (quiz.getCourseId() != null) {
            Course course = courseMapper.selectById(quiz.getCourseId());
            if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
                throw new BizException(403, "课程未发布或已下架，无法访问测验");
            }
        }
        if (quiz.getClassId() != null) {
            Long count = classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
                .eq(ClassMember::getClassId, quiz.getClassId())
                .eq(ClassMember::getUserId, userId));
            if (count == null || count == 0) {
                throw new BizException(403, "未加入该班级，无法访问测验");
            }
            return;
        }
        assertStudentEnrolled(userId, quiz.getCourseId());
    }

    private void assertStudentEnrolled(Long userId, Long courseId) {
        if (courseId == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
            throw new BizException(403, "课程未发布或已下架，无法访问");
        }
        Long count = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, userId)
            .eq(Enroll::getCourseId, courseId));
        if (count == null || count == 0) {
            throw new BizException(403, "请先加入课程后再访问");
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> toStringList(Object obj) {
        if (obj instanceof List<?> list) return list.stream().map(Object::toString).collect(Collectors.toList());
        return List.of(String.valueOf(obj));
    }

    private String toJson(Object obj) {
        if (obj == null) return null;
        if (obj instanceof String s && looksLikeJson(s)) return s;
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            throw new BizException(400, "答案格式不正确");
        }
    }

    private String questionJson(Object obj) {
        if (obj == null) return null;
        try {
            if (obj instanceof String value && looksLikeJson(value)) {
                return objectMapper.writeValueAsString(objectMapper.reader()
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(value));
            }
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new BizException(400, "题目选项或答案JSON格式不正确");
        }
    }

    private boolean looksLikeJson(String value) {
        if (value == null) return false;
        String trimmed = value.trim();
        return trimmed.startsWith("{")
            || trimmed.startsWith("[")
            || trimmed.startsWith("\"")
            || "true".equals(trimmed)
            || "false".equals(trimmed)
            || "null".equals(trimmed);
    }

    private Long toLong(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Number number) return number.longValue();
        try {
            return Long.parseLong(obj.toString().trim());
        } catch (NumberFormatException ex) {
            throw new BizException(400, "数字参数格式不正确");
        }
    }

    private LocalDateTime parseDateTime(Object obj) {
        if (obj == null || obj.toString().isBlank()) return null;
        try {
            return LocalDateTime.parse(obj.toString().trim());
        } catch (RuntimeException ex) {
            throw new BizException(400, "时间参数格式应为 yyyy-MM-ddTHH:mm:ss");
        }
    }

    private void assertWithinQuizWindow(Quiz quiz, LocalDateTime now) {
        if (quiz.getStartAt() != null && now.isBefore(quiz.getStartAt())) throw new BizException(400, "测验尚未开始");
        if (quiz.getEndAt() != null && now.isAfter(quiz.getEndAt())) throw new BizException(400, "测验已结束");
    }

    private void validateAnswerKeys(List<QuizQuestion> questions, Map<String, Object> answers) {
        if (answers == null) throw new BizException(400, "答案不能为空");
        java.util.Set<String> ids = questions.stream().map(q -> String.valueOf(q.getId())).collect(Collectors.toSet());
        if (answers.keySet().stream().anyMatch(key -> !ids.contains(String.valueOf(key)))) {
            throw new BizException(400, "答案包含不属于该测验的题目");
        }
    }

    private boolean hasNoDuplicates(List<String> values) {
        return values.size() == new java.util.HashSet<>(values).size();
    }

    private int toInt(Object obj, int defaultValue) {
        if (obj == null) return defaultValue;
        try {
            if (!(obj instanceof Number) && !(obj instanceof String)) throw new ArithmeticException();
            return new java.math.BigDecimal(obj.toString().trim()).intValueExact();
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new BizException(400, "数字参数必须是支持范围内的整数");
        }
    }

    private String normalizeQuestionType(Object rawType) {
        if (rawType == null) return "SINGLE";
        return switch (rawType.toString().trim().toLowerCase()) {
            case "multi", "multiple", "multiple_choice", "multiple-choice", "multi_choice", "multi-choice",
                 "checkbox" -> "MULTI";
            case "short", "text", "essay", "qa", "qna", "open", "open_answer", "short_answer" -> "SHORT";
            case "judge", "truefalse", "true_false", "true-false", "boolean" -> "SINGLE";
            default -> "SINGLE";
        };
    }
}
