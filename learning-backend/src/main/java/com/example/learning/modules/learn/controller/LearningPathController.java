package com.example.learning.modules.learn.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.learn.entity.LearningPath;
import com.example.learning.modules.learn.model.LearningPathClientView;
import com.example.learning.modules.learn.model.LearningPathDetailView;
import com.example.learning.modules.learn.model.LearningPathProgressUpdateRequest;
import com.example.learning.modules.learn.service.LearningPathProposalService;
import com.example.learning.modules.learn.service.LearningPathService;
import com.example.learning.modules.learn.service.LearnService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import com.example.learning.common.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 学习路径 API 控制器。
 */
@RestController
@RequestMapping({"/api/learning-paths", "/api/learn/learning-path"})
public class LearningPathController {

    private final LearningPathService pathService;
    private final LearnService learnService;
    private LearningPathProposalService proposalService;

    public LearningPathController(LearningPathService pathService, LearnService learnService) {
        this.pathService = pathService;
        this.learnService = learnService;
    }

    @Autowired(required = false)
    public void setProposalService(LearningPathProposalService proposalService) {
        this.proposalService = proposalService;
    }

    /**
     * 获取或生成课程的学习路径推荐。
     */
    @GetMapping("/course/{courseId}")
    public ApiResponse<LearningPathClientView> getOrRecommend(
            @PathVariable Long courseId,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        assertEnrolled(userId, courseId);
        return ApiResponse.ok(pathService.toClientView(pathService.getOrRecommend(userId, courseId)));
    }

    /**
     * 强制重新生成路径。
     */
    @PostMapping("/course/{courseId}/regenerate")
    public ApiResponse<LearningPathClientView> regenerate(
            @PathVariable Long courseId,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        assertEnrolled(userId, courseId);
        return ApiResponse.ok(pathService.toClientView(pathService.generatePath(userId, courseId)));
    }

    /**
     * 获取用户所有活跃路径。
     */
    @GetMapping("/my")
    public ApiResponse<List<LearningPath>> myPaths(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(pathService.getUserPaths(userId));
    }

    /**
     * 获取路径详情含进度。
     */
    @GetMapping("/{pathId}")
    public ApiResponse<LearningPathDetailView> getDetail(@PathVariable Long pathId, Authentication authentication) {
        return ApiResponse.ok(pathService.getPathDetail(pathId, SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 更新路径节点进度。
     */
    @PutMapping("/{pathId}/progress")
    public ApiResponse<Void> updateProgress(
            @PathVariable Long pathId,
            @RequestBody LearningPathProgressUpdateRequest body, Authentication authentication) {
        pathService.updateProgress(pathId, SecurityUtils.currentUserId(authentication), body.sectionId(), body.status(), body.score());
        return ApiResponse.ok(null);
    }

    /**
     * 编辑路径节点结构（重排、新增、删除）。
     * 保存后 path_type 自动变为 CUSTOM。
     */
    @PatchMapping("/{pathId}/nodes")
    public ApiResponse<LearningPath> updateNodes(
            @PathVariable Long pathId,
            @RequestBody java.util.Map<String, Object> body,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        @SuppressWarnings("unchecked")
        java.util.List<java.util.Map<String, Object>> nodes =
            (java.util.List<java.util.Map<String, Object>>) body.get("nodes");
        return ApiResponse.ok(pathService.updateNodes(pathId, userId, nodes));
    }

    @GetMapping("/proposals")
    public ApiResponse<List<LearningPathProposalService.ProposalView>> listProposals(
            @RequestParam(required = false) Long courseId,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if (courseId != null) {
            assertEnrolled(userId, courseId);
        }
        return ApiResponse.ok(proposalService == null ? List.of() : proposalService.listProposals(userId, courseId));
    }

    @PostMapping("/proposals/generate")
    public ApiResponse<LearningPathProposalService.ProposalView> generateProposal(
            @RequestBody java.util.Map<String, Long> body,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        Long courseId = body == null ? null : body.get("courseId");
        assertEnrolled(userId, courseId);
        return ApiResponse.ok(proposalService.generateProposal(userId, courseId));
    }

    @PostMapping("/proposals/{id}/apply")
    public ApiResponse<LearningPathProposalService.ApplyResult> applyProposal(
            @PathVariable("id") Long proposalId,
            @RequestBody(required = false) ProposalApplyRequest body,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        List<String> selectedOpIds = body == null ? null : body.selectedOpIds();
        return ApiResponse.ok(proposalService.applyProposal(userId, proposalId, selectedOpIds));
    }

    @PostMapping("/proposals/{id}/dismiss")
    public ApiResponse<LearningPathProposalService.ProposalView> dismissProposal(
            @PathVariable("id") Long proposalId,
            Authentication authentication) {
        return ApiResponse.ok(proposalService.dismissProposal(SecurityUtils.currentUserId(authentication), proposalId));
    }

    public record ProposalApplyRequest(List<String> selectedOpIds) {}

    private void assertEnrolled(Long userId, Long courseId) {
        if (!learnService.enrolled(userId, courseId)) {
            throw new AccessDeniedException("Learning path requires course enrollment");
        }
    }
}
