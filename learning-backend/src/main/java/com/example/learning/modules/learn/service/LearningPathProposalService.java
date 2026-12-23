package com.example.learning.modules.learn.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.KnowledgeMastery;
import com.example.learning.modules.learn.entity.KnowledgePoint;
import com.example.learning.modules.learn.entity.LearningPath;
import com.example.learning.modules.learn.entity.LearningPathProposal;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.KnowledgeMasteryMapper;
import com.example.learning.modules.learn.mapper.KnowledgePointMapper;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.learn.mapper.LearningPathProposalMapper;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 学习路径 Diff 审阅式调整服务：
 * 基于错题与知识点掌握度生成结构化调整提案（默认 PROPOSED），
 * 仅在用户显式确认且乐观锁版本匹配时才更新 learning_path。
 */
@Service
@RequiredArgsConstructor
public class LearningPathProposalService {

    private final LearningPathMapper pathMapper;
    private final LearningPathProposalMapper proposalMapper;
    private final WrongQuestionMapper wrongQuestionMapper;
    private final KnowledgeMasteryMapper masteryMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final SectionMapper sectionMapper;
    private final ObjectMapper objectMapper;

    public List<ProposalView> listProposals(Long userId, Long courseId) {
        return proposalMapper.findByUserAndCourse(userId, courseId).stream()
            .map(this::toView)
            .toList();
    }

    @Transactional
    public ProposalView generateProposal(Long userId, Long courseId) {
        if (courseId == null) {
            throw new BizException(400, "生成路径诊断提案必须指定 courseId");
        }
        LearningPath path = pathMapper.findByUserAndCourse(userId, courseId);
        if (path == null) {
            throw new BizException(404, "当前课程尚未生成学习路径");
        }
        int baseVersion = path.getVersion() == null ? 1 : path.getVersion();
        List<Map<String, Object>> nodes = parseNodes(path.getPathData());
        List<WrongQuestion> wrongs = wrongQuestionMapper.selectList(new LambdaQueryWrapper<WrongQuestion>()
            .eq(WrongQuestion::getUserId, userId)
            .eq(WrongQuestion::getCourseId, courseId)
            .eq(WrongQuestion::getMastered, false)
            .orderByDesc(WrongQuestion::getCreatedAt)
            .last("LIMIT 10"));
        List<KnowledgeMastery> masteries = masteryMapper.findByUserAndCourse(userId, courseId);
        List<KnowledgePoint> coursePoints = knowledgePointMapper.findByCourse(courseId);
        Map<Long, KnowledgePoint> pointById = coursePoints.stream()
            .filter(p -> p.getId() != null)
            .collect(Collectors.toMap(KnowledgePoint::getId, p -> p, (a, b) -> a));
        Map<Long, Section> sectionById = sectionMapper.selectList(
            new LambdaQueryWrapper<Section>().eq(Section::getCourseId, courseId))
            .stream()
            .filter(s -> s.getId() != null)
            .collect(Collectors.toMap(Section::getId, s -> s, (a, b) -> a));

        List<DiffOperation> diffs = new ArrayList<>();
        List<Map<String, Object>> evidences = new ArrayList<>();
        int opCounter = 1;

        // 1. Weak knowledge points (< 65%) -> ADD_REMEDIAL_NODE or REORDER
        List<KnowledgeMastery> weakMasteries = masteries == null ? List.of() : masteries.stream()
            .filter(m -> m.getMasteryScore() != null && m.getMasteryScore() < 65.0d)
            .limit(3)
            .toList();
        for (KnowledgeMastery weak : weakMasteries) {
            KnowledgePoint point = weak.getKnowledgePointId() == null ? null : pointById.get(weak.getKnowledgePointId());
            Long sectionId = weak.getSectionId() != null ? weak.getSectionId() : (point != null ? point.getSectionId() : null);
            Section sec = sectionId == null ? null : sectionById.get(sectionId);
            String title = point != null ? ("巩固：" + point.getName()) : (sec != null ? ("巩固：" + sec.getTitle()) : "薄弱知识点巩固");
            int existingIdx = findNodeIndex(nodes, sectionId, weak.getKnowledgePointId());
            String action = existingIdx >= 0 ? "REORDER" : "ADD_REMEDIAL_NODE";
            String opId = "op-" + (opCounter++);
            diffs.add(new DiffOperation(
                opId, action, sectionId, weak.getKnowledgePointId(), title,
                String.format("掌握度偏低（%.0f%%），建议优先安排复习节点。", weak.getMasteryScore()),
                0,
                "mastery:" + weak.getId()
            ));
            evidences.add(Map.of(
                "type", "LOW_MASTERY",
                "masteryId", weak.getId(),
                "score", weak.getMasteryScore(),
                "title", title
            ));
        }

        // 2. Active wrong questions -> remedial node if no weak mastery diff covered
        if (wrongs != null && !wrongs.isEmpty()) {
            WrongQuestion firstWrong = wrongs.get(0);
            Long fallbackSectionId = nodes.isEmpty() ? null : toLong(nodes.get(0).get("sectionId"));
            String snippet = preview(firstWrong.getQuestionContent(), 36);
            String opId = "op-" + (opCounter++);
            diffs.add(new DiffOperation(
                opId,
                "ADD_REMEDIAL_NODE",
                fallbackSectionId,
                null,
                "错题专题复习（共 " + wrongs.size() + " 道未掌握）",
                "近期在「" + snippet + "」等错题上失分，建议增加针对性巩固练习。",
                0,
                "wrong:" + firstWrong.getId()
            ));
            evidences.add(Map.of(
                "type", "WRONG_QUESTION",
                "wrongQuestionId", firstWrong.getId(),
                "count", wrongs.size(),
                "title", snippet
            ));
        }

        // 3. Mastered nodes (>= 92% and uncompleted in path) -> MARK_SKIP_SUGGESTION
        if (masteries != null) {
            masteries.stream()
                .filter(m -> m.getMasteryScore() != null && m.getMasteryScore() >= 92.0d)
                .limit(1)
                .forEach(strong -> {
                    int idx = findNodeIndex(nodes, strong.getSectionId(), strong.getKnowledgePointId());
                    if (idx >= 0 && !Boolean.TRUE.equals(nodes.get(idx).get("completed"))) {
                        KnowledgePoint point = strong.getKnowledgePointId() == null ? null : pointById.get(strong.getKnowledgePointId());
                        String title = point != null ? point.getName() : String.valueOf(nodes.get(idx).getOrDefault("title", "已掌握节点"));
                        diffs.add(new DiffOperation(
                            "op-" + diffs.size() + 1,
                            "MARK_SKIP_SUGGESTION",
                            strong.getSectionId(),
                            strong.getKnowledgePointId(),
                            title,
                            String.format("该知识点掌握度已达 %.0f%%，可标记为快速略过以节省学习时间。", strong.getMasteryScore()),
                            idx,
                            "mastery:" + strong.getId()
                        ));
                        evidences.add(Map.of(
                            "type", "HIGH_MASTERY",
                            "masteryId", strong.getId(),
                            "score", strong.getMasteryScore(),
                            "title", title
                        ));
                    }
                });
        }

        if (diffs.isEmpty() && !nodes.isEmpty()) {
            Map<String, Object> first = nodes.get(0);
            diffs.add(new DiffOperation(
                "op-1",
                "REORDER",
                toLong(first.get("sectionId")),
                toLong(first.get("knowledgePointId")),
                String.valueOf(first.getOrDefault("title", "核心章节复习")),
                "当前学习状态平稳，建议将核心基础章节保持在首位复习。",
                0,
                "baseline"
            ));
        }

        String summary = String.format("生成 %d 条学习路径优化建议（基于 %d 道未掌握错题与掌握度画像）",
            diffs.size(), wrongs == null ? 0 : wrongs.size());
        LocalDateTime now = LocalDateTime.now();
        LearningPathProposal proposal = new LearningPathProposal();
        proposal.setUserId(userId);
        proposal.setCourseId(courseId);
        proposal.setPathId(path.getId());
        proposal.setBaseVersion(baseVersion);
        proposal.setStatus("PROPOSED");
        proposal.setSummary(summary);
        proposal.setDiffJson(writeJson(diffs));
        proposal.setEvidenceJson(writeJson(evidences));
        proposal.setCreatedAt(now);
        proposalMapper.insertProposal(proposal);
        return toView(proposal);
    }

