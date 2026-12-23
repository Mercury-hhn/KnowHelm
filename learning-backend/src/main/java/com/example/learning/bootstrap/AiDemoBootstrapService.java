package com.example.learning.bootstrap;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.CourseAiProfile;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseAiProfileMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.knowledge.service.KnowledgeGraphService;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.entity.KnowledgePoint;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.KnowledgePointMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.mapper.UserProfileMapper;
import com.example.learning.modules.profile.service.ProfileService;
import com.example.learning.modules.rag.model.KnowledgeAssetView;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@ConditionalOnProperty(name = "demo.ai-bootstrap.enabled", havingValue = "true")
public class AiDemoBootstrapService {

    private static final Long TEACHER_ID = 2L;
    private static final Long ACTIVE_STUDENT_ID = 4L;
    private static final Long RISK_STUDENT_ID = 5L;
    private static final Long MEDIUM_STUDENT_ID = 8L;
    private static final String COURSE_TITLE = "生成式AI教学应用实战";

    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;
    private final ResourceMapper resourceMapper;
    private final CourseAiProfileMapper courseAiProfileMapper;
    private final EnrollMapper enrollMapper;
    private final ProgressMapper progressMapper;
    private final StudySessionMapper studySessionMapper;
    private final WrongQuestionMapper wrongQuestionMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final UserProfileMapper userProfileMapper;
    private final ProfileService profileService;
    private final KnowledgeAssetService knowledgeAssetService;
    private final KnowledgeMasteryService knowledgeMasteryService;
    private final InnovationMetricService innovationMetricService;
    private final JdbcTemplate jdbcTemplate;
    private final KnowledgeGraphService knowledgeGraphService;

    public AiDemoBootstrapService(CourseMapper courseMapper,
                                  SectionMapper sectionMapper,
                                  ResourceMapper resourceMapper,
                                  CourseAiProfileMapper courseAiProfileMapper,
                                  EnrollMapper enrollMapper,
                                  ProgressMapper progressMapper,
                                  StudySessionMapper studySessionMapper,
                                  WrongQuestionMapper wrongQuestionMapper,
                                  KnowledgePointMapper knowledgePointMapper,
                                  UserProfileMapper userProfileMapper,
                                  ProfileService profileService,
                                  ObjectProvider<KnowledgeAssetService> knowledgeAssetServiceProvider,
                                  KnowledgeMasteryService knowledgeMasteryService,
                                  InnovationMetricService innovationMetricService,
                                  JdbcTemplate jdbcTemplate,
                                  ObjectProvider<KnowledgeGraphService> knowledgeGraphServiceProvider) {
        this.courseMapper = courseMapper;
        this.sectionMapper = sectionMapper;
        this.resourceMapper = resourceMapper;
        this.courseAiProfileMapper = courseAiProfileMapper;
        this.enrollMapper = enrollMapper;
        this.progressMapper = progressMapper;
        this.studySessionMapper = studySessionMapper;
        this.wrongQuestionMapper = wrongQuestionMapper;
        this.knowledgePointMapper = knowledgePointMapper;
        this.userProfileMapper = userProfileMapper;
        this.profileService = profileService;
        this.knowledgeAssetService = knowledgeAssetServiceProvider.getIfAvailable();
        this.knowledgeMasteryService = knowledgeMasteryService;
        this.innovationMetricService = innovationMetricService;
        this.jdbcTemplate = jdbcTemplate;
        this.knowledgeGraphService = knowledgeGraphServiceProvider.getIfAvailable();
    }

    public void bootstrap() {
        Long existingCourseId = findExistingCourseId();
        if (existingCourseId != null) {
            deleteExistingDemoData(existingCourseId);
        }

        Course course = createCourse();
        List<Section> sections = createSections(course.getId());
        createCourseAiProfile(course.getId(), sections);
        Map<String, Resource> resources = createResources(course.getId(), sections);
        createEnrollments(course.getId());
        createKnowledgePoints(course.getId(), sections);
        createProgressAndSessions(course.getId(), sections, resources);
        createWrongQuestions(course.getId());
        ingestKnowledgeAssets(resources);
        extractKnowledgeGraph(course.getId());
        refreshProfiles();
        markRiskStudent();
        seedInnovationEvents(course.getId(), sections);
        logSummary(course.getId());
    }

    private Long findExistingCourseId() {
        Course course = courseMapper.selectOne(new LambdaQueryWrapper<Course>()
            .eq(Course::getTitle, COURSE_TITLE)
            .eq(Course::getTeacherId, TEACHER_ID)
            .last("LIMIT 1"));
        return course == null ? null : course.getId();
    }

