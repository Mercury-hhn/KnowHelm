package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.service.LearnService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.List;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AssistantSessionServiceTest {

    @Test
    void createSessionNormalizesEvidenceAtWriteTime() {
        AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
        AssistantSessionMessageMapper messageMapper = mock(AssistantSessionMessageMapper.class);
        LearnService learnService = mock(LearnService.class);
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        ResourceMapper resourceMapper = mock(ResourceMapper.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        AssistantEvidenceSupport assistantEvidenceSupport = mock(AssistantEvidenceSupport.class);

        when(courseMapper.selectById(100L)).thenReturn(course(100L));
        when(sectionMapper.selectById(200L)).thenReturn(section(200L, 100L));
        when(resourceMapper.selectById(300L)).thenReturn(resource(300L, 100L, 200L));
        when(learnService.enrolled(1L, 100L)).thenReturn(true);
        when(invoker.isMock()).thenReturn(true);
        when(assistantEvidenceSupport.toJson(any())).thenReturn("[]");

        AssistantSessionService service = new AssistantSessionService(
            sessionMapper,
            messageMapper,
            learnService,
            invoker,
            courseMapper,
            sectionMapper,
            resourceMapper,
            jdbcTemplate,
            assistantEvidenceSupport
        );

        AssistantSession session = new AssistantSession();
        session.setId(11L);
        session.setUserId(1L);
        session.setCourseId(100L);

        EvidenceItem valid = new EvidenceItem(
            "resource", 1L, "resource", "snippet", "course", 100L, 200L, 300L, null);
        EvidenceItem invalid = new EvidenceItem(
            "resource", 2L, "resource", "snippet", "course", 999L, 200L, 300L, null);
        AiController.AssistantSessionMessagePayload payload = new AiController.AssistantSessionMessagePayload(
            "assistant", "hello", null, List.of(valid, invalid));

        List<AiController.AssistantSessionMessagePayload> normalized =
            invokeNormalize(session, service, List.of(payload));

        assertThat(normalized).hasSize(1);
        assertThat(normalized.get(0).evidence()).hasSize(2);
        assertThat(normalized.get(0).evidence().get(0).valid()).isTrue();
        assertThat(normalized.get(0).evidence().get(1).valid()).isFalse();
        assertThat(normalized.get(0).evidence().get(1).invalidReason()).isEqualTo("COURSE_MISMATCH");
    }

    @Test
    void createSessionRejectsUnknownCourseBeforeEnrollmentCheck() {
        AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
        AssistantSessionMessageMapper messageMapper = mock(AssistantSessionMessageMapper.class);
        LearnService learnService = mock(LearnService.class);
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        ResourceMapper resourceMapper = mock(ResourceMapper.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        AssistantEvidenceSupport assistantEvidenceSupport = mock(AssistantEvidenceSupport.class);

        when(courseMapper.selectById(999999L)).thenReturn(null);

        AssistantSessionService service = new AssistantSessionService(
            sessionMapper,
            messageMapper,
            learnService,
            invoker,
            courseMapper,
            sectionMapper,
            resourceMapper,
            jdbcTemplate,
            assistantEvidenceSupport
        );

        AiController.AssistantSessionSaveRequest request = new AiController.AssistantSessionSaveRequest(
            999999L,
            "Missing course",
            java.util.List.of()
        );

        assertThatThrownBy(() -> service.createSession(1L, request))
            .isInstanceOf(BizException.class)
            .hasMessage("课程不存在");
    }

    @Test
    void createSessionRejectsUnenrolledCourseEvenWhenModelIsMocked() {
        AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
        AssistantSessionMessageMapper messageMapper = mock(AssistantSessionMessageMapper.class);
        LearnService learnService = mock(LearnService.class);
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        ResourceMapper resourceMapper = mock(ResourceMapper.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        AssistantEvidenceSupport assistantEvidenceSupport = mock(AssistantEvidenceSupport.class);

        when(courseMapper.selectById(100L)).thenReturn(course(100L));
        when(invoker.isMock()).thenReturn(true);
        when(learnService.enrolled(1L, 100L)).thenReturn(false);

        AssistantSessionService service = new AssistantSessionService(
            sessionMapper,
            messageMapper,
            learnService,
            invoker,
            courseMapper,
            sectionMapper,
            resourceMapper,
            jdbcTemplate,
            assistantEvidenceSupport
        );

        AiController.AssistantSessionSaveRequest request = new AiController.AssistantSessionSaveRequest(
            100L,
            "Forbidden course",
            java.util.List.of()
        );

        assertThatThrownBy(() -> service.createSession(1L, request))
            .isInstanceOf(BizException.class)
            .hasMessage("未报名该课程");
    }

    @Test
    void documentExistsReturnsTrueOnlyForPositiveCounts() {
        AssistantSessionService service = newServiceWithJdbcTemplate(jdbcTemplateWithDocumentCount(1));

        assertThat(invokeDocumentExists(service, 42L)).isTrue();
    }

    @Test
    void documentExistsPropagatesDatabaseExceptions() {
        JdbcTemplate failingJdbcTemplate = mock(JdbcTemplate.class);
        when(failingJdbcTemplate.queryForObject(any(String.class), eq(Integer.class), eq(42L)))
            .thenThrow(new DataAccessResourceFailureException("document lookup failed"));
        AssistantSessionService service = newServiceWithJdbcTemplate(failingJdbcTemplate);

        assertThatThrownBy(() -> invokeDocumentExists(service, 42L))
            .isInstanceOf(DataAccessResourceFailureException.class)
            .hasMessage("document lookup failed");
    }

    private List<AiController.AssistantSessionMessagePayload> invokeNormalize(AssistantSession session,
                                                                             AssistantSessionService service,
                                                                             List<AiController.AssistantSessionMessagePayload> payloads) {
        try {
            var method = AssistantSessionService.class.getDeclaredMethod(
                "normalizeMessages", AssistantSession.class, List.class, java.time.LocalDateTime.class);
            method.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<AiController.AssistantSessionMessagePayload> result =
                (List<AiController.AssistantSessionMessagePayload>) method.invoke(
                    service, session, payloads, java.time.LocalDateTime.now());
            return result;
        } catch (ReflectiveOperationException ex) {
            throw new RuntimeException(ex);
        }
    }

    private boolean invokeDocumentExists(AssistantSessionService service, Long documentId) {
        try {
            Method method = AssistantSessionService.class.getDeclaredMethod("documentExists", Long.class);
            method.setAccessible(true);
            return (boolean) method.invoke(service, documentId);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new RuntimeException(ex.getCause());
        } catch (ReflectiveOperationException ex) {
            throw new RuntimeException(ex);
        }
    }

    private AssistantSessionService newServiceWithJdbcTemplate(JdbcTemplate jdbcTemplate) {
        AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
        AssistantSessionMessageMapper messageMapper = mock(AssistantSessionMessageMapper.class);
        LearnService learnService = mock(LearnService.class);
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        ResourceMapper resourceMapper = mock(ResourceMapper.class);
        AssistantEvidenceSupport assistantEvidenceSupport = mock(AssistantEvidenceSupport.class);
        return new AssistantSessionService(
            sessionMapper,
            messageMapper,
            learnService,
            invoker,
            courseMapper,
            sectionMapper,
            resourceMapper,
            jdbcTemplate,
            assistantEvidenceSupport
        );
    }

    private JdbcTemplate jdbcTemplateWithDocumentCount(int count) {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class), eq(42L))).thenReturn(count);
        return jdbcTemplate;
    }

    private Course course(Long id) {
        Course course = new Course();
        course.setId(id);
        course.setTitle("Course " + id);
        return course;
    }

    private Section section(Long id, Long courseId) {
        Section section = new Section();
        section.setId(id);
        section.setCourseId(courseId);
        section.setTitle("Section " + id);
        return section;
    }

    private Resource resource(Long id, Long courseId, Long sectionId) {
        Resource resource = new Resource();
        resource.setId(id);
        resource.setCourseId(courseId);
        resource.setSectionId(sectionId);
        resource.setType("pdf");
        return resource;
    }
}
