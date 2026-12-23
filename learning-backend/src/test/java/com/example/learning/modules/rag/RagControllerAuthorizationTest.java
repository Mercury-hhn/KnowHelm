package com.example.learning.modules.rag;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.rag.model.RagChunk;
import com.example.learning.modules.rag.model.RagDocumentView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagControllerAuthorizationTest {

    private RagService ragService;
    private DocumentRagService documentRagService;
    private EnrollMapper enrollMapper;
    private ClassMemberMapper classMemberMapper;
    private RagAuthorizationService authorizationService;
    private RagController controller;

    @BeforeEach
    void setUp() {
        ragService = mock(RagService.class);
        documentRagService = mock(DocumentRagService.class);
        enrollMapper = mock(EnrollMapper.class);
        classMemberMapper = mock(ClassMemberMapper.class);
        authorizationService = mock(RagAuthorizationService.class);
        controller = new RagController(ragService, documentRagService, enrollMapper, classMemberMapper, authorizationService);
    }

    @Test
    void teacherRawIngestUsesResolvedAuthenticatedOwner() {
        Authentication teacher = auth(2L, "TEACHER");
        var request = new RagController.RagRawRequest(
            "manual",
            2L,
            10L,
            null,
            "course",
            "supervised learning content"
        );
        when(authorizationService.resolveWriteScope(teacher, 2L, 10L, null))
            .thenReturn(new RagAuthorizationService.RagScope(2L, 10L, null));
        when(ragService.ingestRawText("manual", 2L, 10L, null, "course", "supervised learning content"))
            .thenReturn(List.of(101L, 102L));

        var response = controller.ingestRaw(request, teacher);

        assertThat(response.getData().ids()).containsExactly(101L, 102L);
        verify(ragService).ingestRawText("manual", 2L, 10L, null, "course", "supervised learning content");
    }

    @Test
    void teacherSearchWithCrossTeacherOwnerDoesNotCallRagService() {
        Authentication teacher = auth(2L, "TEACHER");
        when(authorizationService.resolveTeacherOwnedScope(teacher, 9L, 10L, null))
            .thenThrow(new BizException(404, "资源不存在或无权访问"));

        assertThatThrownBy(() -> controller.search("监督学习", 10L, null, 9L, 5, teacher))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("无权访问");

        verifyNoInteractions(ragService);
    }

    @Test
    void teacherRawIngestCrossTeacherCourseDoesNotCallRagService() {
        RagService localRagService = mock(RagService.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        ClassroomMapper classroomMapper = mock(ClassroomMapper.class);
        RagAuthorizationService realAuthorization = new RagAuthorizationService(
            courseMapper,
            classroomMapper,
            mock(JdbcTemplate.class)
        );
        RagController localController = new RagController(
            localRagService,
            documentRagService,
            enrollMapper,
            classMemberMapper,
            realAuthorization
        );
        Course otherTeacherCourse = new Course();
        otherTeacherCourse.setId(10L);
        otherTeacherCourse.setTeacherId(99L);
        when(courseMapper.selectById(10L)).thenReturn(otherTeacherCourse);

        var request = new RagController.RagRawRequest(
            "manual",
            2L,
            10L,
            null,
            "course",
            "cross teacher content"
        );

        assertThatThrownBy(() -> localController.ingestRaw(request, auth(2L, "TEACHER")))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("无权访问");

        verifyNoInteractions(localRagService);
    }

    @Test
    void teacherSearchPassesAuthenticatedOwnerAndDoesNotReturnOtherChunks() {
        Authentication teacher = auth(2L, "TEACHER");
        when(authorizationService.resolveTeacherOwnedScope(teacher, null, 10L, null))
            .thenReturn(new RagAuthorizationService.RagScope(2L, 10L, null));
        when(ragService.search("监督学习", 10L, null, 2L, 5))
            .thenReturn(List.of(new RagChunk(
                1L,
                "teacher-note",
                2L,
                10L,
                null,
                "course",
                "teacher owned content",
                Map.of(),
                0.12d
            )));

        var response = controller.search("监督学习", 10L, null, null, 5, teacher);

        assertThat(response.getData()).hasSize(1);
        assertThat(response.getData().get(0).content()).isEqualTo("teacher owned content");
        verify(ragService).search("监督学习", 10L, null, 2L, 5);
    }

    @Test
    void teacherSearchWithoutExplicitScopeUsesOwnerOnlySearch() {
        Authentication teacher = auth(2L, "TEACHER");
        when(authorizationService.resolveTeacherOwnedScope(teacher, null, null, null))
            .thenReturn(new RagAuthorizationService.RagScope(2L, null, null));
        when(ragService.searchOwnedOnly("监督学习", null, null, 2L, 5))
            .thenReturn(List.of(new RagChunk(
                1L,
                "teacher-note",
                2L,
                10L,
                null,
                "course",
                "teacher owned content",
                Map.of(),
                0.12d
            )));

        var response = controller.search("监督学习", null, null, null, 5, teacher);

        assertThat(response.getData()).hasSize(1);
        assertThat(response.getData().get(0).content()).isEqualTo("teacher owned content");
        verify(ragService).searchOwnedOnly("监督学习", null, null, 2L, 5);
    }

    @Test
    void teacherListDocumentsIsNotGlobalPrivileged() {
        Authentication teacher = auth(2L, "TEACHER");
        when(documentRagService.listDocuments(2L, 10L, false))
            .thenReturn(List.of(new RagDocumentView(
                7L,
                2L,
                10L,
                null,
                "teacher.pdf",
                "pdf",
                "/files/teacher.pdf",
                "READY",
                3,
                LocalDateTime.now()
            )));

        var response = controller.listDocuments(10L, teacher);

        assertThat(response.getData()).hasSize(1);
        verify(authorizationService).requireTeacherCourse(teacher, 10L);
        verify(documentRagService).listDocuments(2L, 10L, false);
    }

    @Test
    void teacherReindexPrechecksDocumentAndDoesNotUsePrivilegedMode() {
        Authentication teacher = auth(2L, "TEACHER");
        when(documentRagService.reindexDocument(7L, 2L, false))
            .thenReturn(new DocumentRagService.IngestResult(7L, 3, "/files/teacher.pdf", "READY"));

        var response = controller.reindexDoc(7L, teacher);

        assertThat(response.getData().documentId()).isEqualTo(7L);
        verify(authorizationService).requireTeacherDocumentAccess(teacher, 7L);
        verify(documentRagService).reindexDocument(7L, 2L, false);
    }

    @Test
    void adminRebuildKeepsGlobalScope() {
        Authentication admin = auth(1L, "ADMIN");
        var request = new RagController.RagRebuildRequest(10L, null);
        when(authorizationService.resolveTeacherOwnedScope(admin, null, 10L, null))
            .thenReturn(new RagAuthorizationService.RagScope(null, 10L, null));
        when(documentRagService.rebuildDocuments(10L, null, 1L, true))
            .thenReturn(new com.example.learning.modules.rag.model.RagRebuildResultView(0, 0, 0, List.of()));

        controller.rebuild(request, admin);

        verify(documentRagService).rebuildDocuments(10L, null, 1L, true);
    }

    @Test
    void studentPrivateUploadWithoutCourseOrClassScopeIsAllowed() {
        Authentication student = auth(7L, "STUDENT");
        var file = new MockMultipartFile("file", "notes.txt", "text/plain", "notes".getBytes());
        when(documentRagService.ingestDocument(file, 7L, null, null, "private"))
            .thenReturn(new DocumentRagService.IngestResult(9L, 1, "/files/notes.txt", "READY"));

        var response = controller.uploadDoc(file, null, null, "private", student);

        assertThat(response.getData().documentId()).isEqualTo(9L);
        verify(documentRagService).ingestDocument(file, 7L, null, null, "private");
    }

    @Test
    void studentPrivateUploadRequiresCourseEnrollmentWhenCourseScopeIsProvided() {
        Authentication student = auth(7L, "STUDENT");
        var file = new MockMultipartFile("file", "notes.txt", "text/plain", "notes".getBytes());
        when(enrollMapper.selectCount(any())).thenReturn(0L);

        assertThatThrownBy(() -> controller.uploadDoc(file, 42L, null, "private", student))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("未加入该课程");

        verifyNoInteractions(documentRagService);
    }

    @Test
    void studentPrivateUploadRequiresClassMembershipWhenClassScopeIsProvided() {
        Authentication student = auth(7L, "STUDENT");
        var file = new MockMultipartFile("file", "notes.txt", "text/plain", "notes".getBytes());
        when(classMemberMapper.selectCount(any())).thenReturn(0L);

        assertThatThrownBy(() -> controller.uploadDoc(file, null, 88L, "private", student))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("未加入该班级");

        verifyNoInteractions(documentRagService);
    }

    @Test
    void enrolledStudentCanBindPrivateUploadToCourseAndClass() {
        Authentication student = auth(7L, "STUDENT");
        var file = new MockMultipartFile("file", "notes.txt", "text/plain", "notes".getBytes());
        when(enrollMapper.selectCount(any())).thenReturn(1L);
        when(classMemberMapper.selectCount(any())).thenReturn(1L);
        when(documentRagService.ingestDocument(file, 7L, 42L, 88L, "private"))
            .thenReturn(new DocumentRagService.IngestResult(10L, 1, "/files/notes.txt", "READY"));

        var response = controller.uploadDoc(file, 42L, 88L, "private", student);

        assertThat(response.getData().documentId()).isEqualTo(10L);
        verify(documentRagService).ingestDocument(file, 7L, 42L, 88L, "private");
    }

    private Authentication auth(Long userId, String authority) {
        var authorities = AuthorityUtils.createAuthorityList(authority);
        return new UsernamePasswordAuthenticationToken(
            new User(String.valueOf(userId), "N/A", authorities),
            null,
            authorities
        );
    }
}
