package com.example.learning.modules.classroom.controller;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.classroom.model.ClassActivityLogPage;
import com.example.learning.modules.classroom.model.ClassActivityLogView;
import com.example.learning.modules.classroom.service.ClassActivityLogService;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.common.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/teach/activity/logs")
@RequiredArgsConstructor
public class ClassActivityLogController {

    private final ClassActivityLogService classActivityLogService;
    private final ClassroomService classroomService;
    private final AssignmentService assignmentService;
    private final ClassroomMapper classroomMapper;
    private final CourseMapper courseMapper;
    private final UserService userService;

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping
    public ApiResponse<ClassActivityLogPage> queryLogs(@RequestParam(value = "classId", required = false) Long classId,
                                                       @RequestParam(value = "courseId", required = false) Long courseId,
                                                       @RequestParam(value = "type", required = false) String type,
                                                       @RequestParam(value = "start", required = false)
                                                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
                                                       @RequestParam(value = "end", required = false)
                                                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end,
                                                       @RequestParam(value = "page", defaultValue = "1") int page,
                                                       @RequestParam(value = "size", defaultValue = "10") int size,
                                                       Authentication authentication) {
        if (classId == null && courseId == null) {
            throw new BizException(400, "请至少选择班级或课程进行筛选");
        }
        if (start != null && end != null && start.isAfter(end)) {
            throw new BizException(400, "开始时间不能晚于结束时间");
        }
        boolean admin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        Long teacherId = SecurityUtils.currentUserId(authentication);
        if (!admin) {
            if (classId != null) {
                classroomService.loadOwnedClassroom(teacherId, classId);
            }
            if (courseId != null) {
                assignmentService.assertCourseOwnedBy(teacherId, courseId);
            }
        } else {
            // 管理员需确保实体存在
            if (classId != null) {
                ensureClassroomExists(classId);
            }
            if (courseId != null) {
                ensureCourseExists(courseId);
            }
        }

        ClassActivityLogService.QueryResult result = classActivityLogService.query(
            classId,
            courseId,
            type,
            start,
            end,
            page,
            size
        );
        if (result.total() == 0) {
            return ApiResponse.ok(new ClassActivityLogPage(List.of(), 0, result.page(), result.size()));
        }
        Set<Long> classIds = result.records().stream()
            .map(ClassActivityLog::getClassId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> courseIds = result.records().stream()
            .map(ClassActivityLog::getCourseId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> userIds = result.records().stream()
            .map(ClassActivityLog::getUserId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Map<Long, Classroom> classroomMap = classIds.isEmpty()
            ? Collections.emptyMap()
            : classroomMapper.selectBatchIds(classIds).stream()
                .collect(Collectors.toMap(Classroom::getId, c -> c));
        Map<Long, Course> courseMap = courseIds.isEmpty()
            ? Collections.emptyMap()
            : courseMapper.selectBatchIds(courseIds).stream()
                .collect(Collectors.toMap(Course::getId, c -> c));
        Map<Long, User> userMap = userIds.isEmpty()
            ? Collections.emptyMap()
            : userService.findByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        List<ClassActivityLogView> views = result.records().stream()
            .map(item -> {
                Classroom classroom = item.getClassId() != null ? classroomMap.get(item.getClassId()) : null;
                Course course = item.getCourseId() != null ? courseMap.get(item.getCourseId()) : null;
                User user = item.getUserId() != null ? userMap.get(item.getUserId()) : null;
                return new ClassActivityLogView(
                    item.getId(),
                    item.getClassId(),
                    resolveClassName(classroom),
                    item.getCourseId(),
                    resolveCourseTitle(course),
                    item.getUserId(),
                    resolveUserName(user),
                    item.getActivityType(),
                    item.getTitle(),
                    item.getSummary(),
                    item.getImportance(),
                    item.getPayload(),
                    item.getOccurredAt()
                );
            })
            .toList();

        ClassActivityLogPage pageResult = new ClassActivityLogPage(
            views,
            result.total(),
            result.page(),
            result.size()
        );
        return ApiResponse.ok(pageResult);
    }

    private void ensureClassroomExists(Long classId) {
        if (classId == null) {
            return;
        }
        Classroom classroom = classroomMapper.selectById(classId);
        if (classroom == null) {
            throw new BizException(404, "班级不存在");
        }
    }

    private void ensureCourseExists(Long courseId) {
        if (courseId == null) {
            return;
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
    }

    private String resolveClassName(Classroom classroom) {
        return classroom != null ? classroom.getName() : null;
    }

    private String resolveCourseTitle(Course course) {
        return course != null ? course.getTitle() : null;
    }

    private String resolveUserName(User user) {
        if (user == null) {
            return null;
        }
        if (user.getNickname() != null && !user.getNickname().isBlank()) {
            return user.getNickname();
        }
        if (user.getUsername() != null) {
            return user.getUsername();
        }
        return String.valueOf(user.getId());
    }


}
