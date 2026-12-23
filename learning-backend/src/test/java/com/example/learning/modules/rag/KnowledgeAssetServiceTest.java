package com.example.learning.modules.rag;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.rag.entity.KnowledgeAsset;
import com.example.learning.modules.rag.mapper.KnowledgeAssetMapper;
import com.example.learning.modules.rag.model.KnowledgeAssetView;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.times;

class KnowledgeAssetServiceTest {

    private KnowledgeAssetMapper assetMapper;
    private CourseMapper courseMapper;
    private ResourceMapper resourceMapper;
    private ClassroomMapper classroomMapper;
    private JdbcTemplate jdbcTemplate;
    private KnowledgeAssetService service;
    private AdminSettingsMapper settingsMapper;
    private RagEmbeddingSupport embeddingSupport;
    private DocumentParseSubService parseService;
    private FileStorageService fileStorageService;

    @BeforeEach
    void setUp() {
        initMybatisTableInfo(Course.class);
        initMybatisTableInfo(Resource.class);
        initMybatisTableInfo(Classroom.class);
        initMybatisTableInfo(KnowledgeAsset.class);
        assetMapper = mock(KnowledgeAssetMapper.class);
        courseMapper = mock(CourseMapper.class);
        resourceMapper = mock(ResourceMapper.class);
        classroomMapper = mock(ClassroomMapper.class);
        jdbcTemplate = mock(JdbcTemplate.class);
        settingsMapper = mock(AdminSettingsMapper.class);
        AdminSettings settings = new AdminSettings();
        settings.setEnableAi(true);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);
        embeddingSupport = mock(RagEmbeddingSupport.class);
        parseService = mock(DocumentParseSubService.class);
        fileStorageService = mock(FileStorageService.class);
        service = new KnowledgeAssetService(
            assetMapper,
            courseMapper,
            resourceMapper,
            classroomMapper,
            jdbcTemplate,
            embeddingSupport,
            parseService,
            fileStorageService,
            new AdminSettingsService(settingsMapper)
        );
    }

    @Test
    void disabledAutoIndexDoesNotReadFilesOrCreateAssets() {
        AdminSettings settings = new AdminSettings();
        settings.setEnableAi(false);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);
        Resource resource = new Resource();
        resource.setId(1L);
        resource.setUrl("/files/resources/lesson.pdf");

        assertNull(service.autoIndexResourceFile(resource, 10L));

        verifyNoInteractions(assetMapper, courseMapper, resourceMapper, classroomMapper,
            jdbcTemplate, embeddingSupport, parseService, fileStorageService);
        verify(settingsMapper).selectCurrentById(1L);
        verifyNoMoreInteractions(settingsMapper);
    }

    @Test
    void disabledManualIngestionRejectsBeforeReadingFilesOrWritingAssets() {
        AdminSettings settings = new AdminSettings();
        settings.setEnableAi(false);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);
        MultipartFile file = mock(MultipartFile.class);

        assertEquals(503, assertThrows(BizException.class,
            () -> service.ingestResourceFile(1L, 10L)).getCode());
        assertEquals(503, assertThrows(BizException.class,
            () -> service.ingestResourceTranscript(1L, 10L, "字幕", "字幕内容")).getCode());
        assertEquals(503, assertThrows(BizException.class,
            () -> service.ingestResourceTranscriptFile(1L, 10L, "字幕", file)).getCode());
        assertEquals(503, assertThrows(BizException.class,
            () -> service.ingestPodcastScript(1L, 10L, 100L, 20L, "播客", "脚本")).getCode());

        verifyNoInteractions(assetMapper, courseMapper, resourceMapper, classroomMapper,
            jdbcTemplate, embeddingSupport, parseService, fileStorageService, file);
        verify(settingsMapper, times(4)).selectCurrentById(1L);
        verifyNoMoreInteractions(settingsMapper);
    }

    private void initMybatisTableInfo(Class<?> entityType) {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), entityType);
    }

    @Test
    void teacherListKeepsSelfAssetsAndHidesAnyConflictingNonOwnerRelation() {
        Long teacherId = 10L;
        KnowledgeAsset courseAsset = asset(1L, 20L, 100L, null, null, null, "course visible");
        KnowledgeAsset resourceAsset = asset(2L, 20L, null, 300L, null, null, "resource visible");
        KnowledgeAsset classAsset = asset(3L, 20L, null, null, 400L, null, "class visible");
        KnowledgeAsset podcastAsset = asset(4L, 20L, null, null, null, 500L, "podcast visible");
        KnowledgeAsset selfConflictAsset = asset(5L, teacherId, 101L, 301L, null, null, "self visible");
        KnowledgeAsset conflictingAsset = asset(6L, 20L, 100L, 301L, null, null, "conflict hidden");
        KnowledgeAsset foreignAsset = asset(7L, 20L, 101L, 301L, 401L, 501L, "foreign hidden");

        Course ownedCourse = new Course();
        ownedCourse.setId(100L);
        Resource ownedResource = new Resource();
        ownedResource.setId(300L);
        Classroom ownedClass = new Classroom();
        ownedClass.setId(400L);

        when(assetMapper.selectList(any())).thenReturn(List.of(
            courseAsset, resourceAsset, classAsset, podcastAsset, selfConflictAsset, conflictingAsset, foreignAsset));
        when(courseMapper.selectList(any())).thenReturn(List.of(ownedCourse));
        when(resourceMapper.selectList(any())).thenReturn(List.of(ownedResource));
        when(classroomMapper.selectList(any())).thenReturn(List.of(ownedClass));
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(500L));

        List<Long> ids = service.listAssets(null, null, null, null, teacherId, false)
            .stream()
            .map(KnowledgeAssetView::id)
            .toList();

        assertTrue(ids.containsAll(List.of(1L, 2L, 3L, 5L)));
        assertFalse(ids.contains(4L)); // A related course/podcast never shares another owner's script.
        assertFalse(ids.contains(6L));
        assertFalse(ids.contains(7L));
    }

    @Test
    void teacherCannotExtractOtherTeacherAssetByAssetId() {
        Long teacherId = 10L;
        KnowledgeAsset foreignAsset = asset(42L, 20L, 200L, null, null, null, "foreign text");

        when(assetMapper.selectById(42L)).thenReturn(foreignAsset);
        when(courseMapper.selectList(any())).thenReturn(List.of());
        when(resourceMapper.selectList(any())).thenReturn(List.of());
        when(classroomMapper.selectList(any())).thenReturn(List.of());
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());

        BizException ex = assertThrows(BizException.class,
            () -> service.loadAuthorizedAssetText(42L, null, teacherId, false));

        assertEquals(403, ex.getCode());
    }

    @Test
    void extractRejectsForgedCourseIdMismatchBeforeReturningText() {
        Long teacherId = 10L;
        KnowledgeAsset ownedAsset = asset(42L, teacherId, 100L, null, null, null, "owned text");

        when(assetMapper.selectById(42L)).thenReturn(ownedAsset);

        BizException ex = assertThrows(BizException.class,
            () -> service.loadAuthorizedAssetText(42L, 101L, teacherId, false));

        assertEquals(403, ex.getCode());
    }

    @Test
    void extractRejectsSelfOwnedAssetWhenRelationPointsOutsideTeacherScope() {
        Long teacherId = 10L;
        KnowledgeAsset ownedForeignCourseAsset = asset(42L, teacherId, 200L, null, null, null, "owned foreign text");
        Course ownedCourse = new Course();
        ownedCourse.setId(100L);

        when(assetMapper.selectById(42L)).thenReturn(ownedForeignCourseAsset);
        when(courseMapper.selectList(any())).thenReturn(List.of(ownedCourse));
        when(resourceMapper.selectList(any())).thenReturn(List.of());
        when(classroomMapper.selectList(any())).thenReturn(List.of());
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());

        BizException ex = assertThrows(BizException.class,
            () -> service.loadAuthorizedAssetText(42L, null, teacherId, false));

        assertEquals(403, ex.getCode());
    }

    private KnowledgeAsset asset(Long id,
                                 Long ownerId,
                                 Long courseId,
                                 Long resourceId,
                                 Long classId,
                                 Long podcastId,
                                 String text) {
        KnowledgeAsset asset = new KnowledgeAsset();
        asset.setId(id);
        asset.setOwnerId(ownerId);
        asset.setCourseId(courseId);
        asset.setResourceId(resourceId);
        asset.setClassId(classId);
        asset.setPodcastId(podcastId);
        asset.setTextContent(text);
        asset.setStatus("READY");
        asset.setChunkCount(1);
        return asset;
    }
}
