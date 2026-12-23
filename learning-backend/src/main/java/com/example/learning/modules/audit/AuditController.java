package com.example.learning.modules.audit;

import com.example.learning.common.model.ApiResponse;

import com.example.learning.modules.audit.model.DocumentReviewView;
import com.example.learning.modules.audit.model.PodcastReviewView;
import com.example.learning.modules.audit.model.SystemStatsView;
import com.example.learning.modules.classroom.model.ClassActivityLogPage;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 管理员审计接口：活动日志与内容审核。
 */
@RestController
@RequestMapping("/api/admin/audit")
@PreAuthorize("hasAuthority('ADMIN')")
public class AuditController {

    private final AdminAuditService auditService;

    public AuditController(AdminAuditService auditService) {
        this.auditService = auditService;
    }

    /**
     * 查询活动日志。
     */
    @GetMapping("/activities")
    public ApiResponse<ClassActivityLogPage> listActivities(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(auditService.listActivities(type, userId, startDate, endDate, page, size));
    }

    /**
     * 查询播客审核列表。
     */
    @GetMapping("/podcasts")
    public ApiResponse<List<PodcastReviewView>> listPodcasts(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(auditService.listPodcastsForReview(status, page, size));
    }

    /**
     * 审核播客。
     */
    @PostMapping("/podcasts/{id}/review")
    public ApiResponse<Void> reviewPodcast(
            @PathVariable Long id,
            @RequestBody ReviewRequest request) {
        auditService.reviewPodcast(id, request.status(), request.comment());
        return ApiResponse.ok(null);
    }

    /**
     * 查询文档审核列表。
     */
    @GetMapping("/documents")
    public ApiResponse<List<DocumentReviewView>> listDocuments(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(auditService.listDocumentsForReview(status, page, size));
    }

    /**
     * 系统统计。
     */
    @GetMapping("/stats")
    public ApiResponse<SystemStatsView> getStats() {
        return ApiResponse.ok(auditService.getSystemStats());
    }

    public record ReviewRequest(String status, String comment) {}
}