    @Transactional
    public ApplyResult applyProposal(Long userId, Long proposalId, List<String> selectedOpIds) {
        LearningPathProposal proposal = proposalMapper.lockOwned(proposalId, userId);
        if (proposal == null) {
            throw new BizException(404, "路径调整提案不存在");
        }
        if (!"PROPOSED".equals(proposal.getStatus())) {
            throw new BizException(409, "该提案已处理，请重新生成诊断提案");
        }
        LearningPath path = pathMapper.findByIdForUpdate(proposal.getPathId());
        if (path == null || !Objects.equals(path.getUserId(), userId)) {
            throw new BizException(404, "关联学习路径不存在");
        }
        int currentVersion = path.getVersion() == null ? 1 : path.getVersion();
        int expectedVersion = proposal.getBaseVersion() == null ? 1 : proposal.getBaseVersion();
        if (currentVersion != expectedVersion) {
            throw new BizException(409, "LEARNING_PATH_VERSION_CONFLICT");
        }

        List<DiffOperation> allOps = readDiffs(proposal.getDiffJson());
        Set<String> selectedSet = (selectedOpIds == null || selectedOpIds.isEmpty())
            ? null
            : new LinkedHashSet<>(selectedOpIds);
        List<DiffOperation> opsToApply = selectedSet == null
            ? allOps
            : allOps.stream().filter(op -> selectedSet.contains(op.opId())).toList();
        if (opsToApply.isEmpty()) {
            throw new BizException(400, "请至少勾选一条待应用的调整建议");
        }

        List<Map<String, Object>> nodes = new ArrayList<>(parseNodes(path.getPathData()));
        for (DiffOperation op : opsToApply) {
            if ("ADD_REMEDIAL_NODE".equals(op.action())) {
                Map<String, Object> remedial = new LinkedHashMap<>();
                remedial.put("sectionId", op.sectionId());
                remedial.put("knowledgePointId", op.knowledgePointId());
                remedial.put("title", op.title());
                remedial.put("type", "remedial");
                remedial.put("difficulty", 3);
                remedial.put("estimatedMinutes", 15);
                remedial.put("completed", false);
                int insertAt = op.targetIndex() != null
                    ? Math.max(0, Math.min(op.targetIndex(), nodes.size()))
                    : 0;
                nodes.add(insertAt, remedial);
            } else if ("REORDER".equals(op.action())) {
                int idx = findNodeIndex(nodes, op.sectionId(), op.knowledgePointId());
                if (idx >= 0) {
                    Map<String, Object> moved = nodes.remove(idx);
                    int target = op.targetIndex() != null
                        ? Math.max(0, Math.min(op.targetIndex(), nodes.size()))
                        : 0;
                    nodes.add(target, moved);
                }
            } else if ("MARK_SKIP_SUGGESTION".equals(op.action())) {
                int idx = findNodeIndex(nodes, op.sectionId(), op.knowledgePointId());
                if (idx >= 0) {
                    nodes.get(idx).put("completed", true);
                }
            }
        }

        LocalDateTime now = LocalDateTime.now();
        int updated = pathMapper.updateNodesWithVersion(
            path.getId(),
            expectedVersion,
            "CUSTOM",
            writeJson(nodes),
            nodes.size(),
            now
        );
        if (updated == 0) {
            throw new BizException(409, "LEARNING_PATH_VERSION_CONFLICT");
        }
        proposalMapper.updateStatus(proposal.getId(), userId, "APPLIED", now);
        proposal.setStatus("APPLIED");
        proposal.setReviewedAt(now);
        return new ApplyResult(toView(proposal), currentVersion + 1, opsToApply.size());
    }