    @Transactional
    protected void deleteExistingDemoData(Long courseId) {
        jdbcTemplate.update("DELETE FROM knowledge_relation WHERE source_id IN (SELECT id FROM knowledge_entity WHERE course_id = ?) OR target_id IN (SELECT id FROM knowledge_entity WHERE course_id = ?)", courseId, courseId);
        jdbcTemplate.update("DELETE FROM knowledge_entity WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM knowledge_mastery_event WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM knowledge_mastery WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM innovation_metric_event WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM qa_chunk WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM knowledge_asset WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM podcast WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM wrong_question WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM quiz_attempt WHERE quiz_id IN (SELECT id FROM quiz WHERE course_id = ?)", courseId);
        jdbcTemplate.update("DELETE FROM quiz_question WHERE quiz_id IN (SELECT id FROM quiz WHERE course_id = ?)", courseId);
        jdbcTemplate.update("DELETE FROM quiz WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM study_session WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM progress WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM enroll WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM course_ai_profile WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM knowledge_point WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM resource WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM section WHERE course_id = ?", courseId);
        jdbcTemplate.update("DELETE FROM course WHERE id = ?", courseId);
    }

    private Course createCourse() {
        Course course = new Course();
        course.setTitle(COURSE_TITLE);
        course.setDescription("围绕大模型、RAG、证据链与学习分析构建真实教学场景，供 AI 助手、播客、出题与教师干预链路联调。");
        course.setCover("/covers/generative-ai-teaching.jpg");
        course.setTags("生成式AI,RAG,知识图谱,学习分析");
        course.setTeacherId(TEACHER_ID);
        course.setStatus(1);
        course.setViewCount(320);
        course.setEnrollCount(3);
        course.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(course);
        return course;
    }

    private List<Section> createSections(Long courseId) {
        List<String> titles = List.of(
            "第1章 大模型基础与提示工程",
            "第2章 向量检索与 RAG 流程",
            "第3章 证据链回答与知识图谱",
            "第4章 学习画像、掌握度与教师干预"
        );
        List<Section> sections = new ArrayList<>();
        for (int i = 0; i < titles.size(); i++) {
            Section section = new Section();
            section.setCourseId(courseId);
            section.setTitle(titles.get(i));
            section.setSort(i + 1);
            section.setCreatedAt(LocalDateTime.now());
            sectionMapper.insert(section);
            sections.add(section);
        }
        return sections;
    }

    private void createCourseAiProfile(Long courseId, List<Section> sections) {
        CourseAiProfile profile = new CourseAiProfile();
        profile.setCourseId(courseId);
        profile.setEnabled(true);
        profile.setPersonaName("AI 教学助教");
        profile.setPersonaDescription("擅长把抽象的大模型与教学系统能力拆成可执行步骤，并优先引用课程证据作答。");
        profile.setTone("冷静、结构化、面向学习任务");
        profile.setExpertiseLevel(88);
        profile.setFriendlinessLevel(72);
        profile.setCitationPreference(92);
        profile.setKnowledgeOutline(String.join("\n", sections.stream().map(Section::getTitle).toList()));
        profile.setResponseGuidelines("先给结论，再解释原因，最后给复习建议；涉及课程资料时优先引用资源与知识图谱。");
        profile.setSampleQuestions("""
            1. 为什么 RAG 不能只靠相似度检索？
            2. 证据链回答和普通问答相比最大的差异是什么？
            3. 教师干预 Copilot 为什么需要学习画像与掌握度同时参与？
            """);
        profile.setCreatedAt(LocalDateTime.now());
        profile.setUpdatedAt(LocalDateTime.now());
        courseAiProfileMapper.insert(profile);
    }

    private Map<String, Resource> createResources(Long courseId, List<Section> sections) {
        Map<String, Resource> resources = new LinkedHashMap<>();
        for (int i = 0; i < sections.size(); i++) {
            Section section = sections.get(i);
            Resource resource = new Resource();
            resource.setCourseId(courseId);
            resource.setSectionId(section.getId());
            resource.setType("mp4");
            resource.setUrl("/demo/ai-teaching/section-" + (i + 1) + ".mp4");
            resource.setSize(90_000_000L + (i * 5_000_000L));
            resource.setCreatedAt(LocalDateTime.now());
            resourceMapper.insert(resource);
            resources.put("section-" + (i + 1), resource);
        }
        return resources;
    }

