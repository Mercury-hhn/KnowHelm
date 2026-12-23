package com.example.learning.modules.course;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseServiceTeacherAssignmentValidationTest {

    @Mock
    private CourseMapper courseMapper;

    @Mock
    private SectionMapper sectionMapper;

    @Mock
    private ResourceMapper resourceMapper;

    @Mock
    private UserService userService;

    private CourseService courseService;

    @BeforeEach
    void setUp() {
        courseService = new CourseService(courseMapper, sectionMapper, resourceMapper, userService,
            mock(com.example.learning.modules.learn.mapper.EnrollMapper.class),
            mock(com.example.learning.modules.work.mapper.AssignmentMapper.class),
            mock(com.example.learning.modules.work.mapper.SubmissionMapper.class),
            mock(com.example.learning.modules.quiz.mapper.QuizMapper.class),
            mock(com.example.learning.modules.quiz.mapper.QuizAttemptMapper.class),
            mock(com.example.learning.modules.peer.mapper.PeerReviewTaskMapper.class),
            mock(com.example.learning.modules.learn.mapper.LearningPathMapper.class));
    }

    @Test
    void adminCreateCourseAcceptsTeacherUser() {
        User teacher = teacherUser(2L);
        when(userService.findById(2L)).thenReturn(Optional.of(teacher));

        Course course = new Course();
        course.setTitle("Admin course");
        course.setTeacherId(2L);

        Course created = courseService.createCourse(course, 1L, true);

        assertEquals(2L, created.getTeacherId());
        verify(userService).findById(2L);
        verify(courseMapper).insert(course);
    }

    @Test
    void adminCreateCourseRejectsStudentUser() {
        User student = studentUser(3L);
        when(userService.findById(3L)).thenReturn(Optional.of(student));

        Course course = new Course();
        course.setTitle("Admin course");
        course.setTeacherId(3L);

        BizException error = assertThrows(BizException.class,
            () -> courseService.createCourse(course, 1L, true));

        assertEquals(400, error.getCode());
        assertEquals("负责教师必须是教师用户", error.getMessage());
        verify(userService).findById(3L);
        verify(courseMapper, never()).insert(any());
    }

    @Test
    void adminUpdateCourseRejectsMissingTeacherUser() {
        Course existing = new Course();
        existing.setId(10L);
        existing.setTeacherId(2L);
        when(courseMapper.selectForUpdate(10L)).thenReturn(existing);
        when(userService.findById(999L)).thenReturn(Optional.empty());

        Course update = new Course();
        update.setId(10L);
        update.setTeacherId(999L);

        BizException error = assertThrows(BizException.class,
            () -> courseService.updateCourse(update, 1L, true));

        assertEquals(404, error.getCode());
        assertEquals("负责教师不存在", error.getMessage());
        verify(userService).findById(999L);
        verify(courseMapper, never()).updateById(any());
    }

    @Test
    void adminCloneCourseRejectsStudentTargetTeacher() {
        Course source = new Course();
        source.setId(20L);
        source.setTeacherId(2L);
        when(courseMapper.selectById(20L)).thenReturn(source);
        when(userService.findById(3L)).thenReturn(Optional.of(studentUser(3L)));

        BizException error = assertThrows(BizException.class,
            () -> courseService.cloneCourse(20L, 1L, true, 3L));

        assertEquals(400, error.getCode());
        assertEquals("目标教师必须是教师用户", error.getMessage());
        verify(userService).findById(3L);
        verify(courseMapper, never()).insert(any(Course.class));
        verifyNoInteractions(sectionMapper, resourceMapper);
    }

    private static User teacherUser(Long id) {
        User user = new User();
        user.setId(id);
        user.setRole("TEACHER");
        return user;
    }

    private static User studentUser(Long id) {
        User user = new User();
        user.setId(id);
        user.setRole("STUDENT");
        return user;
    }
}
