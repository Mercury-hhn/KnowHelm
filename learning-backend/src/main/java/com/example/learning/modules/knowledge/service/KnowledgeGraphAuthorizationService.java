package com.example.learning.modules.knowledge.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.knowledge.mapper.KnowledgeEntityMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
public class KnowledgeGraphAuthorizationService {

    private final CourseMapper courseMapper;
    private final EnrollMapper enrollMapper;
    private final KnowledgeEntityMapper entityMapper;

    public KnowledgeGraphAuthorizationService(CourseMapper courseMapper,
                                              EnrollMapper enrollMapper,
                                              KnowledgeEntityMapper entityMapper) {
        this.courseMapper = courseMapper;
        this.enrollMapper = enrollMapper;
        this.entityMapper = entityMapper;
    }

    public void assertCanWriteCourse(Authentication authentication, Long courseId) {
        if (SecurityUtils.isAdmin(authentication)) {
            return;
        }
        if (!SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            deny();
        }
        Long teacherId = SecurityUtils.currentUserId(authentication);
        Long count = courseMapper.selectCount(new LambdaQueryWrapper<Course>()
            .eq(Course::getId, courseId)
            .eq(Course::getTeacherId, teacherId));
        denyUnless(count != null && count > 0);
    }

    public void assertCanReadCourse(Authentication authentication, Long courseId) {
        if (SecurityUtils.isAdmin(authentication)) {
            return;
        }
        Long userId = SecurityUtils.currentUserId(authentication);
        if (SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            Long count = courseMapper.selectCount(new LambdaQueryWrapper<Course>()
                .eq(Course::getId, courseId)
                .eq(Course::getTeacherId, userId));
            denyUnless(count != null && count > 0);
            return;
        }
        if (SecurityUtils.hasAuthority(authentication, "STUDENT")) {
            Long count = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
                .eq(Enroll::getCourseId, courseId)
                .eq(Enroll::getUserId, userId));
            denyUnless(count != null && count > 0);
            return;
        }
        deny();
    }

    public void assertCanReadRelatedEntity(Authentication authentication, Long entityId) {
        Long courseId = entityMapper.findCourseIdById(entityId);
        if (courseId == null) {
            deny();
        }
        assertCanReadCourse(authentication, courseId);
    }

    private void denyUnless(boolean allowed) {
        if (!allowed) {
            deny();
        }
    }

    private void deny() {
        throw new AccessDeniedException("knowledge graph scope denied");
    }
}