    private void createEnrollments(Long courseId) {
        for (Long userId : List.of(ACTIVE_STUDENT_ID, RISK_STUDENT_ID, MEDIUM_STUDENT_ID)) {
            Enroll enroll = new Enroll();
            enroll.setUserId(userId);
            enroll.setCourseId(courseId);
            enroll.setCreatedAt(LocalDateTime.now());
            enrollMapper.insert(enroll);
        }
    }

    private void createKnowledgePoints(Long courseId, List<Section> sections) {
        List<List<KnowledgePointSeed>> pointSeeds = List.of(
            List.of(
                new KnowledgePointSeed("系统提示词", "用于规定模型角色、边界与输出约束。", 2, 18, 1),
                new KnowledgePointSeed("少样本提示", "通过示例让模型学习回答格式与决策规则。", 3, 20, 2)
            ),
            List.of(
                new KnowledgePointSeed("向量检索", "把文本转成嵌入向量后进行相似度召回。", 3, 22, 1),
                new KnowledgePointSeed("重排", "对候选片段再次评分，保证高相关内容优先进入上下文。", 4, 18, 2)
            ),
            List.of(
                new KnowledgePointSeed("证据链", "回答时显式展示来源片段与知识实体。", 3, 20, 1),
                new KnowledgePointSeed("知识图谱", "把课程概念、关系和资源入口组织成结构化网络。", 4, 24, 2)
            ),
            List.of(
                new KnowledgePointSeed("知识点掌握度", "综合学习行为与测验结果评估知识点状态。", 4, 24, 1),
                new KnowledgePointSeed("教师干预 Copilot", "根据风险原因与薄弱点给教师输出干预建议。", 4, 20, 2)
            )
        );

        for (int i = 0; i < sections.size(); i++) {
            Section section = sections.get(i);
            for (KnowledgePointSeed seed : pointSeeds.get(i)) {
                KnowledgePoint point = new KnowledgePoint();
                point.setCourseId(courseId);
                point.setSectionId(section.getId());
                point.setName(seed.name());
                point.setDescription(seed.description());
                point.setDifficulty(seed.difficulty());
                point.setEstimatedMinutes(seed.estimatedMinutes());
                point.setTags("AI教学,课程演示");
                point.setSort(seed.sort());
                point.setCreatedAt(LocalDateTime.now());
                knowledgePointMapper.insert(point);
            }
        }
    }

    private void createProgressAndSessions(Long courseId, List<Section> sections, Map<String, Resource> resources) {
        LocalDateTime now = LocalDateTime.now();
        createProgress(ACTIVE_STUDENT_ID, courseId, sections.get(0).getId(), 100, now.minusDays(2));
        createProgress(ACTIVE_STUDENT_ID, courseId, sections.get(1).getId(), 85, now.minusHours(6));
        createProgress(ACTIVE_STUDENT_ID, courseId, sections.get(2).getId(), 70, now.minusHours(4));
        createProgress(RISK_STUDENT_ID, courseId, sections.get(0).getId(), 40, now.minusDays(19));
        createProgress(RISK_STUDENT_ID, courseId, sections.get(1).getId(), 20, now.minusDays(18));
        createProgress(MEDIUM_STUDENT_ID, courseId, sections.get(0).getId(), 95, now.minusDays(3));
        createProgress(MEDIUM_STUDENT_ID, courseId, sections.get(3).getId(), 55, now.minusHours(26));

        insertStudySession(ACTIVE_STUDENT_ID, courseId, sections.get(0).getId(), resources.get("section-1").getId(), "course", 2700, now.minusDays(2), now.minusDays(2).plusMinutes(45));
        insertStudySession(ACTIVE_STUDENT_ID, courseId, sections.get(1).getId(), resources.get("section-2").getId(), "assistant", 1800, now.minusHours(8), now.minusHours(7).plusMinutes(30));
        insertStudySession(ACTIVE_STUDENT_ID, courseId, sections.get(2).getId(), resources.get("section-3").getId(), "course", 2100, now.minusHours(5), now.minusHours(5).plusMinutes(35));

        insertStudySession(RISK_STUDENT_ID, courseId, sections.get(0).getId(), resources.get("section-1").getId(), "course", 1500, now.minusDays(20), now.minusDays(20).plusMinutes(25));
        insertStudySession(RISK_STUDENT_ID, courseId, sections.get(1).getId(), resources.get("section-2").getId(), "course", 900, now.minusDays(18), now.minusDays(18).plusMinutes(15));

        insertStudySession(MEDIUM_STUDENT_ID, courseId, sections.get(0).getId(), resources.get("section-1").getId(), "course", 2400, now.minusDays(4), now.minusDays(4).plusMinutes(40));
        insertStudySession(MEDIUM_STUDENT_ID, courseId, sections.get(3).getId(), resources.get("section-4").getId(), "course", 1800, now.minusDays(1), now.minusDays(1).plusMinutes(30));
    }

