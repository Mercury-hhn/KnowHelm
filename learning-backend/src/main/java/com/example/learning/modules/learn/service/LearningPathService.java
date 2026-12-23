package com.example.learning.modules.learn.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.ai.AiService;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.KnowledgePoint;
import com.example.learning.modules.learn.entity.LearningPath;
import com.example.learning.modules.learn.entity.LearningPathProgress;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.mapper.KnowledgePointMapper;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.learn.mapper.LearningPathProgressMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.knowledge.entity.KnowledgeRelation;
import com.example.learning.modules.knowledge.mapper.KnowledgeRelationMapper;
import com.example.learning.modules.learn.model.LearningPathClientItemView;
import com.example.learning.modules.learn.model.LearningPathClientView;
import com.example.learning.modules.learn.model.LearningPathDetailView;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.service.ProfileService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 学习路径推荐服务。
 * P0-7 FIX: AI calls made async to prevent blocking
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LearningPathService {

    private final LearningPathMapper pathMapper;
    private final LearningPathProgressMapper progressMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final SectionMapper sectionMapper;
    private final ProgressMapper learnProgressMapper;
    private final ProfileService profileService;
    private final AiService aiService;
    private final ObjectMapper objectMapper;
    private final KnowledgeRelationMapper knowledgeRelationMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final LearningPathRerankWriter rerankWriter;

    /**
     * 获取或生成用户的学习路径推荐。
     */
    @Transactional
    public LearningPath getOrRecommend(Long userId, Long courseId) {
        // 1. 先查找现有路径
        LearningPath existing = pathMapper.findByUserAndCourse(userId, courseId);
        if (existing != null) {
            return existing;
        }

        // 2. 生成新路径
        return generatePath(userId, courseId);
    }

    /**
     * 生成AI推荐的学习路径。
     */
    @Transactional
    public LearningPath generatePath(Long userId, Long courseId) {
        // 1. 获取用户画像
        UserProfile profile = profileService.getOrCreateUserProfile(userId);

        // 2. 获取课程章节
        List<Section> sections = sectionMapper.selectList(
            new LambdaQueryWrapper<Section>()
                .eq(Section::getCourseId, courseId)
                .orderByAsc(Section::getSort)
        );

        if (sections.isEmpty()) {
            return buildEmptyPath(userId, courseId);
        }

        // 3. 获取知识点
        List<KnowledgePoint> points = knowledgePointMapper.findByCourse(courseId);

        // 4. 获取已完成进度
        List<Progress> completed = learnProgressMapper.selectList(
            new LambdaQueryWrapper<Progress>()
                .eq(Progress::getUserId, userId)
                .eq(Progress::getCourseId, courseId)
        );
        Set<Long> completedSectionIds = completed.stream()
            .filter(p -> p.getProgress() != null && p.getProgress() >= 80)
            .map(Progress::getSectionId)
            .collect(Collectors.toSet());

        // 5. 构建路径节点
        List<PathNode> nodes = buildPathNodes(sections, points, completedSectionIds);

        // 6. AI重排（如果可用）
        // P0-7 FIX: AI call made async to prevent blocking - save path immediately with default order
        // and update asynchronously
        String aiReason = null;
        Double aiConfidence = null;

        // 7. 保存路径
        LearningPath path = new LearningPath();
        path.setUserId(userId);
        path.setCourseId(courseId);
        path.setPathType("AI_RECOMMENDED");
        path.setPathData(toJson(nodes));
        path.setTotalPoints(nodes.size());
        path.setCompletedPoints((int) nodes.stream().filter(n -> n.completed).count());
        path.setAiReason(aiReason);
        path.setAiConfidence(aiConfidence);
        path.setStatus("ACTIVE");
        path.setStartedAt(LocalDateTime.now());
        path.setCreatedAt(LocalDateTime.now());
        path.setUpdatedAt(LocalDateTime.now());
        pathMapper.abandonActiveByUserAndCourse(userId, courseId);
        pathMapper.insertPath(path);

        // 8. 初始化进度节点
        for (int i = 0; i < nodes.size(); i++) {
            PathNode node = nodes.get(i);
            LearningPathProgress prog = new LearningPathProgress();
            prog.setPathId(path.getId());
            prog.setSectionId(node.sectionId);
            prog.setKnowledgePointId(node.knowledgePointId);
            prog.setStatus(node.completed ? "COMPLETED" : "PENDING");
            prog.setCreatedAt(LocalDateTime.now());
            progressMapper.insert(prog);
        }

        // Dispatch only once the baseline path and all progress nodes commit.
        eventPublisher.publishEvent(new LearningPathRerankRequested(path.getId(), userId, courseId));

        return path;
    }

    /**
     * 转换为前端页面可直接渲染的数据结构。
     */
    public LearningPathClientView toClientView(LearningPath path) {
        if (path == null) {
            return new LearningPathClientView(
                null,
                null,
                null,
                null,
                List.of(),
                0,
                0,
                0,
                null,
                null,
                null
            );
        }

        List<PathNode> nodes = parsePathNodes(path.getPathData());
        int total = nodes.size();

        Map<Long, String> statusBySectionId = new HashMap<>();
        if (path.getId() != null) {
            try {
                List<LearningPathProgress> progressList = progressMapper.findByPath(path.getId());
                for (LearningPathProgress prog : progressList) {
                    if (prog.getSectionId() != null && prog.getStatus() != null) {
                        statusBySectionId.put(prog.getSectionId(), prog.getStatus());
                    }
                }
            } catch (Exception ex) {
                log.warn("[LearningPath] failed to load progress for client view pathId={}", path.getId(), ex);
            }
        }

        List<LearningPathClientItemView> pathItems = new ArrayList<>();
        int mastered = 0;
        for (int i = 0; i < nodes.size(); i++) {
            PathNode node = nodes.get(i);

            String clientStatus = node.completed ? "mastered" : "pending";
            if (node.sectionId != null) {
                String status = statusBySectionId.get(node.sectionId);
                if (status != null) {
                    if ("COMPLETED".equalsIgnoreCase(status)) {
                        clientStatus = "mastered";
                    } else if ("IN_PROGRESS".equalsIgnoreCase(status)) {
                        clientStatus = "in-progress";
                    } else if ("SKIPPED".equalsIgnoreCase(status)) {
                        clientStatus = "skipped";
                    } else {
                        clientStatus = "pending";
                    }
                }
            }
            if ("mastered".equals(clientStatus)) {
                mastered++;
            }
            pathItems.add(new LearningPathClientItemView(
                node.sectionId != null ? node.sectionId : (long) (i + 1),
                i + 1,
                node.title,
                node.type,
                clientStatus,
                node.difficulty,
                "预计 " + Math.max(node.estimatedMinutes, 0) + " 分钟",
                List.of()
            ));
        }

        int progressPercent = total == 0 ? 0 : (int) Math.round(mastered * 100.0 / total);

        return new LearningPathClientView(
            path.getId(),
            path.getCourseId(),
            path.getPathType(),
            path.getStatus(),
            pathItems,
            mastered,
            total,
            progressPercent,
            path.getAiReason(),
            path.getAiConfidence(),
            path.getUpdatedAt()
        );
    }

    /**
     * 更新路径节点进度。
     */
    @Transactional
    public void updateProgress(Long pathId, Long sectionId, String status, Integer score) {
        // Serialize progress changes with the short AI result merge, never with AI computation.
        LearningPath lockedPath = pathMapper.findByIdForUpdate(pathId);
        if (lockedPath == null) {
            throw new BizException(404, "路径不存在");
        }
        LearningPathProgress prog = progressMapper.selectOne(
            new LambdaQueryWrapper<LearningPathProgress>()
                .eq(LearningPathProgress::getPathId, pathId)
                .eq(LearningPathProgress::getSectionId, sectionId)
        );
        if (prog == null) {
            throw new BizException(404, "路径中不存在该章节进度");
        }

        prog.setStatus(status);
        prog.setScore(score);
        if ("COMPLETED".equals(status)) {
            prog.setCompletedAt(LocalDateTime.now());
        }
        if (progressMapper.updateProgressIfVersionMatches(prog) != 1) {
            throw new BizException(409, "学习进度已更新，请刷新后重试");
        }

        // 更新路径统计
        int completed = progressMapper.countCompletedByPath(pathId);
        LearningPath path = pathMapper.selectById(pathId);
        if (path != null) {
            path.setCompletedPoints(completed);
            path.setUpdatedAt(LocalDateTime.now());
            if (completed >= path.getTotalPoints()) {
                path.setStatus("COMPLETED");
                path.setCompletedAt(LocalDateTime.now());
            }
            pathMapper.updateProgressStats(path);
        }
    }

    /** HTTP callers must prove ownership before the existing progress transaction runs. */
    @Transactional
    public void updateProgress(Long pathId, Long userId, Long sectionId, String status, Integer score) {
        assertPathOwner(pathMapper.findByIdForUpdate(pathId), userId);
        updateProgress(pathId, sectionId, status, score);
    }

    /**
     * 获取用户所有活跃路径。
     */
    public List<LearningPath> getUserPaths(Long userId) {
        return pathMapper.findActiveByUser(userId);
    }

    /**
     * 更新路径节点结构：支持重排、新增、删除。
     * 保存后 path_type 变为 CUSTOM，原有进度记录保留（按 sectionId 对齐）。
     */
    @Transactional
    public LearningPath updateNodes(Long pathId, Long userId, List<Map<String, Object>> nodes) {
        LearningPath path = pathMapper.selectById(pathId);
        if (path == null) {
            throw new BizException(404, "学习路径不存在");
        }
        if (!Objects.equals(path.getUserId(), userId)) {
            throw new BizException(403, "无权编辑该路径");
        }
        List<PathNode> converted = new ArrayList<>();
        if (nodes != null) {
            for (Map<String, Object> item : nodes) {
                PathNode n = new PathNode();
                n.sectionId = toLong(item.get("sectionId"));
                n.knowledgePointId = toLong(item.get("knowledgePointId"));
                n.title = item.get("title") == null ? "" : String.valueOf(item.get("title"));
                n.type = item.get("type") == null ? "section" : String.valueOf(item.get("type"));
                Object diff = item.get("difficulty");
                if (diff instanceof Number num2) {
                    n.difficulty = num2.intValue();
                } else if (diff != null) {
                    try { n.difficulty = Integer.parseInt(diff.toString().trim()); }
                    catch (NumberFormatException ignored) { n.difficulty = 3; }
                } else {
                    n.difficulty = 3;
                }
                Object estimated = item.get("estimatedMinutes");
                n.estimatedMinutes = estimated instanceof Number num ? num.intValue() : 10;
                Object completed = item.get("completed");
                n.completed = completed instanceof Boolean b ? b : false;
                if (n.sectionId != null) {
                    Section section = sectionMapper.selectById(n.sectionId);
                    if (section == null || !Objects.equals(section.getCourseId(), path.getCourseId())) {
                        throw new BizException(400, "章节不属于该路径课程");
                    }
                }
                if (n.knowledgePointId != null) {
                    KnowledgePoint point = knowledgePointMapper.selectById(n.knowledgePointId);
                    if (point == null || !Objects.equals(point.getCourseId(), path.getCourseId())
                        || (n.sectionId != null && !Objects.equals(point.getSectionId(), n.sectionId))) {
                        throw new BizException(400, "知识点不属于该路径课程或章节");
                    }
                }
                converted.add(n);
            }
        }

        // P2-18 FIX: 验证知识点前置关系
        validatePrerequisites(converted);
        path.setPathData(toJson(converted));
        path.setPathType("CUSTOM");
        path.setTotalPoints(converted.size());
        path.setUpdatedAt(LocalDateTime.now());
        pathMapper.updateNodesJsonb(path);

        // 对齐进度：保留已有 sectionId 的 progress 记录
        java.util.Set<Long> keepSectionIds = converted.stream()
            .map(n -> n.sectionId)
            .filter(Objects::nonNull)
            .collect(java.util.stream.Collectors.toSet());
        List<LearningPathProgress> existing = progressMapper.selectList(
            new LambdaQueryWrapper<LearningPathProgress>().eq(LearningPathProgress::getPathId, pathId)
        );
        for (LearningPathProgress p : existing) {
            if (p.getSectionId() == null || !keepSectionIds.contains(p.getSectionId())) {
                progressMapper.deleteById(p.getId());
            }
        }
        java.util.Set<Long> existingSectionIds = existing.stream()
            .filter(p -> keepSectionIds.contains(p.getSectionId()))
            .map(LearningPathProgress::getSectionId)
            .collect(java.util.stream.Collectors.toSet());
        for (PathNode n : converted) {
            if (n.sectionId != null && !existingSectionIds.contains(n.sectionId)) {
                LearningPathProgress np = new LearningPathProgress();
                np.setPathId(pathId);
                np.setSectionId(n.sectionId);
                np.setKnowledgePointId(n.knowledgePointId);
                np.setStatus("PENDING");
                np.setTimeSpentSeconds(0);
                np.setCreatedAt(LocalDateTime.now());
                progressMapper.insert(np);
            }
        }

        return path;
    }

    private Long toLong(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.longValue();
        if (o instanceof String s && !s.isBlank()) {
            try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) {
                // FUNC-015 FIX: 补充异常日志
                log.warn("[LEARNING_PATH] Invalid number format: {}", s);
            }
        }
        return null;
    }

    /**
     * P2-18 FIX: 验证学习路径节点的前置关系
     * 确保所有前置知识点都在当前节点之前
     */
    private void validatePrerequisites(List<PathNode> nodes) {
        // 构建知识点ID到索引的映射
        Map<Long, Integer> kpIndexMap = new HashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            PathNode node = nodes.get(i);
            if (node.knowledgePointId != null) {
                kpIndexMap.put(node.knowledgePointId, i);
            }
        }

        // 检查每个知识点的前置关系
        for (int i = 0; i < nodes.size(); i++) {
            PathNode node = nodes.get(i);
            if (node.knowledgePointId == null) continue;

            // 查询该知识点的所有前置关系
            List<KnowledgeRelation> relations = knowledgeRelationMapper.selectList(
                new LambdaQueryWrapper<KnowledgeRelation>()
                    .eq(KnowledgeRelation::getTargetId, node.knowledgePointId)
                    .eq(KnowledgeRelation::getRelationType, "prerequisite")
            );

            // 验证每个前置知识点的位置
            for (KnowledgeRelation relation : relations) {
                Long prereqId = relation.getSourceId();
                Integer prereqIndex = kpIndexMap.get(prereqId);

                if (prereqIndex != null && prereqIndex >= i) {
                    // 前置知识点在当前节点之后，违反顺序
                    String prereqTitle = getKnowledgePointTitle(prereqId);
                    throw new BizException(400,
                        String.format("知识点 '%s' 依赖于 '%s'，必须在其后面",
                            node.title, prereqTitle));
                }
            }
        }
    }

    /**
     * 获取知识点标题（辅助方法）
     */
    private String getKnowledgePointTitle(Long kpId) {
        KnowledgePoint kp = knowledgePointMapper.selectById(kpId);
        return kp != null ? kp.getName() : "知识点#" + kpId;
    }

    /**
     * 获取路径详情含进度。
     */
    public LearningPathDetailView getPathDetail(Long pathId, Long userId) {
        LearningPath path = pathMapper.selectById(pathId);
        assertPathOwner(path, userId);

        List<LearningPathProgress> progressList = progressMapper.findByPath(pathId);

        double completionRate = path.getTotalPoints() > 0
            ? (path.getCompletedPoints() * 100.0 / path.getTotalPoints())
            : 0;

        return new LearningPathDetailView(path, progressList, completionRate);
    }

    private void assertPathOwner(LearningPath path, Long userId) {
        if (path == null) throw new BizException(404, "路径不存在");
        if (!Objects.equals(path.getUserId(), userId)) throw new AccessDeniedException("无权访问该路径");
    }

    // ============ 私有方法 ============

    private List<PathNode> buildPathNodes(List<Section> sections, 
                                          List<KnowledgePoint> points,
                                          Set<Long> completedSectionIds) {
        List<PathNode> nodes = new ArrayList<>();
        Map<Long, List<KnowledgePoint>> pointsBySection = points.stream()
            .filter(p -> p.getSectionId() != null)
            .collect(Collectors.groupingBy(KnowledgePoint::getSectionId));

        for (Section section : sections) {
            PathNode node = new PathNode();
            node.sectionId = section.getId();
            node.title = section.getTitle();
            node.type = "section";
            node.completed = completedSectionIds.contains(section.getId());

            List<KnowledgePoint> sectionPoints = pointsBySection.get(section.getId());
            if (sectionPoints != null && !sectionPoints.isEmpty()) {
                node.difficulty = sectionPoints.stream()
                    .mapToInt(p -> p.getDifficulty() != null ? p.getDifficulty() : 1)
                    .max().orElse(1);
                node.estimatedMinutes = sectionPoints.stream()
                    .mapToInt(p -> p.getEstimatedMinutes() != null ? p.getEstimatedMinutes() : 30)
                    .sum();
            } else {
                node.difficulty = 1;
                node.estimatedMinutes = 30;
            }

            nodes.add(node);
        }
        return nodes;
    }

    /** Run on the managed executor after the creation transaction has committed. */
    void aiRerank(LearningPathRerankRequested request) {
        Long pathId = request.pathId();
        try {
            LearningPath path = pathMapper.selectById(pathId);
            if (path == null || !"ACTIVE".equals(path.getStatus())
                || !"AI_RECOMMENDED".equals(path.getPathType())
                || !Objects.equals(path.getUserId(), request.userId())
                || !Objects.equals(path.getCourseId(), request.courseId())) {
                return;
            }
            UserProfile profile = profileService.getOrCreateUserProfile(request.userId());
            List<PathNode> nodes = fromJson(path.getPathData(), new TypeReference<List<PathNode>>() {});
            AiPathResult result = aiRerank(profile, nodes, request.courseId());
            if (result != null) {
                boolean written = rerankWriter.persist(path, result.nodes, result.reason, result.confidence);
                log.info("[LearningPath] AI rerank {} for path={}", written ? "completed" : "discarded stale result", pathId);
            }
        } catch (Exception e) {
            log.warn("[LearningPath] AI rerank failed; baseline retained for path={}", pathId, e);
        }
    }

    private AiPathResult aiRerank(UserProfile profile, List<PathNode> nodes, Long courseId) {
        // 简化版：根据用户画像和节点难度排序
        // 完整版应调用 AiService.rerank()

        if (profile == null || nodes.isEmpty()) {
            return null;
        }

        // 分析用户偏好难度
        String preferredDifficulty = profile.getPreferredDifficulty();
        boolean preferEasy = "easy".equalsIgnoreCase(preferredDifficulty);

        // 未完成的节点根据难度排序
        List<PathNode> incomplete = nodes.stream()
            .filter(n -> !n.completed)
            .sorted((a, b) -> preferEasy
                ? Integer.compare(a.difficulty, b.difficulty)
                : Integer.compare(b.difficulty, a.difficulty))
            .collect(Collectors.toList());

        List<PathNode> complete = nodes.stream()
            .filter(n -> n.completed)
            .collect(Collectors.toList());

        List<PathNode> reordered = new ArrayList<>();
        reordered.addAll(incomplete);
        reordered.addAll(complete);

        AiPathResult result = new AiPathResult();
        result.nodes = reordered;
        result.reason = preferEasy
            ? "根据您的学习偏好，推荐从简单到难的学习顺序"
            : "根据您的学习偏好，推荐挑战难度较高的章节";
        result.confidence = 0.75;
        return result;
    }

    private <T> T fromJson(String json, TypeReference<T> typeRef) {
        try {
            return objectMapper.readValue(json, typeRef);
        } catch (JsonProcessingException e) {
            log.warn("[LEARNING_PATH] Failed to parse JSON", e);
            return null;
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }

    private List<PathNode> parsePathNodes(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<PathNode>>() { });
        } catch (Exception e) {
            log.warn("[LearningPath] failed to parse pathData", e);
            return List.of();
        }
    }

    private LearningPath buildEmptyPath(Long userId, Long courseId) {
        LearningPath path = new LearningPath();
        LocalDateTime now = LocalDateTime.now();
        path.setUserId(userId);
        path.setCourseId(courseId);
        path.setPathType("AI_RECOMMENDED");
        path.setPathData("[]");
        path.setTotalPoints(0);
        path.setCompletedPoints(0);
        path.setStatus("ACTIVE");
        path.setStartedAt(now);
        path.setCreatedAt(now);
        path.setUpdatedAt(now);
        return path;
    }

    // ============ 内部类 ============

    public static class PathNode {
        public Long sectionId;
        public Long knowledgePointId;
        public String title;
        public String type;
        public int difficulty;
        public int estimatedMinutes;
        public boolean completed;
    }

    private static class AiPathResult {
        List<PathNode> nodes;
        String reason;
        Double confidence;
    }
}
