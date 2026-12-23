package com.example.learning.modules.knowledge;

import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.knowledge.mapper.KnowledgeEntityMapper;
import com.example.learning.modules.knowledge.service.KnowledgeGraphAuthorizationService;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeGraphAuthorizationServiceTest {

    private final CourseMapper courseMapper = mock(CourseMapper.class);
    private final EnrollMapper enrollMapper = mock(EnrollMapper.class);
    private final KnowledgeEntityMapper entityMapper = mock(KnowledgeEntityMapper.class);
    private final KnowledgeGraphAuthorizationService authorizationService =
        new KnowledgeGraphAuthorizationService(courseMapper, enrollMapper, entityMapper);

    @Test
    void teacherCanWriteOwnCourseButNotOtherTeacherCourse() {
        when(courseMapper.selectCount(any())).thenReturn(1L, 0L);

        assertThatCode(() -> authorizationService.assertCanWriteCourse(auth("100", "TEACHER"), 7L))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> authorizationService.assertCanWriteCourse(auth("200", "TEACHER"), 7L))
            .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void studentCanReadOnlyEnrolledCourse() {
        when(enrollMapper.selectCount(any())).thenReturn(1L, 0L);

        assertThatCode(() -> authorizationService.assertCanReadCourse(auth("300", "STUDENT"), 8L))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> authorizationService.assertCanReadCourse(auth("301", "STUDENT"), 8L))
            .isInstanceOf(AccessDeniedException.class);
        verify(courseMapper, never()).selectCount(any());
    }

    @Test
    void teacherCanReadOnlyOwnCourseAndAdminCanReadGlobally() {
        when(courseMapper.selectCount(any())).thenReturn(1L, 0L);

        assertThatCode(() -> authorizationService.assertCanReadCourse(auth("100", "TEACHER"), 9L))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> authorizationService.assertCanReadCourse(auth("200", "TEACHER"), 9L))
            .isInstanceOf(AccessDeniedException.class);
        assertThatCode(() -> authorizationService.assertCanReadCourse(auth("1", "ADMIN"), 9L))
            .doesNotThrowAnyException();
    }

    @Test
    void relatedEntityResolvesCourseBeforeAuthorizationAndFailsClosedWhenMissing() {
        when(entityMapper.findCourseIdById(42L)).thenReturn(11L);
        when(entityMapper.findCourseIdById(99L)).thenReturn(null);
        when(enrollMapper.selectCount(any())).thenReturn(1L);

        assertThatCode(() -> authorizationService.assertCanReadRelatedEntity(auth("300", "STUDENT"), 42L))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> authorizationService.assertCanReadRelatedEntity(auth("300", "STUDENT"), 99L))
            .isInstanceOf(AccessDeniedException.class);
    }

    private Authentication auth(String userId, String role) {
        return new UsernamePasswordAuthenticationToken(
            new User(userId, "N/A", List.of(new SimpleGrantedAuthority(role))),
            null,
            List.of(new SimpleGrantedAuthority(role))
        );
    }
}
