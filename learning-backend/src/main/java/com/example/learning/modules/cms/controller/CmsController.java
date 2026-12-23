package com.example.learning.modules.cms.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.cms.entity.Notice;
import com.example.learning.modules.cms.service.CmsService;
import com.example.learning.modules.cms.service.CmsService.CommentPage;
import com.example.learning.modules.cms.service.CmsService.CommentView;
import com.example.learning.modules.cms.service.CmsService.LikeResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import org.springframework.web.bind.annotation.RequestParam;
import java.util.Map;

/**
 * CMS 接口：留言与公告管理。
 */
@RestController
@RequestMapping("/api")
public class CmsController {

    private final CmsService cmsService;

    public CmsController(CmsService cmsService) {
        this.cmsService = cmsService;
    }


    /**
     * 获取课程留言。
     */
    @GetMapping("/courses/{id}/comments")
    public ApiResponse<CommentPage> comments(@PathVariable Long id,
                                             @RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "10") int size,
                                             @RequestParam(required = false) String keyword,
                                             Authentication authentication) {
        return ApiResponse.ok(cmsService.listComments(id, SecurityUtils.currentUserIdOrNull(authentication), page, size, keyword));
    }

    /**
     * 兼容旧前端路径：/api/cms/courses/{id}/comments
     */
    @GetMapping("/cms/courses/{id}/comments")
    public ApiResponse<CommentPage> commentsAlias(@PathVariable Long id,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int size,
                                                  @RequestParam(required = false) String keyword,
                                                  Authentication authentication) {
        return comments(id, page, size, keyword, authentication);
    }

    /**
     * 添加留言。
     */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/courses/{id}/comments")
    public ApiResponse<CommentView> addComment(@PathVariable Long id,
                                               @RequestBody Map<String, String> body,
                                               Authentication authentication) {
        String content = body.get("content");
        return ApiResponse.ok(cmsService.addComment(id, SecurityUtils.currentUserId(authentication), content));
    }

    /**
     * 兼容旧前端路径：/api/cms/courses/{id}/comments
     */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/cms/courses/{id}/comments")
    public ApiResponse<CommentView> addCommentAlias(@PathVariable Long id,
                                                    @RequestBody Map<String, String> body,
                                                    Authentication authentication) {
        return addComment(id, body, authentication);
    }

    /**
     * 删除留言。
     */
    @DeleteMapping("/courses/{courseId}/comments/{commentId}")
    public ApiResponse<Void> deleteComment(@PathVariable Long courseId,
                                           @PathVariable Long commentId,
                                           Authentication authentication) {
        cmsService.deleteComment(courseId, commentId, SecurityUtils.currentUserId(authentication));
        return ApiResponse.ok(null);
    }

    /**
     * 公告列表。
     */
    @GetMapping("/notices")
    public ApiResponse<List<Notice>> notices() {
        return ApiResponse.ok(cmsService.listNotices());
    }

    /**
     * 发布公告。
     */
    @PreAuthorize("hasAuthority('ADMIN')")
    @PostMapping("/notices")
    public ApiResponse<Notice> addNotice(@RequestBody Map<String, String> body,
                                         Authentication authentication) {
        return ApiResponse.ok(cmsService.addNotice(
            body.get("title"),
            body.get("content"),
            body.get("priority"),
            SecurityUtils.currentUserId(authentication)));
    }

    // ========================================
    // RATING ENDPOINTS
    // ========================================

    /**
     * 获取课程评分信息。
     */
    @GetMapping("/courses/{id}/rating")
    public ApiResponse<CmsService.RatingInfo> getRating(@PathVariable Long id,
                                                        Authentication authentication) {
        Long userId = authentication != null ? SecurityUtils.currentUserId(authentication) : null;
        return ApiResponse.ok(cmsService.getRatingInfo(id, userId));
    }

    /**
     * 提交或更新评分。
     */
    @PostMapping("/courses/{id}/rating")
    public ApiResponse<Map<String, Object>> submitRating(@PathVariable Long id,
                                                          @RequestBody Map<String, Integer> body,
                                                          Authentication authentication) {
        Integer score = body.get("score");
        cmsService.submitRating(id, SecurityUtils.currentUserId(authentication), score);
        return ApiResponse.ok(Map.of("success", true));
    }

    /**
     * 点赞评论。
     */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/comments/{commentId}/like")
    public ApiResponse<LikeResult> likeComment(@PathVariable Long commentId, Authentication authentication) {
        return ApiResponse.ok(cmsService.likeComment(commentId, SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 取消点赞评论。
     */
    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/comments/{commentId}/like")
    public ApiResponse<LikeResult> unlikeComment(@PathVariable Long commentId, Authentication authentication) {
        return ApiResponse.ok(cmsService.unlikeComment(commentId, SecurityUtils.currentUserId(authentication)));
    }
}
