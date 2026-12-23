package com.example.learning.modules.learn.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.service.GuidedLearningService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;

/**
 * 引导式学习REST API
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/guided-learning")
public class GuidedLearningController {

    private final GuidedLearningService guidedLearningService;

    @Autowired(required = false)
    private SectionMapper sectionMapper;

    @Autowired(required = false)
    private CourseMapper courseMapper;

    @Autowired(required = false)
    private EnrollMapper enrollMapper;

    /**
     * 获取章节知识点
     * GET /api/guided-learning/knowledge-points?sectionId=1&maxPoints=5
     */
    @GetMapping("/knowledge-points")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<GuidedLearningService.KnowledgePointsResult> getKnowledgePoints(
            @RequestParam @NotNull Long sectionId,
            @RequestParam(defaultValue = "5") @Min(1) @Max(10) int maxPoints,
            Authentication authentication) {
        assertSectionAccessible(sectionId, authentication);
        return ApiResponse.ok(guidedLearningService.locateKnowledgePoints(sectionId, maxPoints));
    }

    /**
     * 生成知识点交互式讲解
     * POST /api/guided-learning/explanation
     */
    @PostMapping("/explanation")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<GuidedLearningService.InteractiveExplanation> generateExplanation(
            @Valid @RequestBody ExplanationRequest request,
            Authentication authentication) {
        if (request.sectionId() != null) {
            assertSectionAccessible(request.sectionId(), authentication);
        }
        return ApiResponse.ok(guidedLearningService.generateExplanation(
            request.knowledgePointName(), 
            request.sectionId()
        ));
    }

    /**
     * 生成学习总结
     * POST /api/guided-learning/summary
     */
    @PostMapping("/summary")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<GuidedLearningService.LearningSummary> generateSummary(
            @Valid @RequestBody SummaryRequest request,
            Authentication authentication) {
        assertSectionAccessible(request.sectionId(), authentication);
        return ApiResponse.ok(guidedLearningService.generateSummary(
            request.sectionId(),
            request.learnedPoints(),
            request.studyMinutes()
        ));
    }

    private void assertSectionAccessible(Long sectionId, Authentication authentication) {
        if (sectionId == null || authentication == null || SecurityUtils.isAdmin(authentication)) {
            return;
        }
        if (sectionMapper == null || courseMapper == null) {
            return;
        }
        Section section = sectionMapper.selectById(sectionId);
        if (section == null) {
            throw new BizException(404, "章节不存在");
        }
        Course course = courseMapper.selectById(section.getCourseId());
        if (course == null) {
            throw new BizException(404, "关联课程不存在");
        }
        Long userId = SecurityUtils.currentUserId(authentication);
        if (SecurityUtils.hasAuthority(authentication, "TEACHER") && Objects.equals(course.getTeacherId(), userId)) {
            return;
        }
        if (!Objects.equals(course.getStatus(), 1)) {
            throw new BizException(403, "课程未发布或已下架，无权使用智能导学");
        }
        if (enrollMapper != null) {
            Long enrolled = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
                .eq(Enroll::getUserId, userId)
                .eq(Enroll::getCourseId, course.getId()));
            if (enrolled == null || enrolled == 0) {
                throw new BizException(403, "请先选修该课程后再使用智能导学");
            }
        }
    }

    public record ExplanationRequest(
        @NotBlank String knowledgePointName,
        Long sectionId
    ) {}

    public record SummaryRequest(
        @NotNull Long sectionId,
        List<String> learnedPoints,
        @Min(0) int studyMinutes
    ) {}
}
