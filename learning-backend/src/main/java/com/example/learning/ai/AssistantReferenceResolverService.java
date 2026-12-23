package com.example.learning.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 校验并解析学习助手伴读上下文（ReadingContext）与单轮/钉选引用（References）。
 * 严格遵循课程与用户归属边界，杜绝跨用户或未报名课程的越权引用。
 */
@Service
public class AssistantReferenceResolverService {

    public static final int MAX_REFS = 5;
    private static final int MAX_SELECTED_TEXT = 2000;
    private static final int MAX_SNIPPET = 600;

    private final ResourceMapper resourceMapper;
    private final SectionMapper sectionMapper;
    private final WrongQuestionMapper wrongQuestionMapper;
    private final AssistantSavedAssetMapper savedAssetMapper;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AssistantReferenceResolverService(ResourceMapper resourceMapper,
                                             SectionMapper sectionMapper,
                                             WrongQuestionMapper wrongQuestionMapper,
                                             AssistantSavedAssetMapper savedAssetMapper,
                                             JdbcTemplate jdbcTemplate,
                                             ObjectMapper objectMapper) {
        this.resourceMapper = resourceMapper;
        this.sectionMapper = sectionMapper;
        this.wrongQuestionMapper = wrongQuestionMapper;
        this.savedAssetMapper = savedAssetMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public record ReadingContext(Long resourceId,
                                 String resourceType,
                                 Integer pageNumber,
                                 Integer timestampSeconds,
                                 String selectedText) {
    }

    public record ReferenceItem(String type,
                                Long refId,
                                Boolean pinned,
                                String title) {
    }

    public record ResolvedContext(String promptBlock,
                                  List<EvidenceItem> evidence,
                                  List<ReferenceItem> normalizedRefs) {
        public static ResolvedContext empty() {
            return new ResolvedContext("", List.of(), List.of());
        }

        public boolean hasContent() {
            return StringUtils.hasText(promptBlock) || !evidence.isEmpty();
        }
    }

    public record ReferenceCandidate(String type,
                                     Long refId,
                                     String title,
                                     String subtitle,
                                     Long courseId) {
    }

    public record ReferenceCandidatesView(List<ReferenceCandidate> resources,
                                          List<ReferenceCandidate> wrongQuestions,
                                          List<ReferenceCandidate> savedAssets) {
    }

    public ResolvedContext resolve(Long userId,
                                   Long courseId,
                                   ReadingContext readingContext,
                                   List<ReferenceItem> pinnedRefs,
                                   List<ReferenceItem> turnRefs) {
        StringBuilder block = new StringBuilder();
        List<EvidenceItem> evidence = new ArrayList<>();

        if (readingContext != null && readingContext.resourceId() != null) {
            Resource resource = loadAuthorizedResource(courseId, readingContext.resourceId());
            String resourceTitle = deriveResourceTitle(resource);
            StringBuilder anchor = new StringBuilder();
            if (readingContext.pageNumber() != null && readingContext.pageNumber() > 0) {
                anchor.append("第 ").append(readingContext.pageNumber()).append(" 页");
            }
            if (readingContext.timestampSeconds() != null && readingContext.timestampSeconds() >= 0) {
                if (!anchor.isEmpty()) anchor.append(" · ");
                anchor.append(formatTimestamp(readingContext.timestampSeconds()));
            }
            block.append("【当前伴读定位】资源：").append(resourceTitle);
            if (!anchor.isEmpty()) {
                block.append("（").append(anchor).append("）");
            }
            block.append("\n");
            String selected = clamp(readingContext.selectedText(), MAX_SELECTED_TEXT);
            if (StringUtils.hasText(selected)) {
                block.append("学生划选片段：").append(selected).append("\n");
            }
            String chunkExcerpt = queryResourceChunkExcerpt(resource.getId(), readingContext.pageNumber());
            if (StringUtils.hasText(chunkExcerpt)) {
                block.append("当前页讲义原文：").append(chunkExcerpt).append("\n");
            }
            block.append("\n");

            String snippet = StringUtils.hasText(selected)
                ? clamp(selected, 260)
                : (StringUtils.hasText(chunkExcerpt) ? clamp(chunkExcerpt, 260) : resourceTitle);
            evidence.add(new EvidenceItem(
                "resource",
                resource.getId(),
                resourceTitle,
                snippet,
                anchor.isEmpty() ? resourceTitle : resourceTitle + " · " + anchor,
                courseId,
                resource.getSectionId(),
                resource.getId(),
                null,
                true,
                null,
                "reading-resource-" + resource.getId(),
                readingContext.pageNumber(),
                readingContext.timestampSeconds()
            ));
        }

        List<ReferenceItem> merged = mergeReferences(pinnedRefs, turnRefs);
        List<ReferenceItem> normalized = new ArrayList<>();
        for (ReferenceItem item : merged) {
            if (normalized.size() >= MAX_REFS) {
                break;
            }
            String type = item.type() == null ? "" : item.type().trim().toUpperCase(Locale.ROOT);
            if (item.refId() == null || type.isEmpty()) {
                continue;
            }
            switch (type) {
                case "RESOURCE" -> {
                    Resource res = loadAuthorizedResource(courseId, item.refId());
                    String title = deriveResourceTitle(res);
                    String excerpt = queryResourceChunkExcerpt(res.getId(), null);
                    block.append("【引用讲义】").append(title).append("\n");
                    if (StringUtils.hasText(excerpt)) {
                        block.append(excerpt).append("\n");
                    }
                    block.append("\n");
                    evidence.add(new EvidenceItem(
                        "resource", res.getId(), title,
                        StringUtils.hasText(excerpt) ? clamp(excerpt, 240) : title,
                        title, courseId, res.getSectionId(), res.getId(), null,
                        true, null, "ref-resource-" + res.getId(), null, null
                    ));
                    normalized.add(new ReferenceItem("RESOURCE", res.getId(), Boolean.TRUE.equals(item.pinned()), title));
                }
                case "WRONG_QUESTION" -> {
                    WrongQuestion wq = wrongQuestionMapper.selectById(item.refId());
                    if (wq == null || !userId.equals(wq.getUserId())) {
                        throw new BizException(403, "无权引用他人的错题记录");
                    }
                    String title = clamp(wq.getQuestionContent(), 60);
                    StringBuilder snippet = new StringBuilder();
                    snippet.append("题目：").append(clamp(wq.getQuestionContent(), 300));
                    if (StringUtils.hasText(wq.getUserAnswer())) {
                        snippet.append(" | 学生作答：").append(clamp(wq.getUserAnswer(), 120));
                    }
                    if (StringUtils.hasText(wq.getCorrectAnswer())) {
                        snippet.append(" | 参考答案：").append(clamp(wq.getCorrectAnswer(), 120));
                    }
                    if (StringUtils.hasText(wq.getExplanation())) {
                        snippet.append(" | 解析：").append(clamp(wq.getExplanation(), 240));
                    }
                    block.append("【引用错题】").append(snippet).append("\n\n");
                    evidence.add(new EvidenceItem(
                        "wrong_question", wq.getId(), "错题：" + title,
                        clamp(snippet.toString(), 240), "我的错题本",
                        wq.getCourseId(), null, null, null,
                        true, null, "ref-wq-" + wq.getId(), null, null
                    ));
                    normalized.add(new ReferenceItem("WRONG_QUESTION", wq.getId(), Boolean.TRUE.equals(item.pinned()), title));
                }
                case "SAVED_ASSET" -> {
                    AssistantSavedAsset asset = savedAssetMapper.selectById(item.refId());
                    if (asset == null || !userId.equals(asset.getUserId()) || asset.getDeletedAt() != null) {
                        throw new BizException(403, "无权引用该笔记或草稿资产");
                    }
                    String title = StringUtils.hasText(asset.getTitle()) ? asset.getTitle().trim() : "已存学习笔记";
                    String body = clamp(asset.getSelectedText(), MAX_SNIPPET);
                    block.append("【引用笔记】").append(title).append("：").append(body).append("\n\n");
                    evidence.add(new EvidenceItem(
                        "saved_asset", asset.getId(), title,
                        clamp(body, 240), "已保存学习笔记",
                        asset.getCourseId(), null, null, null,
                        true, null, "ref-asset-" + asset.getId(), null, null
                    ));
                    normalized.add(new ReferenceItem("SAVED_ASSET", asset.getId(), Boolean.TRUE.equals(item.pinned()), title));
                }
                default -> throw new BizException(400, "不支持的引用类型: " + type);
            }
        }

        return new ResolvedContext(block.toString().trim(), List.copyOf(evidence), List.copyOf(normalized));
    }

    public List<ReferenceItem> validateAndNormalizePinnedRefs(Long userId, Long courseId, List<ReferenceItem> refs) {
        if (refs == null || refs.isEmpty()) {
            return List.of();
        }
        ResolvedContext resolved = resolve(userId, courseId, null, refs, null);
        return resolved.normalizedRefs().stream()
            .map(r -> new ReferenceItem(r.type(), r.refId(), true, r.title()))
            .toList();
    }

    public ReferenceCandidatesView listCandidates(Long userId, Long courseId) {
        return listCandidates(userId, courseId, null);
    }

    public ReferenceCandidatesView listCandidates(Long userId, Long courseId, String query) {
        String needle = StringUtils.hasText(query) ? query.trim().toLowerCase(Locale.ROOT) : "";
        List<Resource> resources = resourceMapper.selectList(new LambdaQueryWrapper<Resource>()
            .eq(Resource::getCourseId, courseId)
            .orderByDesc(Resource::getId)
            .last("LIMIT 40"));
        List<ReferenceCandidate> resCandidates = resources.stream()
            .map(r -> new ReferenceCandidate(
                "RESOURCE",
                r.getId(),
                deriveResourceTitle(r),
                r.getType() == null ? "RESOURCE" : r.getType().toUpperCase(Locale.ROOT),
                r.getCourseId()))
            .filter(c -> needle.isEmpty() || c.title().toLowerCase(Locale.ROOT).contains(needle))
            .limit(20)
            .toList();

        List<WrongQuestion> wqs = wrongQuestionMapper.selectList(new LambdaQueryWrapper<WrongQuestion>()
            .eq(WrongQuestion::getUserId, userId)
            .eq(courseId != null, WrongQuestion::getCourseId, courseId)
            .orderByDesc(WrongQuestion::getCreatedAt)
            .last("LIMIT 40"));
        List<ReferenceCandidate> wqCandidates = wqs.stream()
            .map(w -> new ReferenceCandidate(
                "WRONG_QUESTION",
                w.getId(),
                clamp(w.getQuestionContent(), 60),
                Boolean.TRUE.equals(w.getMastered()) ? "已掌握" : "待复习",
                w.getCourseId()))
            .filter(c -> needle.isEmpty() || c.title().toLowerCase(Locale.ROOT).contains(needle))
            .limit(20)
            .toList();

        List<AssistantSavedAsset> assets = savedAssetMapper.selectList(new LambdaQueryWrapper<AssistantSavedAsset>()
            .eq(AssistantSavedAsset::getUserId, userId)
            .isNull(AssistantSavedAsset::getDeletedAt)
            .eq(courseId != null, AssistantSavedAsset::getCourseId, courseId)
            .orderByDesc(AssistantSavedAsset::getUpdatedAt)
            .last("LIMIT 40"));
        List<ReferenceCandidate> assetCandidates = assets.stream()
            .map(a -> new ReferenceCandidate(
                "SAVED_ASSET",
                a.getId(),
                StringUtils.hasText(a.getTitle()) ? a.getTitle() : "学习笔记 #" + a.getId(),
                a.getKind(),
                a.getCourseId()))
            .filter(c -> needle.isEmpty() || c.title().toLowerCase(Locale.ROOT).contains(needle))
            .limit(20)
            .toList();

        return new ReferenceCandidatesView(resCandidates, wqCandidates, assetCandidates);
    }

    public String toJson(Object value) {
        if (value == null) return null;
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }

    public List<ReferenceItem> parsePinnedRefs(String json) {
        if (!StringUtils.hasText(json)) return List.of();
        try {
            List<ReferenceItem> items = objectMapper.readValue(json, new TypeReference<>() {});
            return items == null ? List.of() : items;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private Resource loadAuthorizedResource(Long courseId, Long resourceId) {
        Resource resource = resourceMapper.selectById(resourceId);
        if (resource == null) {
            throw new BizException(404, "引用的课程资源不存在");
        }
        Long resolvedCourseId = resource.getCourseId();
        if (resolvedCourseId == null && resource.getSectionId() != null) {
            Section section = sectionMapper.selectById(resource.getSectionId());
            if (section != null) {
                resolvedCourseId = section.getCourseId();
            }
        }
        if (courseId != null && !courseId.equals(resolvedCourseId)) {
            throw new BizException(403, "无权引用该课程以外的资源");
        }
        return resource;
    }

    private String queryResourceChunkExcerpt(Long resourceId, Integer pageNumber) {
        if (jdbcTemplate == null || resourceId == null) {
            return "";
        }
        try {
            List<String> rows = jdbcTemplate.query(
                """
                SELECT c.content
                  FROM document_chunk c
                  JOIN document d ON d.id = c.document_id
                 WHERE d.resource_id = ?
                 ORDER BY c.chunk_index ASC
                 LIMIT 2
                """,
                (rs, idx) -> rs.getString("content"),
                resourceId);
            if (rows.isEmpty()) return "";
            return clamp(String.join("\n", rows), MAX_SNIPPET);
        } catch (Exception ex) {
            return "";
        }
    }

    private List<ReferenceItem> mergeReferences(List<ReferenceItem> pinned, List<ReferenceItem> turn) {
        Map<String, ReferenceItem> dedup = new LinkedHashMap<>();
        if (pinned != null) {
            for (ReferenceItem r : pinned) {
                if (r != null && r.type() != null && r.refId() != null) {
                    dedup.put(r.type().toUpperCase(Locale.ROOT) + ":" + r.refId(), r);
                }
            }
        }
        if (turn != null) {
            for (ReferenceItem r : turn) {
                if (r != null && r.type() != null && r.refId() != null) {
                    dedup.putIfAbsent(r.type().toUpperCase(Locale.ROOT) + ":" + r.refId(), r);
                }
            }
        }
        return new ArrayList<>(dedup.values());
    }

    private String deriveResourceTitle(Resource resource) {
        if (resource == null) return "课程资源";
        String url = resource.getUrl();
        if (StringUtils.hasText(url)) {
            int slash = Math.max(url.lastIndexOf('/'), url.lastIndexOf('\\'));
            String base = slash >= 0 ? url.substring(slash + 1) : url;
            int query = base.indexOf('?');
            if (query > 0) base = base.substring(0, query);
            if (StringUtils.hasText(base)) return clamp(base, 80);
        }
        return "课程资源 #" + resource.getId();
    }

    private String formatTimestamp(int seconds) {
        int m = seconds / 60;
        int s = seconds % 60;
        return String.format("%02d:%02d", m, s);
    }

    private String clamp(String text, int max) {
        if (!StringUtils.hasText(text)) return "";
        String trimmed = text.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
