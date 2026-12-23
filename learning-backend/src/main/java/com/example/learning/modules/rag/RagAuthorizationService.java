package com.example.learning.modules.rag;
import lombok.Data;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * RAG scope guard. ADMIN can operate globally; TEACHER is restricted to the
 * authenticated teacher id and to courses/classes owned by that teacher.
 */
@Service
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class RagAuthorizationService {

    private final CourseMapper courseMapper;
    private final ClassroomMapper classroomMapper;
    private final JdbcTemplate jdbcTemplate;

    public RagAuthorizationService(CourseMapper courseMapper,
                                   ClassroomMapper classroomMapper,
                                   @Qualifier("pgJdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.courseMapper = courseMapper;
        this.classroomMapper = classroomMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    public RagScope resolveWriteScope(Authentication authentication,
                                      Long ownerId,
                                      Long courseId,
                                      Long classId) {
        if (SecurityUtils.isAdmin(authentication)) {
            return new RagScope(ownerId, courseId, classId);
        }
        Long teacherId = requireTeacher(authentication);
        requireSameOwner(ownerId, teacherId);
        requireTeacherCourse(courseId, teacherId);
        requireTeacherClass(classId, teacherId);
        return new RagScope(teacherId, courseId, classId);
    }

    public RagScope resolveTeacherOwnedScope(Authentication authentication,
                                             Long ownerId,
                                             Long courseId,
                                             Long classId) {
        if (SecurityUtils.isAdmin(authentication)) {
            return new RagScope(ownerId, courseId, classId);
        }
        Long teacherId = requireTeacher(authentication);
        requireSameOwner(ownerId, teacherId);
        requireTeacherCourse(courseId, teacherId);
        requireTeacherClass(classId, teacherId);
        return new RagScope(teacherId, courseId, classId);
    }

    public void requireTeacherDocumentAccess(Authentication authentication, Long documentId) {
        if (SecurityUtils.isAdmin(authentication)) {
            return;
        }
        Long teacherId = requireTeacher(authentication);
        if (documentId == null) {
            throw notFoundOrNoPermission();
        }
        List<Long> owners = jdbcTemplate.query(
            "SELECT user_id FROM document WHERE id = ?",
            new Object[]{documentId},
            (rs, rowNum) -> {
                Object value = rs.getObject("user_id");
                return value instanceof Number number ? number.longValue() : null;
            }
        );
        if (owners == null || owners.isEmpty() || !teacherId.equals(owners.get(0))) {
            throw notFoundOrNoPermission();
        }
    }

    public void requireTeacherCourse(Authentication authentication, Long courseId) {
        if (courseId == null || SecurityUtils.isAdmin(authentication)) {
            return;
        }
        requireTeacherCourse(courseId, requireTeacher(authentication));
    }

    public void requireTeacherClass(Authentication authentication, Long classId) {
        if (classId == null || SecurityUtils.isAdmin(authentication)) {
            return;
        }
        requireTeacherClass(classId, requireTeacher(authentication));
    }

    private Long requireTeacher(Authentication authentication) {
        if (!SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            throw new BizException(403, "无权访问该资源");
        }
        return SecurityUtils.currentUserId(authentication);
    }

    private void requireSameOwner(Long ownerId, Long teacherId) {
        if (ownerId != null && !ownerId.equals(teacherId)) {
            throw notFoundOrNoPermission();
        }
    }

    private void requireTeacherCourse(Long courseId, Long teacherId) {
        if (courseId == null) {
            return;
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null || !teacherId.equals(course.getTeacherId())) {
            throw notFoundOrNoPermission();
        }
    }

    private void requireTeacherClass(Long classId, Long teacherId) {
        if (classId == null) {
            return;
        }
        Classroom classroom = classroomMapper.selectById(classId);
        if (classroom == null || !teacherId.equals(classroom.getTeacherId())) {
            throw notFoundOrNoPermission();
        }
    }

    private BizException notFoundOrNoPermission() {
        return new BizException(404, "资源不存在或无权访问");
    }

    public record RagScope(Long ownerId, Long courseId, Long classId) {
    }
}
