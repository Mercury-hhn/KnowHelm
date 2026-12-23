package com.example.learning.config;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProtectedFileControllerTest {
    @org.junit.jupiter.api.io.TempDir
    java.nio.file.Path missingFileRoot;
    private static final String URL = "/files/example.pdf";
    private final FileStorageService storage = mock(FileStorageService.class);
    private final EnrollMapper enroll = mock(EnrollMapper.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ResourceMapper resources = mock(ResourceMapper.class);
    private final CourseMapper courses = mock(CourseMapper.class);
    private final SubmissionMapper submissions = mock(SubmissionMapper.class);
    private final AssignmentMapper assignments = mock(AssignmentMapper.class);
    private final ProtectedFileController controller = new ProtectedFileController(storage,
        resources, courses, enroll, submissions, assignments, jdbc);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", URL);

    private Authentication auth(String id, String role) {
        var user = User.withUsername(id).password("unused").authorities(role).build();
        return new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
    }

    @ParameterizedTest
    @ValueSource(strings = {"avatars/", "AVATARS/", "aVaTaRs/", "%41VATARS/", "A%76aTaRs/", "AVATARS%2f"})
    void privateAvatarNamespaceRejectsCaseAndEncodingBeforeGeneralAcl(String namespace) {
        var ownedStorage = spy(new FileStorageService(missingFileRoot.toString(), "/files/",
            org.springframework.util.unit.DataSize.ofMegabytes(1)));
        var guarded = new ProtectedFileController(ownedStorage, resources, courses, enroll,
            submissions, assignments, jdbc);
        String url = "/files/" + namespace + "1/" + "a".repeat(32) + ".png";
        for (String role : List.of("STUDENT", "TEACHER", "ADMIN")) {
            var failure = assertThrows(BizException.class,
                () -> guarded.download(new MockHttpServletRequest("GET", url), auth("1", role)));
            assertEquals(403, failure.getCode());
        }
        verifyNoInteractions(resources, courses, enroll, submissions, assignments, jdbc);
        verify(ownedStorage, never()).readStoredBytesByUrl(anyString());
        verify(ownedStorage, never()).readStoredBytesByUrl(anyString(), anyLong());
    }

    @BeforeEach
    void setup() {
        when(storage.readStoredBytesByUrl(URL)).thenReturn(new byte[]{1, 2});
        when(storage.resolveExtensionFromUrl(URL)).thenReturn("pdf");
        when(enroll.selectCount(any())).thenReturn(1L);
    }

    private void document(String visibility) {
        when(jdbc.queryForList(contains("FROM document"), eq(URL))).thenReturn(List.of(
            Map.of("user_id", 1L, "course_id", 10L, "class_id", 20L, "visibility", visibility)));
    }

    private void denied() {
        assertThrows(BizException.class, () -> controller.download(request, auth("2", "STUDENT")));
        verify(storage, never()).readStoredBytesByUrl(anyString());
    }

    @Test void privateDocumentRejectsAnotherCourseMember() { document("private"); denied(); }
    @Test void unknownVisibilityDoesNotBecomePublic() { document("PUBLIC"); denied(); }
    @Test void classDocumentRejectsAnotherClassInSameCourse() { document("class"); denied(); }

    @Test void classDocumentAllowsClassMembershipOnly() {
        document("class");
        when(jdbc.queryForList(contains("FROM classroom"), eq(20L), eq(2L), eq(2L)))
            .thenReturn(List.of(Map.of("exists", 1)));
        assertEquals(200, controller.download(request, auth("2", "STUDENT")).getStatusCode().value());
        verify(enroll, never()).selectCount(any());
    }

    @Test void courseDocumentAllowsEnrolledStudentWithoutCaching() {
        document("course");
        var response = controller.download(request, auth("2", "STUDENT"));
        assertEquals(200, response.getStatusCode().value());
        assertEquals("private, no-store", response.getHeaders().getFirst("Cache-Control"));
        assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
    }

    @Test void ownerAndAdministratorCanReadPrivateDocument() {
        document("private");
        assertEquals(200, controller.download(request, auth("1", "STUDENT")).getStatusCode().value());
        assertEquals(200, controller.download(request, auth("2", "ADMIN")).getStatusCode().value());
    }

    @Test void podcastRejectsAnotherCourseMemberButAllowsOwner() {
        when(jdbc.queryForList(contains("FROM podcast"), eq(URL)))
            .thenReturn(List.of(Map.of("user_id", 1L, "course_id", 10L)));
        denied();
        verify(enroll, never()).selectCount(any());
        assertEquals(200, controller.download(request, auth("1", "STUDENT")).getStatusCode().value());
    }

    @Test void anonymousRequestNeverReadsStorage() {
        assertThrows(BizException.class, () -> controller.download(request, null));
        verify(storage, never()).readStoredBytesByUrl(anyString());
    }

    @Test void authorizedMissingFilePropagatesNotFoundWithoutLeakingToOtherUsers() {
        var realStorage = new FileStorageService(
            missingFileRoot.toString(),
            "/files/", org.springframework.util.unit.DataSize.ofMegabytes(1));
        // The exact isolated directory contains no file and is owned by JUnit.
        var isolated = new ProtectedFileController(realStorage, resources, courses, enroll, submissions, assignments, jdbc);
        document("private");
        BizException denied = assertThrows(BizException.class,
            () -> isolated.download(request, auth("2", "STUDENT")));
        assertEquals(403, denied.getCode());
        BizException missing = assertThrows(BizException.class,
            () -> isolated.download(request, auth("1", "STUDENT")));
        assertEquals(404, missing.getCode());
        BizException anonymous = assertThrows(BizException.class, () -> isolated.download(request, null));
        assertEquals(401, anonymous.getCode());
    }

    @Test void clonedCoverAllowsTeacherOfTheSecondCourse() {
        Course original = course(10L, 1L);
        Course clone = course(11L, 2L);
        when(courses.selectList(any())).thenReturn(List.of(original, clone));
        when(enroll.selectCount(any())).thenReturn(0L);
        assertEquals(200, controller.download(request, auth("2", "TEACHER")).getStatusCode().value());
    }

    @Test void clonedResourceAllowsStudentEnrolledOnlyInTheSecondCourse() {
        course(10L, 1L);
        course(11L, 1L);
        when(resources.selectList(any())).thenReturn(List.of(resource(10L), resource(11L)));
        when(enroll.selectCount(any())).thenReturn(0L, 1L);
        assertEquals(200, controller.download(request, auth("2", "STUDENT")).getStatusCode().value());
        verify(enroll, times(2)).selectCount(any());
    }

    @Test void deniedCoverDoesNotHideAuthorizedResourceUsingTheSameFile() {
        Course cover = course(10L, 1L);
        when(courses.selectList(any())).thenReturn(List.of(cover));
        course(11L, 2L);
        when(resources.selectList(any())).thenReturn(List.of(resource(11L)));
        when(enroll.selectCount(any())).thenReturn(0L);
        assertEquals(200, controller.download(request, auth("2", "TEACHER")).getStatusCode().value());
    }

    @Test void sharedAttachmentAllowsOwnerOfLaterSubmission() {
        when(submissions.selectList(any())).thenReturn(List.of(submission(1L, 100L), submission(2L, 101L)));
        assertEquals(200, controller.download(request, auth("2", "STUDENT")).getStatusCode().value());
    }

    @Test void sharedAttachmentAllowsTeacherOfLaterAssignment() {
        when(submissions.selectList(any())).thenReturn(List.of(submission(1L, 100L), submission(3L, 101L)));
        Assignment first = new Assignment();
        first.setCourseId(10L);
        Assignment second = new Assignment();
        second.setCourseId(11L);
        when(assignments.selectById(100L)).thenReturn(first);
        when(assignments.selectById(101L)).thenReturn(second);
        course(10L, 1L);
        course(11L, 2L);
        assertEquals(200, controller.download(request, auth("2", "TEACHER")).getStatusCode().value());
    }

    @Test void multipleReferencesWithoutAnyPermissionStillRejectBeforeStorage() {
        Course cover = course(10L, 1L);
        when(courses.selectList(any())).thenReturn(List.of(cover));
        course(11L, 3L);
        when(resources.selectList(any())).thenReturn(List.of(resource(11L)));
        when(submissions.selectList(any())).thenReturn(List.of(submission(1L, 100L), submission(3L, 101L)));
        when(enroll.selectCount(any())).thenReturn(0L);
        BizException failure = assertThrows(BizException.class, () -> controller.download(request, auth("2", "STUDENT")));
        assertEquals(403, failure.getCode());
        verify(storage, never()).readStoredBytesByUrl(anyString());
    }

    private Course course(Long id, Long teacher) {
        Course course = new Course();
        course.setId(id);
        course.setTeacherId(teacher);
        when(courses.selectById(id)).thenReturn(course);
        return course;
    }

    private Resource resource(Long courseId) {
        Resource resource = new Resource();
        resource.setCourseId(courseId);
        return resource;
    }

    private Submission submission(Long userId, Long assignmentId) {
        Submission submission = new Submission();
        submission.setUserId(userId);
        submission.setAssignmentId(assignmentId);
        return submission;
    }
}
