package com.example.learning.modules.learn.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.model.KnowledgeMasteryCourseView;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * 知识点掌握度接口。
 */
@RestController
@PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
@RequestMapping("/api/learn/mastery")
@RequiredArgsConstructor
public class KnowledgeMasteryController {

    private final KnowledgeMasteryService knowledgeMasteryService;

    @Autowired(required = false)
    private CourseMapper courseMapper;

    @Autowired(required = false)
    private EnrollMapper enrollMapper;

    @GetMapping("/course/{courseId}")
    public ApiResponse<KnowledgeMasteryCourseView> courseMastery(@PathVariable Long courseId,
                                                                 Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        assertCanAccessCourse(courseId, userId, authentication);
        return ApiResponse.ok(knowledgeMasteryService.getCourseMastery(userId, courseId));
    }

    private void assertCanAccessCourse(Long courseId, Long userId, Authentication authentication) {
        if (SecurityUtils.isAdmin(authentication) || courseMapper == null) {
            return;
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        if (SecurityUtils.hasAuthority(authentication, "TEACHER") && Objects.equals(course.getTeacherId(), userId)) {
            return;
        }
        if (!Objects.equals(course.getStatus(), 1)) {
            throw new BizException(403, "课程未发布或已下架，无权查看知识点掌握度");
        }
        if (enrollMapper != null) {
            Long enrolled = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
                .eq(Enroll::getUserId, userId)
                .eq(Enroll::getCourseId, courseId));
            if (enrolled == null || enrolled == 0) {
                throw new BizException(403, "请先选修该课程后再查看知识点掌握度");
            }
        }
    }
}
