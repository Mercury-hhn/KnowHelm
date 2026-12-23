package com.example.learning.modules.stats;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class StatsAuthorizationService {

    private final ClassroomMapper classroomMapper;
    private final CourseMapper courseMapper;
    private final ClassMemberMapper classMemberMapper;
    private final EnrollMapper enrollMapper;

    public StatsAuthorizationService(ClassroomMapper classroomMapper,
                                     CourseMapper courseMapper,
                                     ClassMemberMapper classMemberMapper,
                                     EnrollMapper enrollMapper) {
        this.classroomMapper = classroomMapper;
        this.courseMapper = courseMapper;
        this.classMemberMapper = classMemberMapper;
        this.enrollMapper = enrollMapper;
    }

    public void assertCanReadClass(Authentication authentication, Long classId) {
        if (SecurityUtils.isAdmin(authentication)) {
            return;
        }
        Long teacherId = SecurityUtils.currentUserId(authentication);
        Long count = classroomMapper.selectCount(new LambdaQueryWrapper<Classroom>()
            .eq(Classroom::getId, classId)
            .eq(Classroom::getTeacherId, teacherId));
        denyUnless(count != null && count > 0);
    }

    public void assertCanReadCourse(Authentication authentication, Long courseId) {
        if (SecurityUtils.isAdmin(authentication)) {
            return;
        }
        Long teacherId = SecurityUtils.currentUserId(authentication);
        Long count = courseMapper.selectCount(new LambdaQueryWrapper<Course>()
            .eq(Course::getId, courseId)
            .eq(Course::getTeacherId, teacherId));
        denyUnless(count != null && count > 0);
    }

    public void assertCanReadStudent(Authentication authentication, Long studentId) {
        if (SecurityUtils.isAdmin(authentication)) {
            return;
        }
        Long teacherId = SecurityUtils.currentUserId(authentication);
        List<Long> classIds = classroomMapper.selectList(new LambdaQueryWrapper<Classroom>()
                .eq(Classroom::getTeacherId, teacherId))
            .stream()
            .map(Classroom::getId)
            .toList();
        if (!classIds.isEmpty()) {
            Long classCount = classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
                .eq(ClassMember::getUserId, studentId)
                .eq(ClassMember::getRole, "STUDENT")
                .in(ClassMember::getClassId, classIds));
            if (classCount != null && classCount > 0) {
                return;
            }
        }
        List<Long> courseIds = courseMapper.selectList(new LambdaQueryWrapper<Course>()
                .eq(Course::getTeacherId, teacherId))
            .stream()
            .map(Course::getId)
            .toList();
        if (!courseIds.isEmpty()) {
            Long courseCount = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
                .eq(Enroll::getUserId, studentId)
                .in(Enroll::getCourseId, courseIds));
            if (courseCount != null && courseCount > 0) {
                return;
            }
        }
        denyUnless(false);
    }

    private void denyUnless(boolean allowed) {
        if (!allowed) {
            throw new AccessDeniedException("stats scope denied");
        }
    }
}
