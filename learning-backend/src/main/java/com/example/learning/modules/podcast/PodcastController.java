package com.example.learning.modules.podcast;
import lombok.Data;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 播客生成接口：将课程内容转为音频播客。
 */
@RestController
@RequestMapping("/api/podcast")
public class PodcastController {

    private final PodcastService podcastService;
    private final InnovationMetricService innovationMetricService;

    public PodcastController(PodcastService podcastService,
                             InnovationMetricService innovationMetricService) {
        this.podcastService = podcastService;
        this.innovationMetricService = innovationMetricService;
    }


    /**
     * 生成播客。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER')")
    @PostMapping("/generate")
    public ApiResponse<Map<String, Object>> generate(@Valid @RequestBody GenerateRequest request,
                                                      Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        PodcastService.PodcastResult result = podcastService.generatePodcast(
            userId, request.courseId(), request.sectionId(), request.title(), request.content()
        );
        innovationMetricService.recordCourseEvent(userId, request.courseId(), "podcast", "generate");
        return ApiResponse.ok(Map.of(
            "id", result.id(),
            "status", result.status(),
            "scriptPreview", result.scriptPreview(),
            "evidence", result.evidence()
        ));
    }

    /**
     * 仅生成播客脚本文案预览。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER')")
    @PostMapping("/draft")
    public ApiResponse<Map<String, Object>> draft(@Valid @RequestBody DraftRequest request,
                                                  Authentication authentication) {
        PodcastService.PodcastDraftResult draft = podcastService.generateScriptDraftWithEvidence(
            SecurityUtils.currentUserId(authentication),
            request.courseId(),
            request.sectionId(),
            request.title(),
            request.content()
        );
        innovationMetricService.recordCourseEvent(SecurityUtils.currentUserId(authentication), request.courseId(), "podcast", "draft");
        return ApiResponse.ok(Map.of(
            "title", request.title(),
            "script", draft.script(),
            "scriptPreview", draft.scriptPreview(),
            "evidence", draft.evidence()
        ));
    }

    /**
     * 获取播客列表。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER')")
    @GetMapping("/list")
    public ApiResponse<List<Map<String, Object>>> list(
            @RequestParam(required = false) Long courseId,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(podcastService.listPodcasts(userId, courseId));
    }

    /**
     * 获取播客详情。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER')")
    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id,
                                                    Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(podcastService.getPodcast(id, userId));
    }

    /**
     * 删除播客。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER')")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id,
                                     Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        podcastService.deletePodcast(id, userId);
        return ApiResponse.ok(null);
    }

    /**
     * 管理员审核播客列表。
     */
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping("/admin/list")
    public ApiResponse<List<Map<String, Object>>> adminList(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(podcastService.listPodcastsForAdmin(status, page, size));
    }

    public record GenerateRequest(
            Long courseId,
            Long sectionId,
            @NotBlank String title,
            String content
    ) {}

    public record DraftRequest(
            Long courseId,
            Long sectionId,
            @NotBlank String title,
            String content
    ) {}
}
