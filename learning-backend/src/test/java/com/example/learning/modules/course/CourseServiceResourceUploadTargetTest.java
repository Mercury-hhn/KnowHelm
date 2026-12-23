package com.example.learning.modules.course;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CourseServiceResourceUploadTargetTest {

    private CourseMapper courseMapper;
    private SectionMapper sectionMapper;
    private ResourceMapper resourceMapper;
    private UserService userService;
    private CourseService courseService;

    @BeforeEach
    void setUp() {
        courseMapper = mock(CourseMapper.class);
        sectionMapper = mock(SectionMapper.class);
        resourceMapper = mock(ResourceMapper.class);
        userService = mock(UserService.class);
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
    void rejectsTeacherWhoDoesNotOwnCourseBeforeResourceInsert() {
        Course course = new Course();
        course.setId(10L);
        course.setTeacherId(7L);
        when(courseMapper.selectById(10L)).thenReturn(course);

        BizException error = assertThrows(BizException.class,
            () -> courseService.assertResourceUploadTarget(10L, null, 2L, false));

        assertEquals(404, error.getCode());
        when(courseMapper.selectById(10L)).thenReturn(null);
        BizException missing = assertThrows(BizException.class,
            () -> courseService.assertResourceUploadTarget(10L, null, 2L, false));
        assertEquals(404, missing.getCode());
        assertEquals(missing.getMessage(), error.getMessage());
        verifyNoInteractions(sectionMapper);
        verifyNoInteractions(resourceMapper);
    }

    @Test
    void rejectsSectionThatDoesNotBelongToCourseBeforeResourceInsert() {
        Course course = new Course();
        course.setId(10L);
        course.setTeacherId(2L);
        Section section = new Section();
        section.setId(77L);
        section.setCourseId(11L);
        when(courseMapper.selectById(10L)).thenReturn(course);
        when(sectionMapper.selectById(77L)).thenReturn(section);

        BizException error = assertThrows(BizException.class,
            () -> courseService.assertResourceUploadTarget(10L, 77L, 2L, false));

        assertEquals(400, error.getCode());
        verifyNoInteractions(resourceMapper);
    }

    @Test
    void allowsAdminToUploadToAnyCourseWhenSectionMatches() {
        Course course = new Course();
        course.setId(10L);
        course.setTeacherId(7L);
        Section section = new Section();
        section.setId(77L);
        section.setCourseId(10L);
        when(courseMapper.selectById(10L)).thenReturn(course);
        when(sectionMapper.selectById(77L)).thenReturn(section);

        assertDoesNotThrow(() -> courseService.assertResourceUploadTarget(10L, 77L, 99L, true));
        verifyNoInteractions(resourceMapper);
    }

    @Test
    void sectionEditChecksOriginalOwnerAndCannotTransferCourseScope() {
        Section original = new Section();
        original.setId(77L);
        original.setCourseId(10L);
        original.setTitle("Original");
        Course course = new Course();
        course.setId(10L);
        course.setTeacherId(7L);
        when(sectionMapper.selectById(77L)).thenReturn(original);
        when(courseMapper.selectById(10L)).thenReturn(course);
        Section input = new Section();
        input.setId(77L);
        input.setCourseId(11L);
        input.setTitle("Moved");

        BizException denied = assertThrows(BizException.class,
            () -> courseService.updateSection(input, 2L, false));
        assertEquals(404, denied.getCode());
        when(courseMapper.selectById(10L)).thenReturn(null);
        BizException missing = assertThrows(BizException.class,
            () -> courseService.updateSection(input, 2L, false));
        assertEquals(404, missing.getCode());
        assertEquals(missing.getMessage(), denied.getMessage());
        when(courseMapper.selectById(10L)).thenReturn(course);
        for (boolean admin : new boolean[]{false, true}) {
            BizException transfer = assertThrows(BizException.class,
                () -> courseService.updateSection(input, 7L, admin));
            assertEquals(400, transfer.getCode());
        }
        assertEquals(10L, original.getCourseId());
        assertEquals("Original", original.getTitle());
        verify(sectionMapper, never()).updateById(any(Section.class));
        verifyNoInteractions(resourceMapper);
    }

    @Test
    void ownerAndAdminCanEditSectionWithoutChangingCourse() {
        Section original = new Section();
        original.setId(77L);
        original.setCourseId(10L);
        Course course = new Course();
        course.setId(10L);
        course.setTeacherId(7L);
        when(sectionMapper.selectById(77L)).thenReturn(original);
        when(courseMapper.selectById(10L)).thenReturn(course);
        Section input = new Section();
        input.setId(77L);
        input.setTitle("Renamed");
        input.setSort(2);
        assertEquals("Renamed", courseService.updateSection(input, 7L, false).getTitle());
        input.setCourseId(10L);
        input.setTitle("Admin edit");
        assertEquals("Admin edit", courseService.updateSection(input, 99L, true).getTitle());
        assertEquals(10L, original.getCourseId());
        assertEquals(2, original.getSort());
    }
}