    private void createProgress(Long userId, Long courseId, Long sectionId, int progressValue, LocalDateTime lastLearnAt) {
        Progress progress = new Progress();
        progress.setUserId(userId);
        progress.setCourseId(courseId);
        progress.setSectionId(sectionId);
        progress.setProgress(progressValue);
        progress.setLastLearnAt(lastLearnAt);
        progressMapper.insert(progress);
    }

    private void insertStudySession(Long userId,
                                    Long courseId,
                                    Long sectionId,
                                    Long resourceId,
                                    String source,
                                    int durationSeconds,
                                    LocalDateTime startAt,
                                    LocalDateTime endAt) {
        StudySession session = new StudySession();
        session.setUserId(userId);
        session.setCourseId(courseId);
        session.setSectionId(sectionId);
        session.setResourceId(resourceId);
        session.setSource(source);
        session.setStatus(StudySessionStatus.COMPLETED);
        session.setStartAt(startAt);
        session.setEndAt(endAt);
        session.setDurationSeconds(durationSeconds);
        session.setCreatedAt(LocalDateTime.now());
        session.setUpdatedAt(LocalDateTime.now());
        studySessionMapper.insert(session);
        knowledgeMasteryService.recordStudySession(session);
    }

    private void createWrongQuestions(Long courseId) {
        WrongQuestion wrongQuestion = buildWrongQuestion(
            RISK_STUDENT_ID,
            courseId,
            "为什么向量检索之后还需要重排？请结合召回噪声和上下文窗口解释。",
            "因为向量检索只负责召回候选，重排负责把最相关的片段放到前面，降低无关上下文。",
            "只要相似度够高就不需要重排",
            "向量检索与重排是两个不同阶段。"
        );
        wrongQuestionMapper.insert(wrongQuestion);
        knowledgeMasteryService.recordWrongQuestionAdded(wrongQuestion);

        WrongQuestion second = buildWrongQuestion(
            RISK_STUDENT_ID,
            courseId,
            "证据链回答为什么要同时展示 rag chunk 和 knowledge entity？",
            "因为片段负责提供原文依据，实体负责提供结构化概念入口，两者结合更利于核验。",
            "展示原文片段就够了",
            "证据链回答强调可核验与可追踪。"
        );
        wrongQuestionMapper.insert(second);
        knowledgeMasteryService.recordWrongQuestionAdded(second);
        second.setMastered(Boolean.TRUE);
        second.setReviewCount(1);
        second.setLastReviewedAt(LocalDateTime.now().minusDays(2));
        wrongQuestionMapper.updateById(second);
        knowledgeMasteryService.recordWrongQuestionMastery(second, true);
    }

    private WrongQuestion buildWrongQuestion(Long userId,
                                             Long courseId,
                                             String questionContent,
                                             String correctAnswer,
                                             String userAnswer,
                                             String explanation) {
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setUserId(userId);
        wrongQuestion.setCourseId(courseId);
        wrongQuestion.setAssignmentId(null);
        wrongQuestion.setQuestionContent(questionContent);
        wrongQuestion.setCorrectAnswer(correctAnswer);
        wrongQuestion.setUserAnswer(userAnswer);
        wrongQuestion.setExplanation(explanation);
        wrongQuestion.setMastered(Boolean.FALSE);
        wrongQuestion.setReviewCount(0);
        wrongQuestion.setCreatedAt(LocalDateTime.now().minusDays(3));
        wrongQuestion.setLastReviewedAt(LocalDateTime.now().minusDays(3));
        return wrongQuestion;
    }

