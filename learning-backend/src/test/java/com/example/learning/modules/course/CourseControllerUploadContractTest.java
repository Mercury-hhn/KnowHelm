package com.example.learning.modules.course;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.controller.CourseController;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.service.CourseAiProfileService;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.learn.service.LearnService;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CourseControllerUploadContractTest {

    private CourseService courseService;
    private FileStorageService fileStorageService;
    private KnowledgeAssetService knowledgeAssetService;
    private CourseController controller;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        courseService = mock(CourseService.class);
        fileStorageService = mock(FileStorageService.class);
        LearnService learnService = mock(LearnService.class);
        CourseAiProfileService courseAiProfileService = mock(CourseAiProfileService.class);
        knowledgeAssetService = mock(KnowledgeAssetService.class);
        when(knowledgeAssetService.isIndexingEnabled()).thenReturn(true);
        controller = new CourseController(
            courseService,
            fileStorageService,
            learnService,
            courseAiProfileService,
            providerOf(knowledgeAssetService)
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void uploadKeepsResourceCreatedButReportsIndexFailureAndRetryEndpoint() throws Exception {
        Resource created = new Resource();
        created.setId(99L);
        created.setCourseId(10L);
        created.setType("pdf");
        created.setUrl("/resources/2026-08-17/demo.pdf");
        created.setSize(128L);

        when(fileStorageService.store(any())).thenReturn(new FileStorageService.StoredFile(
            "/resources/2026-08-17/demo.pdf",
            "2026-08-17/demo.pdf",
            128L,
            "pdf",
            "demo.pdf"
        ));
        when(courseService.createResource(any(Resource.class), eq(2L), eq(false))).thenReturn(created);
        when(knowledgeAssetService.autoIndexResourceFile(created, 2L))
            .thenThrow(new BizException(500, "向量生成失败"));

        MockMultipartFile file = new MockMultipartFile(
            "file",
            "demo.pdf",
            "application/pdf",
            "pdf bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/resources/upload")
                .file(file)
                .param("courseId", "10")
                .param("type", "pdf")
                .principal(new UsernamePasswordAuthenticationToken(
                    new User("2", "password", java.util.List.of(new SimpleGrantedAuthority("TEACHER"))),
                    "password",
                    java.util.List.of(new SimpleGrantedAuthority("TEACHER"))
                )))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.id", is(99)))
            .andExpect(jsonPath("$.data.url", is("/resources/2026-08-17/demo.pdf")))
            .andExpect(jsonPath("$.data.indexingStatus", is("FAILED")))
            .andExpect(jsonPath("$.data.indexingMessage", is("资源已上传，但知识索引失败，请稍后重试")))
            .andExpect(jsonPath("$.data.indexingRetryEndpoint", is("/api/resources/99/knowledge/reindex")));

        verify(courseService).createResource(any(Resource.class), eq(2L), eq(false));
        verify(courseService).assertResourceUploadTarget(10L, null, 2L, false);
        verify(knowledgeAssetService).autoIndexResourceFile(created, 2L);
    }

    @Test
    void disabledAiKeepsUploadedResourceWithoutStartingIndexing() throws Exception {
        Resource created = new Resource();
        created.setId(99L);
        created.setCourseId(10L);
        created.setUrl("/files/resources/demo.pdf");
        when(fileStorageService.store(any())).thenReturn(new FileStorageService.StoredFile(
            "/files/resources/demo.pdf", "resources/demo.pdf", 128L, "pdf", "demo.pdf"));
        when(courseService.createResource(any(Resource.class), eq(2L), eq(false))).thenReturn(created);
        when(knowledgeAssetService.isIndexingEnabled()).thenReturn(false);
        MockMultipartFile file = new MockMultipartFile(
            "file", "demo.pdf", "application/pdf", "pdf bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/resources/upload")
                .file(file)
                .param("courseId", "10")
                .param("type", "pdf")
                .principal(teacherAuthentication(2L)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id", is(99)))
            .andExpect(jsonPath("$.data.url", is("/files/resources/demo.pdf")))
            .andExpect(jsonPath("$.data.indexingStatus", is("DISABLED")))
            .andExpect(jsonPath("$.data.indexingMessage", is("资源已上传，AI 功能已被管理员关闭，未进行知识索引")))
            .andExpect(jsonPath("$.data.indexingRetryEndpoint").doesNotExist());

        verify(fileStorageService).store(file);
        verify(courseService).createResource(any(Resource.class), eq(2L), eq(false));
        verify(knowledgeAssetService, never()).autoIndexResourceFile(any(), any());
        verify(fileStorageService, never()).readStoredBytesByUrl(any());
    }

    @Test
    void uploadReportsDisabledWhenSwitchChangesBeforeAutomaticIndexing() {
        Resource created = new Resource();
        created.setId(99L);
        when(fileStorageService.store(any())).thenReturn(new FileStorageService.StoredFile(
            "/files/resources/demo.pdf", "resources/demo.pdf", 128L, "pdf", "demo.pdf"));
        when(courseService.createResource(any(Resource.class), eq(2L), eq(false))).thenReturn(created);
        when(knowledgeAssetService.isIndexingEnabled()).thenReturn(true, false);
        when(knowledgeAssetService.autoIndexResourceFile(created, 2L)).thenReturn(null);
        MockMultipartFile file = new MockMultipartFile(
            "file", "demo.pdf", "application/pdf", "pdf bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        controller.upload(file, 10L, null, "pdf", teacherAuthentication(2L));

        org.junit.jupiter.api.Assertions.assertEquals("DISABLED", created.getIndexingStatus());
        org.junit.jupiter.api.Assertions.assertNull(created.getIndexingRetryEndpoint());
        verify(courseService).createResource(any(Resource.class), eq(2L), eq(false));
    }

    @Test
    void failedResourceTransactionCleansUploadedFileAndPreservesOriginalFailure() {
        FileStorageService.StoredFile stored = new FileStorageService.StoredFile(
            "/files/resources/failed.pdf", "resources/failed.pdf", 128L, "pdf", "failed.pdf");
        when(fileStorageService.store(any())).thenReturn(stored);
        BizException failure = new BizException(409, "资源记录保存失败");
        when(courseService.createResource(any(Resource.class), eq(2L), eq(false))).thenThrow(failure);

        MockMultipartFile file = new MockMultipartFile(
            "file", "failed.pdf", "application/pdf", "pdf bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        assertThrows(BizException.class, () -> controller.upload(
            file, 10L, null, "pdf", teacherAuthentication(2L)));

        verify(fileStorageService).deleteByUrl(stored.url());
        verifyNoInteractions(knowledgeAssetService);
    }

    @Test
    void uploadRejectsForeignCourseBeforeStoringFile() {
        MockMultipartFile file = new MockMultipartFile(
            "file",
            "demo.pdf",
            "application/pdf",
            "pdf bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );
        doThrow(new BizException(403, "无权操作该课程"))
            .when(courseService).assertResourceUploadTarget(10L, null, 2L, false);

        assertThrows(BizException.class, () -> controller.upload(
            file,
            10L,
            null,
            "pdf",
            teacherAuthentication(2L)
        ));

        verify(courseService).assertResourceUploadTarget(10L, null, 2L, false);
        verify(fileStorageService, never()).store(any());
        verify(courseService, never()).createResource(any(Resource.class), any(), anyBoolean());
    }

    @Test
    void uploadRejectsSectionFromAnotherCourseBeforeStoringFile() {
        MockMultipartFile file = new MockMultipartFile(
            "file",
            "demo.pdf",
            "application/pdf",
            "pdf bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );
        doThrow(new BizException(400, "章节不属于该课程"))
            .when(courseService).assertResourceUploadTarget(10L, 77L, 2L, false);

        assertThrows(BizException.class, () -> controller.upload(
            file,
            10L,
            77L,
            "pdf",
            teacherAuthentication(2L)
        ));

        verify(courseService).assertResourceUploadTarget(10L, 77L, 2L, false);
        verify(fileStorageService, never()).store(any());
        verify(courseService, never()).createResource(any(Resource.class), any(), anyBoolean());
    }

    private UsernamePasswordAuthenticationToken teacherAuthentication(Long userId) {
        return new UsernamePasswordAuthenticationToken(
            new User(String.valueOf(userId), "password", java.util.List.of(new SimpleGrantedAuthority("TEACHER"))),
            "password",
            java.util.List.of(new SimpleGrantedAuthority("TEACHER"))
        );
    }

    private <T> ObjectProvider<T> providerOf(T instance) {
        return new ObjectProvider<>() {
            @Override
            public T getObject(Object... args) {
                return instance;
            }

            @Override
            public T getIfAvailable() {
                return instance;
            }

            @Override
            public T getIfUnique() {
                return instance;
            }

            @Override
            public T getObject() {
                return instance;
            }
        };
    }
}
