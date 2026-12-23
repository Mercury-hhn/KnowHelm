package com.example.learning.modules.knowledge.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.knowledge.model.KnowledgeEntitySearchView;
import com.example.learning.modules.knowledge.model.KnowledgeRelatedEntityView;
import com.example.learning.modules.knowledge.service.KnowledgeGraphAuthorizationService;
import com.example.learning.modules.knowledge.service.KnowledgeGraphService;
import com.example.learning.ai.AiService;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 知识图谱REST API
 */
@RestController
@RequestMapping("/api/knowledge-graph")
public class KnowledgeGraphController {

    private final KnowledgeGraphService knowledgeGraphService;
    private final KnowledgeAssetService knowledgeAssetService;
    private final KnowledgeGraphAuthorizationService authorizationService;

    @Autowired
    public KnowledgeGraphController(KnowledgeGraphService knowledgeGraphService,
                                    ObjectProvider<KnowledgeAssetService> knowledgeAssetServiceProvider,
                                    KnowledgeGraphAuthorizationService authorizationService) {
        this.knowledgeGraphService = knowledgeGraphService;
        this.knowledgeAssetService = knowledgeAssetServiceProvider.getIfAvailable();
        this.authorizationService = Objects.requireNonNull(
            authorizationService,
            "KnowledgeGraphAuthorizationService is required"
        );
    }

    @Autowired(required = false)
    private AiService aiService;

    /**
     * 从文本中提取知识实体
     * POST /api/knowledge-graph/extract
     */
    @PostMapping("/extract")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ApiResponse<KnowledgeGraphService.EntityExtractionResult> extractEntities(
            @RequestBody ExtractRequest request,
            Authentication authentication) {
        assertCanWriteCourse(authentication, request.courseId());
        return ApiResponse.ok(knowledgeGraphService.extractEntities(
            request.courseId(),
            request.content(),
            SecurityUtils.currentUserId(authentication),
            SecurityUtils.currentRole(authentication)
        ));
    }

    @PostMapping("/extract/asset")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ApiResponse<KnowledgeGraphService.EntityExtractionResult> extractAssetEntities(
            @RequestBody ExtractAssetRequest request,
            Authentication authentication) {
        if (knowledgeAssetService == null) {
            return ApiResponse.error(503, "知识资产服务不可用");
        }
        KnowledgeAssetService.ExtractableAssetText assetText = knowledgeAssetService.loadAuthorizedAssetText(
            request.assetId(),
            request.courseId(),
            SecurityUtils.currentUserId(authentication),
            SecurityUtils.isAdmin(authentication)
        );
        assertCanWriteCourse(authentication, assetText.courseId());
        return ApiResponse.ok(knowledgeGraphService.extractEntities(
            assetText.courseId(),
            assetText.text(),
            SecurityUtils.currentUserId(authentication),
            SecurityUtils.currentRole(authentication)
        ));
    }

    /**
     * 保存提取的实体
     * POST /api/knowledge-graph/save
     */
    @PostMapping("/save")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ApiResponse<KnowledgeGraphService.SaveResult> saveEntities(
            @RequestBody SaveRequest request,
            Authentication authentication) {
        assertCanWriteCourse(authentication, request.courseId());
        return ApiResponse.ok(knowledgeGraphService.saveEntities(
            request.courseId(),
            request.entities(),
            request.relations(),
            request.mock(),
            request.extractionToken(),
            request.sectionId(),
            request.resourceId(),
            SecurityUtils.currentUserId(authentication),
            SecurityUtils.currentRole(authentication)
        ));
    }

    /**
     * 获取课程知识图谱数据（用于D3.js可视化）
     * GET /api/knowledge-graph/data?courseId=1
     */
    @GetMapping("/data")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<KnowledgeGraphService.GraphData> getGraphData(
            @RequestParam @NotNull Long courseId,
            Authentication authentication) {
        assertCanReadCourse(authentication, courseId);
        return ApiResponse.ok(knowledgeGraphService.getGraphData(courseId));
    }

    /**
     * 语义搜索知识点
     * GET /api/knowledge-graph/search?courseId=1&query=机器学习&limit=10
     */
    @GetMapping("/search")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<List<KnowledgeEntitySearchView>> semanticSearch(
            @RequestParam @NotNull Long courseId,
            @RequestParam @NotBlank String query,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit,
            Authentication authentication) {
        assertCanReadCourse(authentication, courseId);
        return ApiResponse.ok(knowledgeGraphService.semanticSearch(courseId, query, limit));
    }

    /**
     * 获取知识点的关联实体
     * GET /api/knowledge-graph/related?entityId=1
     */
    @GetMapping("/related")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<List<KnowledgeRelatedEntityView>> getRelatedEntities(
            @RequestParam @NotNull Long entityId,
            Authentication authentication) {
        assertCanReadRelatedEntity(authentication, entityId);
        return ApiResponse.ok(knowledgeGraphService.getRelatedEntities(entityId));
    }

    public record ExtractRequest(
        @NotNull Long courseId,
        @NotBlank String content
    ) {}

    public record ExtractAssetRequest(Long courseId, @NotNull Long assetId) {}

    public record SaveRequest(
        @NotNull Long courseId,
        List<Map<String, Object>> entities,
        List<Map<String, Object>> relations,
        Boolean mock,
        String extractionToken,
        Long sectionId,
        Long resourceId
    ) {}

    /**
     * 知识图谱问答：先做语义搜索，再调用 AI 生成回答。
     * POST /api/knowledge-graph/qa
     */
    @PostMapping("/qa")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<Map<String, Object>> qa(@RequestBody QaRequest request,
                                               Authentication authentication) {
        assertCanReadCourse(authentication, request.courseId());
        if (aiService == null) {
            return ApiResponse.error(503, "AI 服务不可用");
        }
        List<KnowledgeEntitySearchView> entities = knowledgeGraphService.semanticSearch(
            request.courseId(), request.question(), 5);

        String context = entities.stream()
            .map(e -> String.format("【%s】(%s): %s", e.name(), e.type(), e.description() != null ? e.description() : ""))
            .collect(Collectors.joining("\n"));

        String prompt = String.format("""
            你是一位知识助手。请根据以下知识实体，回答用户的问题。

            知识上下文：
            %s

            用户问题：%s

            请给出简洁、准确的回答（200字以内）。
            """, context.isEmpty() ? "（未找到相关知识点）" : context, request.question());

        String answer = aiService.assistantChat(request.courseId(), prompt, null);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("answer", answer);
        result.put("relatedEntities", entities);
        return ApiResponse.ok(result);
    }

    public record QaRequest(@NotNull Long courseId, @NotBlank String question) {}

    private void assertCanWriteCourse(Authentication authentication, Long courseId) {
        authorizationService.assertCanWriteCourse(authentication, courseId);
    }

    private void assertCanReadCourse(Authentication authentication, Long courseId) {
        authorizationService.assertCanReadCourse(authentication, courseId);
    }

    private void assertCanReadRelatedEntity(Authentication authentication, Long entityId) {
        authorizationService.assertCanReadRelatedEntity(authentication, entityId);
    }
}
