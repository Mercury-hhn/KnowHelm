package com.example.learning.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.knowledge.model.KnowledgeEntitySearchView;
import com.example.learning.modules.knowledge.service.KnowledgeGraphService;
import com.example.learning.modules.rag.DocumentFigureService;
import com.example.learning.modules.rag.RagService;
import com.example.learning.modules.rag.model.RagChunk;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 证据链组装服务：统一聚合 RAG 切片与知识图谱实体。
 */
@Slf4j
@Service
public class EvidenceChainService {

    private final RagService ragService;
    private final KnowledgeGraphService knowledgeGraphService;
    private final SectionMapper sectionMapper;
    private final ResourceMapper resourceMapper;
    private final boolean ragSearchEnabled;
    private final int ragTopK;
    private final int knowledgeTopK;
    @Autowired(required = false)
    private DocumentFigureService documentFigureService;

    public void setDocumentFigureService(DocumentFigureService documentFigureService) {
        this.documentFigureService = documentFigureService;
    }

    public EvidenceChainService(ObjectProvider<RagService> ragServiceProvider,
                                ObjectProvider<KnowledgeGraphService> knowledgeGraphServiceProvider,
                                ObjectProvider<SectionMapper> sectionMapperProvider,
                                ObjectProvider<ResourceMapper> resourceMapperProvider,
                                @Value("${rag.search.enabled:false}") boolean ragSearchEnabled,
                                @Value("${rag.search.top-k:3}") int ragTopK,
                                @Value("${knowledge-graph.evidence.top-k:3}") int knowledgeTopK) {
        this.ragService = ragServiceProvider.getIfAvailable();
        this.knowledgeGraphService = knowledgeGraphServiceProvider.getIfAvailable();
        this.sectionMapper = sectionMapperProvider.getIfAvailable();
        this.resourceMapper = resourceMapperProvider.getIfAvailable();
        this.ragSearchEnabled = ragSearchEnabled;
        this.ragTopK = Math.max(1, ragTopK);
        this.knowledgeTopK = Math.max(1, knowledgeTopK);
    }

    public List<EvidenceItem> collectCourseEvidence(Long courseId, Long userId, String query) {
        if (courseId == null || !StringUtils.hasText(query)) {
            return List.of();
        }
        Map<String, EvidenceItem> items = new LinkedHashMap<>();
        appendChunkEvidence(items, courseId, userId, query);
        appendKnowledgeEvidence(items, courseId, query);
        appendCourseFallbackEvidence(items, courseId, query);
        return new ArrayList<>(items.values());
    }

    private void appendChunkEvidence(Map<String, EvidenceItem> items, Long courseId, Long userId, String query) {
        if (!ragSearchEnabled || ragService == null) {
            return;
        }
        try {
            List<RagChunk> chunks = userId != null
                ? ragService.searchCourseVisibleEnhancedForStudent(query, courseId, userId, ragTopK, 1.5, true)
                : ragService.searchEnhanced(query, courseId, null, null, ragTopK, 1.5, true);
            for (RagChunk chunk : chunks) {
                EvidenceItem evidence = toChunkEvidence(chunk);
                items.putIfAbsent(evidence.type() + ":" + evidence.sourceId(), evidence);
            }
        } catch (Exception ex) {
            log.debug("[EVIDENCE] chunk collection skipped course={} msg={}", courseId, ex.getMessage());
        }
    }

    private void appendKnowledgeEvidence(Map<String, EvidenceItem> items, Long courseId, String query) {
        if (knowledgeGraphService == null) {
            return;
        }
        try {
            List<KnowledgeEntitySearchView> entities = knowledgeGraphService.semanticSearch(courseId, query, knowledgeTopK);
            for (KnowledgeEntitySearchView entity : entities) {
                EvidenceItem evidence = new EvidenceItem(
                    "knowledge_entity",
                    entity.id(),
                    entity.name(),
                    truncate(entity.description(), 160),
                    entity.type(),
                    courseId,
                    entity.sectionId(),
                    entity.resourceId(),
                    null
                );
                items.putIfAbsent(evidence.type() + ":" + evidence.sourceId(), evidence);
            }
        } catch (Exception ex) {
            log.debug("[EVIDENCE] knowledge collection skipped course={} msg={}", courseId, ex.getMessage());
        }
    }