    private void ingestKnowledgeAssets(Map<String, Resource> resources) {
        if (knowledgeAssetService == null) {
            log.warn("[DEMO][AI_BOOTSTRAP] knowledge asset service unavailable, skip ingestion");
            return;
        }
        for (Map.Entry<String, Resource> entry : resources.entrySet()) {
            String title = switch (entry.getKey()) {
                case "section-1" -> "大模型基础与提示工程课程字幕";
                case "section-2" -> "向量检索与 RAG 流程课程字幕";
                case "section-3" -> "证据链回答与知识图谱课程字幕";
                default -> "学习画像与教师干预课程字幕";
            };
            String transcript = readDemoText("demo/ai-course/" + entry.getKey() + "-transcript.md");
            knowledgeAssetService.ingestResourceTranscript(entry.getValue().getId(), TEACHER_ID, title, transcript);
        }
    }

    private void extractKnowledgeGraph(Long courseId) {
        if (knowledgeGraphService == null || knowledgeAssetService == null) {
            return;
        }
        List<KnowledgeAssetView> assets = knowledgeAssetService.listAssets(courseId, null, null, null);
        for (KnowledgeAssetView asset : assets) {
            if (!"READY".equalsIgnoreCase(asset.status())) {
                continue;
            }
            try {
                String text = knowledgeAssetService.loadAssetText(asset.id());
                KnowledgeGraphService.EntityExtractionResult result = knowledgeGraphService.extractEntities(courseId, text);
                if (result == null || result.mock() || result.entities() == null || result.entities().isEmpty()) {
                    continue;
                }
                knowledgeGraphService.saveEntities(
                    courseId,
                    result.entities(),
                    result.relations(),
                    result.mock(),
                    result.extractionToken(),
                    asset.sectionId(),
                    asset.resourceId()
                );
            } catch (Exception ex) {
                log.warn("[DEMO][AI_BOOTSTRAP] knowledge graph extract skipped | asset={} | msg={}", asset.id(), ex.getMessage());
            }
        }
    }

    private void refreshProfiles() {
        for (Long userId : List.of(ACTIVE_STUDENT_ID, RISK_STUDENT_ID, MEDIUM_STUDENT_ID)) {
            profileService.refreshUserProfileSnapshot(userId);
        }
        profileService.refreshTeacherProfileSnapshot(TEACHER_ID);
    }

    private void markRiskStudent() {
        UserProfile profile = userProfileMapper.selectOne(new LambdaQueryWrapper<UserProfile>()
            .eq(UserProfile::getUserId, RISK_STUDENT_ID)
            .last("LIMIT 1"));
        if (profile == null) {
            return;
        }
        profile.setLastActiveAt(LocalDateTime.now().minusDays(18));
        profile.setWeakTopics("[\"向量检索\",\"证据链\"]");
        profile.setRiskFlags("低活跃,重排理解薄弱");
        profile.setLearningMotivation("目标感不稳定，容易中断复习");
        profile.setUpdatedAt(LocalDateTime.now());
        userProfileMapper.updateById(profile);
    }

    private void seedInnovationEvents(Long courseId, List<Section> sections) {
        innovationMetricService.recordCourseEvent(ACTIVE_STUDENT_ID, courseId, "assistant", "chat");
        innovationMetricService.recordCourseEvent(ACTIVE_STUDENT_ID, courseId, "assistant", "chat");
        innovationMetricService.recordCourseEvent(MEDIUM_STUDENT_ID, courseId, "podcast", "draft");
        innovationMetricService.recordSectionEvent(null, sections.get(1).getId(), "quiz_generation", "generate");
        innovationMetricService.recordTeacherEvent(TEACHER_ID, "teacher_copilot", "view");
    }

    private void logSummary(Long courseId) {
        Long assetCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM knowledge_asset WHERE course_id = ?", Long.class, courseId);
        Long chunkCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM qa_chunk WHERE course_id = ?", Long.class, courseId);
        Long entityCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM knowledge_entity WHERE course_id = ?", Long.class, courseId);
        Long masteryCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM knowledge_mastery WHERE course_id = ?", Long.class, courseId);
        Long eventCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM innovation_metric_event WHERE course_id = ?", Long.class, courseId);
        log.info("[DEMO][AI_BOOTSTRAP] course={} assets={} chunks={} entities={} mastery={} innovationEvents={}",
            courseId, safeLong(assetCount), safeLong(chunkCount), safeLong(entityCount), safeLong(masteryCount), safeLong(eventCount));
    }

    private String readDemoText(String path) {
        try (InputStream inputStream = new org.springframework.core.io.ClassPathResource(path).getInputStream()) {
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("读取 demo 课程文本失败: " + path, ex);
        }
    }

    private long safeLong(Long value) {
        return value == null ? 0L : value;
    }

    private record KnowledgePointSeed(String name, String description, int difficulty, int estimatedMinutes, int sort) {
    }
}
