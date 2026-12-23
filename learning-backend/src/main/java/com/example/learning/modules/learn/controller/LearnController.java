package com.example.learning.modules.learn.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.learn.model.EnrollmentCourseView;
import com.example.learning.modules.learn.model.EnrollmentStatusView;
import com.example.learning.modules.learn.model.UpdateProgressRequest;
import com.example.learning.modules.learn.model.UpdateVideoProgressRequest;
import com.example.learning.modules.learn.model.VideoProgressView;
import com.example.learning.modules.learn.service.LearnService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 学习模块接口：处理选课、进度与收藏操作。
 */
@RestController
@RequestMapping("/api")
public class LearnController {

    private final LearnService learnService;

    public LearnController(LearnService learnService) {
        this.learnService = learnService;
    }


    /**
     * 选课。
     */
    @PostMapping("/enroll/{courseId}")
    public ApiResponse<Void> enroll(@PathVariable Long courseId, Authentication authentication) {
        learnService.enroll(SecurityUtils.currentUserId(authentication), courseId);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/enroll/{courseId}")
    public ApiResponse<Void> unenroll(@PathVariable Long courseId, Authentication authentication) {
        learnService.unenroll(SecurityUtils.currentUserId(authentication), courseId);
        return ApiResponse.ok(null);
    }

    /**
     * 查询当前用户是否已加入指定课程。
     */
    @GetMapping("/enroll/{courseId}/status")
    public ApiResponse<EnrollmentStatusView> enrollmentStatus(@PathVariable Long courseId,
                                                              Authentication authentication) {
        boolean enrolled = learnService.enrolled(SecurityUtils.currentUserId(authentication), courseId);
        return ApiResponse.ok(new EnrollmentStatusView(enrolled));
    }

    /**
     * 已报名课程列表
     */
    @GetMapping("/enrollments")
    public ApiResponse<List<EnrollmentCourseView>> enrollments(Authentication authentication) {
        return ApiResponse.ok(learnService.listEnrolledCourses(SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 更新进度。
     */
    @PutMapping("/progress")
    public ApiResponse<Void> updateProgress(@Valid @RequestBody UpdateProgressRequest req,
                                            Authentication authentication) {
        learnService.updateProgress(SecurityUtils.currentUserId(authentication),
            req.courseId(), req.sectionId(), req.progress());
        return ApiResponse.ok(null);
    }

    /** Current principal's progress for each current section in a course. */
    @GetMapping("/progress/course/{courseId}")
    public ApiResponse<Map<Long, Integer>> currentSectionProgress(@PathVariable Long courseId,
                                                                   Authentication authentication,
                                                                   HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
        return ApiResponse.ok(learnService.currentSectionProgress(
            SecurityUtils.currentUserId(authentication), courseId));
    }

    /**
     * 收藏课程。
     */
    @PostMapping("/fav/{courseId}")
    public ApiResponse<Void> favorite(@PathVariable Long courseId, Authentication authentication) {
        learnService.favorite(SecurityUtils.currentUserId(authentication), courseId);
        return ApiResponse.ok(null);
    }

    /**
     * 取消收藏。
     */
    @DeleteMapping("/fav/{courseId}")
    public ApiResponse<Void> unfavorite(@PathVariable Long courseId, Authentication authentication) {
        learnService.unfavorite(SecurityUtils.currentUserId(authentication), courseId);
        return ApiResponse.ok(null);
    }

    // ==================== 视频进度接口 ====================

    /**
     * 获取视频播放进度
     */
    @GetMapping("/learn/video/{resourceId}/progress")
    public ApiResponse<VideoProgressView> getVideoProgress(
            @PathVariable Long resourceId,
            Authentication authentication) {
        return ApiResponse.ok(learnService.getVideoProgress(SecurityUtils.currentUserId(authentication), resourceId));
    }

    /**
     * 更新视频播放进度
     */
    @PostMapping("/learn/video/{resourceId}/progress")
    public ApiResponse<Void> updateVideoProgress(
            @PathVariable Long resourceId,
            @Valid @RequestBody UpdateVideoProgressRequest req,
            Authentication authentication) {
        learnService.updateVideoProgress(
            SecurityUtils.currentUserId(authentication), 
            resourceId, 
            req.courseId(),
            req.currentTime(), 
            req.duration(), 
            req.isCompleted()
        );
        return ApiResponse.ok(null);
    }
}