    @Transactional
    public ProposalView dismissProposal(Long userId, Long proposalId) {
        LearningPathProposal proposal = proposalMapper.lockOwned(proposalId, userId);
        if (proposal == null) {
            throw new BizException(404, "路径调整提案不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        proposalMapper.updateStatus(proposal.getId(), userId, "DISMISSED", now);
        proposal.setStatus("DISMISSED");
        proposal.setReviewedAt(now);
        return toView(proposal);
    }

    private List<Map<String, Object>> parseNodes(String pathData) {
        if (!StringUtils.hasText(pathData)) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(pathData, new TypeReference<>() {});
        } catch (Exception ex) {
            return new ArrayList<>();
        }
    }

    private List<DiffOperation> readDiffs(String diffJson) {
        if (!StringUtils.hasText(diffJson)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(diffJson, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<Map<String, Object>> readEvidence(String evidenceJson) {
        if (!StringUtils.hasText(evidenceJson)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(evidenceJson, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new BizException(500, "路径提案序列化失败");
        }
    }

    private int findNodeIndex(List<Map<String, Object>> nodes, Long sectionId, Long knowledgePointId) {
        for (int i = 0; i < nodes.size(); i++) {
            Map<String, Object> node = nodes.get(i);
            Long nKp = toLong(node.get("knowledgePointId"));
            Long nSec = toLong(node.get("sectionId"));
            if (knowledgePointId != null && Objects.equals(knowledgePointId, nKp)) {
                return i;
            }
            if (knowledgePointId == null && sectionId != null && Objects.equals(sectionId, nSec)) {
                return i;
            }
        }
        return -1;
    }

    private Long toLong(Object val) {
        if (val == null) return null;
        if (val instanceof Number n) return n.longValue();
        try { return Long.parseLong(val.toString().trim()); } catch (Exception ex) { return null; }
    }

    private String preview(String text, int maxLen) {
        if (!StringUtils.hasText(text)) return "错题记录";
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= maxLen ? clean : clean.substring(0, maxLen) + "...";
    }

    private ProposalView toView(LearningPathProposal p) {
        return new ProposalView(
            p.getId(),
            p.getUserId(),
            p.getCourseId(),
            p.getPathId(),
            p.getBaseVersion(),
            p.getStatus(),
            p.getSummary(),
            readDiffs(p.getDiffJson()),
            readEvidence(p.getEvidenceJson()),
            p.getCreatedAt(),
            p.getReviewedAt()
        );
    }

    public record DiffOperation(
        String opId,
        String action,
        Long sectionId,
        Long knowledgePointId,
        String title,
        String reason,
        Integer targetIndex,
        String evidenceRef
    ) {}

    public record ProposalView(
        Long id,
        Long userId,
        Long courseId,
        Long pathId,
        Integer baseVersion,
        String status,
        String summary,
        List<DiffOperation> diffs,
        List<Map<String, Object>> evidence,
        LocalDateTime createdAt,
        LocalDateTime reviewedAt
    ) {}

    public record ApplyResult(
        ProposalView proposal,
        Integer newVersion,
        int appliedCount
    ) {}
}