    private void appendCourseFallbackEvidence(Map<String, EvidenceItem> items, Long courseId, String query) {
        if (!items.isEmpty()) {
            return;
        }
        appendSectionFallbackEvidence(items, courseId, query);
        appendResourceFallbackEvidence(items, courseId, query);
    }

    private void appendSectionFallbackEvidence(Map<String, EvidenceItem> items, Long courseId, String query) {
        if (sectionMapper == null) {
            return;
        }
        List<Section> sections = sectionMapper.selectList(new LambdaQueryWrapper<Section>()
            .eq(Section::getCourseId, courseId)
            .orderByAsc(Section::getSort)
            .last("LIMIT " + knowledgeTopK));
        for (Section section : sections) {
            if (!StringUtils.hasText(section.getTitle())) {
                continue;
            }
            EvidenceItem evidence = new EvidenceItem(
                "course_section",
                section.getId(),
                section.getTitle(),
                buildSectionSnippet(section),
                "section",
                courseId,
                section.getId(),
                null,
                null
            );
            items.putIfAbsent(evidence.type() + ":" + evidence.sourceId(), evidence);
        }
    }

    private void appendResourceFallbackEvidence(Map<String, EvidenceItem> items, Long courseId, String query) {
        if (resourceMapper == null || items.size() >= ragTopK) {
            return;
        }
        int limit = Math.max(1, ragTopK - items.size());
        List<Resource> resources = resourceMapper.selectList(new LambdaQueryWrapper<Resource>()
            .eq(Resource::getCourseId, courseId)
            .orderByDesc(Resource::getCreatedAt)
            .last("LIMIT " + limit));
        for (Resource resource : resources) {
            String title = resolveResourceTitle(resource);
            EvidenceItem evidence = new EvidenceItem(
                "course_resource",
                resource.getId(),
                title,
                buildResourceSnippet(resource),
                resource.getType(),
                courseId,
                resource.getSectionId(),
                resource.getId(),
                null
            );
            items.putIfAbsent(evidence.type() + ":" + evidence.sourceId(), evidence);
        }
    }

    private EvidenceItem toChunkEvidence(RagChunk chunk) {
        Map<String, Object> meta = chunk.meta() == null ? Map.of() : chunk.meta();
        String title = stringValue(meta.get("fileName"));
        if (!StringUtils.hasText(title)) {
            title = stringValue(meta.get("title"));
        }
        if (!StringUtils.hasText(title)) {
            title = chunk.source();
        }
        Long documentId = longValue(meta.get("documentId"));
        Long pageLong = longValue(meta.get("page"));
        Integer pageNumber = pageLong == null ? null : pageLong.intValue();
        List<EvidenceItem.FigureRef> figures = List.of();
        if (documentFigureService != null && documentId != null) {
            figures = documentFigureService.findFiguresByDocumentPages(documentId, pageNumber, 2).stream()
                .map(fig -> new EvidenceItem.FigureRef(fig.id(), fig.pageNumber(), fig.caption(), fig.imageUrl()))
                .toList();
        }
        return new EvidenceItem(
            "rag_chunk",
            chunk.id(),
            title,
            truncate(chunk.content(), 180),
            chunk.source(),
            chunk.courseId(),
            longValue(meta.get("sectionId")),
            longValue(meta.get("resourceId")),
            documentId,
            null,
            null,
            null,
            pageNumber,
            null,
            figures
        );
    }

    private String stringValue(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String truncate(String value, int maxLength) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String text = value.trim();
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...";
    }

    private String buildSectionSnippet(Section section) {
        String sort = section.getSort() == null ? "" : "第 " + section.getSort() + " 节，";
        return "课程章节：" + sort + section.getTitle() + "。";
    }

    private String buildResourceSnippet(Resource resource) {
        String type = StringUtils.hasText(resource.getType()) ? resource.getType() : "课程资源";
        return "课程资源：" + type + "，可作为回答依据。";
    }

    private String resolveResourceTitle(Resource resource) {
        String url = resource.getUrl();
        if (StringUtils.hasText(url)) {
            String normalized = url.replace("\\", "/");
            int index = normalized.lastIndexOf('/');
            String fileName = index >= 0 ? normalized.substring(index + 1) : normalized;
            if (StringUtils.hasText(fileName)) {
                return fileName;
            }
        }
        return StringUtils.hasText(resource.getType()) ? resource.getType() : "课程资源";
    }
}
