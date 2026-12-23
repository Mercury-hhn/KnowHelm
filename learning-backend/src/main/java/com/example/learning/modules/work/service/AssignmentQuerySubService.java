package com.example.learning.modules.work.service;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 作业查询子服务：提供教师端/学生端作业列表与提交列表等聚合视图。
 */
@Service
public class AssignmentQuerySubService {

    private final AssignmentMapper assignmentMapper;
    private final SubmissionMapper submissionMapper;
    private final ClassMemberMapper classMemberMapper;
    private final CourseMapper courseMapper;
    private final ClassroomMapper classroomMapper;
    private final EnrollMapper enrollMapper;

    public AssignmentQuerySubService(AssignmentMapper assignmentMapper,
                                     SubmissionMapper submissionMapper,
                                     ClassMemberMapper classMemberMapper,
                                     CourseMapper courseMapper,
                                     ClassroomMapper classroomMapper,
                                     EnrollMapper enrollMapper) {
        this.assignmentMapper = assignmentMapper;
        this.submissionMapper = submissionMapper;
        this.classMemberMapper = classMemberMapper;
        this.courseMapper = courseMapper;
        this.classroomMapper = classroomMapper;
        this.enrollMapper = enrollMapper;
    }

    /**
     * 查询某作业的学生提交列表。
     */
    public List<Submission> listByAssignment(Long assignmentId) {
        return submissionMapper.selectList(new LambdaQueryWrapper<Submission>().eq(Submission::getAssignmentId, assignmentId));
    }

    /**
     * 教师端作业概览。
     */
    public List<AssignmentService.TeacherAssignmentView> listTeachingAssignments(Long teacherId, boolean isAdmin) {
        List<Course> courses = isAdmin
            ? courseMapper.selectList(new LambdaQueryWrapper<Course>())
            : courseMapper.selectList(new LambdaQueryWrapper<Course>().eq(Course::getTeacherId, teacherId));
        if (courses.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, Course> courseMap = courses.stream().collect(Collectors.toMap(Course::getId, c -> c));
        List<Long> courseIds = new ArrayList<>(courseMap.keySet());

        List<Assignment> assignments = assignmentMapper.selectList(new LambdaQueryWrapper<Assignment>().in(Assignment::getCourseId, courseIds));
        if (assignments.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> classIds = assignments.stream()
            .map(Assignment::getClassId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<Long, Classroom> classroomMap = loadClassrooms(classIds);
        List<Long> assignmentIds = assignments.stream().map(Assignment::getId).toList();
        Map<Long, List<Submission>> submissionsByAssignment = groupSubmissions(
            submissionMapper.selectList(new LambdaQueryWrapper<Submission>().in(Submission::getAssignmentId, assignmentIds))
        );

        return assignments.stream()
            .map(assignment -> {
                List<Submission> submissions = submissionsByAssignment.getOrDefault(assignment.getId(), List.of());
                long gradedCount = submissions.stream().filter(sub -> sub.getScore() != null).count();
                return new AssignmentService.TeacherAssignmentView(
                    assignment,
                    courseMap.get(assignment.getCourseId()),
                    classroomMap.get(assignment.getClassId()),
                    submissions.size(),
                    gradedCount
                );
            })
            .sorted(Comparator.comparing((AssignmentService.TeacherAssignmentView view) ->
                Optional.ofNullable(view.assignment().getDeadline()).orElse(LocalDateTime.MAX)))
            .toList();
    }

    /**
     * 学生端作业列表。
     */
    public List<AssignmentService.StudentAssignmentView> listLearningAssignments(Long userId) {
        List<Enroll> enrolls = enrollMapper.selectList(new LambdaQueryWrapper<Enroll>().eq(Enroll::getUserId, userId));
        Set<Long> courseIds = enrolls.stream().map(Enroll::getCourseId).collect(Collectors.toSet());
        List<ClassMember> members = classMemberMapper.selectList(new LambdaQueryWrapper<ClassMember>().eq(ClassMember::getUserId, userId));
        Set<Long> classIds = members.stream().map(ClassMember::getClassId).collect(Collectors.toSet());
        if (courseIds.isEmpty() && classIds.isEmpty()) {
            return Collections.emptyList();
        }

        LambdaQueryWrapper<Assignment> wrapper = new LambdaQueryWrapper<>();
        if (!courseIds.isEmpty()) {
            // Class-targeted assignments require class membership even when the
            // student is enrolled in the same course (matching submit() permissions).
            wrapper.and(w -> w.isNull(Assignment::getClassId).in(Assignment::getCourseId, courseIds));
        }
        if (!classIds.isEmpty()) {
            if (!courseIds.isEmpty()) {
                wrapper.or(w -> w.in(Assignment::getClassId, classIds));
            } else {
                wrapper.in(Assignment::getClassId, classIds);
            }
        }

        List<Assignment> assignments = assignmentMapper.selectList(wrapper);
        if (assignments.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> assignmentCourseIds = assignments.stream().map(Assignment::getCourseId).collect(Collectors.toSet());
        Map<Long, Course> courseMap = courseMapper.selectBatchIds(assignmentCourseIds).stream()
            .collect(Collectors.toMap(Course::getId, c -> c));
        Set<Long> assignmentClassIds = assignments.stream()
            .map(Assignment::getClassId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<Long, Classroom> classroomMap = loadClassrooms(assignmentClassIds);
        List<Long> assignmentIds = assignments.stream().map(Assignment::getId).toList();
        Map<Long, Submission> submissionMap = submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
            .in(Submission::getAssignmentId, assignmentIds)
            .eq(Submission::getUserId, userId))
            .stream()
            .collect(Collectors.toMap(Submission::getAssignmentId, sub -> sub));

        return assignments.stream()
            .map(assignment -> new AssignmentService.StudentAssignmentView(
                assignment,
                courseMap.get(assignment.getCourseId()),
                classroomMap.get(assignment.getClassId()),
                submissionMap.get(assignment.getId())
            ))
            .sorted(Comparator.comparing((AssignmentService.StudentAssignmentView view) ->
                Optional.ofNullable(view.assignment().getDeadline()).orElse(LocalDateTime.MAX)))
            .toList();
    }

    private Map<Long, Classroom> loadClassrooms(Set<Long> classIds) {
        if (classIds == null || classIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return classroomMapper.selectBatchIds(classIds).stream()
            .filter(item -> item != null && item.getId() != null)
            .collect(Collectors.toMap(Classroom::getId, item -> item));
    }

    private Map<Long, List<Submission>> groupSubmissions(List<Submission> submissions) {
        if (submissions == null || submissions.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, List<Submission>> map = new HashMap<>();
        for (Submission submission : submissions) {
            map.computeIfAbsent(submission.getAssignmentId(), k -> new ArrayList<>()).add(submission);
        }
        return map;
    }
}
