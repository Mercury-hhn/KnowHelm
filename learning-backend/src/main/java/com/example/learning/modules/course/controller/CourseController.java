package com.example.learning.modules.course.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.CourseAiProfile;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.model.CourseCoverUploadView;
import com.example.learning.modules.course.model.CourseDetailView;
import com.example.learning.modules.course.model.CourseResourceView;
import com.example.learning.modules.course.model.CourseSectionView;
import com.example.learning.modules.rag.model.KnowledgeAssetView;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import com.example.learning.modules.course.service.CourseAiProfileService;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.learn.service.LearnService;
import com.example.learning.storage.FileStorageService;
import com.example.learning.modules.teachingwrite.TeachingWriteService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestHeader;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 课程相关接口：提供分页检索、详情、教师端管理及资源上传。
 */
@Slf4j
@RestController
@RequestMapping("/api")
public class CourseController {

    private final CourseService courseService;
    private final FileStorageService fileStorageService;
    private final LearnService learnService;
    private final CourseAiProfileService courseAiProfileService;
    private final KnowledgeAssetService knowledgeAssetService;
    @Autowired private TeachingWriteService teachingWrites;

    public CourseController(CourseService courseService,
                            FileStorageService fileStorageService,
                            LearnService learnService,
                            CourseAiProfileService courseAiProfileService,
                            ObjectProvider<KnowledgeAssetService> knowledgeAssetServiceProvider) {
        this.courseService = courseService;
        this.fileStorageService = fileStorageService;
        this.learnService = learnService;
        this.courseAiProfileService = courseAiProfileService;
        this.knowledgeAssetService = knowledgeAssetServiceProvider.getIfAvailable();
    }



    /**
     * 分页查询课程。
     */
    @GetMapping("/courses")
    public ApiResponse<Page<Course>> list(@RequestParam(required = false) String kw,
                                          @RequestParam(required = false) String tag,
                                          @RequestParam(required = false) String sort,
                                          @RequestParam(defaultValue = "1") long page,
                                          @RequestParam(defaultValue = "10") long size) {
        return ApiResponse.ok(courseService.queryCourses(kw, tag, sort, page, size));
    }

    /**
     * 教师端课程列表（管理员返回已发布课程全集）。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/courses/teaching")
    public ApiResponse<List<Course>> teachingCourses(Authentication authentication) {
        if (SecurityUtils.isAdmin(authentication)) {
            return ApiResponse.ok(courseService.listAllCourses());
        }
        return ApiResponse.ok(courseService.listTeachingCourses(SecurityUtils.currentUserIdOrNull(authentication)));
    }

    /**
     * 课程详情，包含章节及资源。
     */
    @GetMapping("/courses/{id}")
    public ApiResponse<CourseDetailView> detail(@PathVariable Long id, Authentication authentication) {
        CourseService.CourseDetail detail = courseService.detail(id, SecurityUtils.currentUserIdOrNull(authentication), SecurityUtils.isAdmin(authentication));

        List<CourseSectionView> sectionList = detail.sections().stream().map(section -> {
            List<CourseResourceView> resources = detail.sectionResources().getOrDefault(section.getId(), List.of())
                .stream()
                .map(item -> toResourceView(item, Map.of()))
                .toList();
            return new CourseSectionView(section.getId(), section.getTitle(), section.getSort(), resources);
        }).toList();

        List<CourseResourceView> unassignedResources = detail.sectionResources().getOrDefault(0L, List.of())
            .stream()
            .map(item -> toResourceView(item, Map.of()))
            .toList();

        return ApiResponse.ok(new CourseDetailView(detail.course(), sectionList, unassignedResources));
    }

    /**
     * 课程章节列表（兼容旧前端调用）。
     */
    @GetMapping("/courses/{id}/sections")
    public ApiResponse<List<Section>> sections(@PathVariable Long id, Authentication authentication) {
        return ApiResponse.ok(courseService.listVisibleSectionsByCourseId(id, SecurityUtils.currentUserIdOrNull(authentication), SecurityUtils.isAdmin(authentication)));
    }

    /**
     * 教师创建课程。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/courses")
    public ApiResponse<Course> create(@Valid @RequestBody Course course, Authentication authentication,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String requestKey) {
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Course created = requestKey == null ? courseService.createCourse(course, operatorId, isAdmin)
            : teachingWrites.createCourse(requestKey, course, operatorId, isAdmin);
        log.info("[COURSE][CREATE] operator={} admin={} course={} teacher={}", operatorId, isAdmin, created.getId(), created.getTeacherId());
        return ApiResponse.ok(created);
    }

    /**
     * 克隆课程（包括章节、资源）。
     * 教师：仅可克隆自己名下课程且克隆到自己名下。
     * 管理员：可克隆任意课程，并可通过 body 指定 targetTeacherId。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/courses/{id}/clone")
    public ApiResponse<Course> cloneCourse(@PathVariable Long id,
                                           @RequestBody(required = false) java.util.Map<String, Object> body,
                                           Authentication authentication,
                                           @RequestHeader(value = "Idempotency-Key", required = false) String requestKey) {
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Long targetTeacherId = null;
        if (body != null && body.get("targetTeacherId") != null) {
            Object v = body.get("targetTeacherId");
            if (v instanceof Number n) targetTeacherId = n.longValue();
            else if (v instanceof String s && !s.isBlank()) {
                try { targetTeacherId = Long.parseLong(s.trim()); } catch (NumberFormatException e) {
                    // FUNC-015 FIX: 补充异常日志
                    log.warn("[COURSE] Invalid targetTeacherId format: {}", s);
                }
            }
        }
        Course cloned = requestKey == null ? courseService.cloneCourse(id, operatorId, isAdmin, targetTeacherId)
            : teachingWrites.cloneCourse(requestKey, id, operatorId, isAdmin, targetTeacherId);
        log.info("[COURSE][CLONE] operator={} admin={} source={} clone={} teacher={}",
            operatorId, isAdmin, id, cloned.getId(), cloned.getTeacherId());
        return ApiResponse.ok(cloned);
    }
    /**
     * 上传课程封面。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/courses/cover")
    public ApiResponse<CourseCoverUploadView> uploadCover(@RequestParam("file") MultipartFile file,
                                                          Authentication authentication) {
        Long teacherId = SecurityUtils.currentUserIdOrNull(authentication);
        if (teacherId == null) {
            throw new BizException(401, "未登录或会话已过期");
        }
        FileStorageService.ImageAsset asset = fileStorageService.storeImageWithVariants(file);
        log.info("[COURSE][COVER][UPLOAD] teacher={} url={}", teacherId, asset.originalUrl());
        return ApiResponse.ok(new CourseCoverUploadView(asset.originalUrl(), asset.variants()));
    }

    /**
     * 获取课程 AI 配置，如无记录则返回自动生成的草稿（不落库）。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/courses/{id}/ai-profile")
    public ApiResponse<CourseAiProfile> getAiProfile(@PathVariable Long id, Authentication authentication) {
        CourseAiProfile profile = courseAiProfileService.loadDraft(id, SecurityUtils.currentUserIdOrNull(authentication), SecurityUtils.isAdmin(authentication));
        return ApiResponse.ok(profile);
    }

    /**
     * 保存或更新课程 AI 配置。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/courses/{id}/ai-profile")
    public ApiResponse<CourseAiProfile> saveAiProfile(@PathVariable Long id,
                                                      @Valid @RequestBody CourseAiProfileRequest request,
                                                      Authentication authentication) {
        CourseAiProfile payload = request.toEntity();
        CourseAiProfile profile = courseAiProfileService.saveProfile(id, SecurityUtils.currentUserIdOrNull(authentication), SecurityUtils.isAdmin(authentication), payload);
        log.info("[COURSE][AI-PROFILE][SAVE] operator={} course={} enabled={}",
            SecurityUtils.currentUserIdOrNull(authentication), id, profile.getEnabled());
        return ApiResponse.ok(profile);
    }

    /**
     * 删除课程 AI 配置，重置为未启用状态。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @DeleteMapping("/courses/{id}/ai-profile")
    public ApiResponse<Void> deleteAiProfile(@PathVariable Long id, Authentication authentication) {
        courseAiProfileService.deleteProfile(id, SecurityUtils.currentUserIdOrNull(authentication), SecurityUtils.isAdmin(authentication));
        log.info("[COURSE][AI-PROFILE][DELETE] operator={} course={}", SecurityUtils.currentUserIdOrNull(authentication), id);
        return ApiResponse.ok(null);
    }

    /**
     * 根据课程标签与章节同步生成 AI 配置草稿。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/courses/{id}/ai-profile/sync")
    public ApiResponse<CourseAiProfile> syncAiProfile(@PathVariable Long id, Authentication authentication) {
        CourseAiProfile profile = courseAiProfileService.syncFromCourse(id, SecurityUtils.currentUserIdOrNull(authentication), SecurityUtils.isAdmin(authentication));
        log.info("[COURSE][AI-PROFILE][SYNC] operator={} course={}", SecurityUtils.currentUserIdOrNull(authentication), id);
        return ApiResponse.ok(profile);
    }


    /**
     * 教师端：更新章节。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/sections/{id}")
    public ApiResponse<Section> updateSection(@PathVariable Long id,
                                              @RequestBody Section section,
                                              Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        section.setId(id);
        Section updated = courseService.updateSection(section, operatorId, isAdmin);
        log.info("[COURSE][SECTION][UPDATE] operator={} admin={} course={} section={}", operatorId, isAdmin, updated.getCourseId(), id);
        return ApiResponse.ok(updated);
    }

    /**
     * 教师端：删除章节。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @DeleteMapping("/sections/{id}")
    public ApiResponse<Void> deleteSection(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        courseService.deleteSection(id, operatorId, isAdmin);
        log.info("[COURSE][SECTION][DELETE] operator={} admin={} section={}", operatorId, isAdmin, id);
        return ApiResponse.ok(null);
    }

    /**
     * 教师更新课程。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/courses")
    public ApiResponse<Void> update(@Valid @RequestBody Course course, Authentication authentication) {
        if (course.getId() == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        courseService.updateCourse(course, operatorId, isAdmin);
        log.info("[COURSE][UPDATE] operator={} admin={} course={}", operatorId, isAdmin, course.getId());
        return ApiResponse.ok(null);
    }

    /**
     * 删除课程。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @DeleteMapping("/courses/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        courseService.deleteCourse(id, operatorId, isAdmin);
        log.info("[COURSE][DELETE] operator={} admin={} course={}", operatorId, isAdmin, id);
        return ApiResponse.ok(null);
    }

    /**
     * 创建章节。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/sections")
    public ApiResponse<Section> createSection(@Valid @RequestBody Section section, Authentication authentication,
                                              @RequestHeader(value = "Idempotency-Key", required = false) String requestKey) {
        if (section.getCourseId() == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Section created = requestKey == null ? courseService.createSection(section, operatorId, isAdmin)
            : teachingWrites.createSection(requestKey, section, operatorId, isAdmin);
        log.info("[COURSE][SECTION] operator={} admin={} course={} section={}", operatorId, isAdmin, created.getCourseId(), created.getId());
        return ApiResponse.ok(created);
    }

    /**
     * 上传课程资源并入库。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/resources/upload")
    public ApiResponse<Resource> upload(@RequestParam("file") MultipartFile file,
                                        @RequestParam Long courseId,
                                        @RequestParam(required = false) Long sectionId,
                                        @RequestParam String type,
                                        Authentication authentication,
                                        @RequestHeader(value = "Idempotency-Key", required = false) String requestKey) {
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Resource created;
        boolean replayed = false;
        if (requestKey != null) {
            var result = teachingWrites.upload(requestKey, file, courseId, sectionId, type, operatorId, isAdmin);
            created = result.value();
            replayed = result.replayed();
        } else {
            courseService.assertResourceUploadTarget(courseId, sectionId, operatorId, isAdmin);
            FileStorageService.StoredFile stored = FileStorageService.withNamespace("resources", () -> fileStorageService.store(file));
            Resource resource = new Resource();
            resource.setCourseId(courseId);
            resource.setSectionId(sectionId);
            resource.setType(type);
            resource.setUrl(stored.url());
            resource.setSize(stored.size());
            try {
                created = courseService.createResource(resource, operatorId, isAdmin);
            } catch (RuntimeException failure) {
                cleanupFailedUpload(stored.url(), failure);
                throw failure;
            }
        }
        // A keyed first execution has committed before indexing. Replays never re-index.
        if (!replayed) {
            if (knowledgeAssetService != null) {
                try {
                    if (!knowledgeAssetService.isIndexingEnabled()) {
                        created.setIndexingStatus("DISABLED");
                        created.setIndexingMessage("资源已上传，AI 功能已被管理员关闭，未进行知识索引");
                    } else {
                        KnowledgeAssetView indexed = knowledgeAssetService.autoIndexResourceFile(created, operatorId);
                        if (indexed == null && !knowledgeAssetService.isIndexingEnabled()) {
                            created.setIndexingStatus("DISABLED");
                            created.setIndexingMessage("资源已上传，AI 功能已被管理员关闭，未进行知识索引");
                        } else {
                            created.setIndexingStatus(indexed == null ? "SKIPPED" : indexed.status());
                            created.setIndexingMessage(indexed == null ? "该资源类型未触发自动索引，可按需上传字幕或手动重建索引" : null);
                        }
                    }
                } catch (Exception ex) {
                    created.setIndexingStatus("FAILED");
                    created.setIndexingMessage("资源已上传，但知识索引失败，请稍后重试");
                    created.setIndexingRetryEndpoint("/api/resources/" + created.getId() + "/knowledge/reindex");
                    log.warn("[COURSE][RESOURCE][INDEX] resource={} msg={}", created.getId(), ex.getMessage());
                }
            } else {
                created.setIndexingStatus("DISABLED");
                created.setIndexingMessage("知识底座索引能力未启用");
            }
        }
        log.info("[COURSE][RESOURCE] operator={} admin={} course={} resource={}", operatorId, isAdmin, courseId, created.getId());
        return ApiResponse.ok(created);
    }

    // Preserve direct callers of the pre-header Java method as well as the HTTP contract.
    public ApiResponse<Resource> upload(MultipartFile file, Long courseId, Long sectionId,
                                        String type, Authentication authentication) {
        return upload(file, courseId, sectionId, type, authentication, null);
    }

    private void cleanupFailedUpload(String fileUrl, RuntimeException cause) {
        try {
            fileStorageService.deleteByUrl(fileUrl);
        } catch (RuntimeException cleanupFailure) {
            log.warn("[COURSE][RESOURCE] failed to clean upload after resource transaction failure url={}", fileUrl,
                cleanupFailure);
            cause.addSuppressed(cleanupFailure);
        }
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/resources/{id}/knowledge/reindex")
    public ApiResponse<?> reindexResourceKnowledge(@PathVariable Long id, Authentication authentication) {
        if (knowledgeAssetService == null) {
            throw new BizException(503, "知识底座索引能力未启用");
        }
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Resource resource = courseService.getResource(id, operatorId, isAdmin);
        return ApiResponse.ok(knowledgeAssetService.ingestResourceFile(resource.getId(), operatorId));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/resources/{id}/knowledge/transcript")
    public ApiResponse<?> ingestResourceTranscript(@PathVariable Long id,
                                                   @RequestBody ResourceTranscriptRequest request,
                                                   Authentication authentication) {
        if (knowledgeAssetService == null) {
            throw new BizException(503, "知识底座索引能力未启用");
        }
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Resource resource = courseService.getResource(id, operatorId, isAdmin);
        return ApiResponse.ok(knowledgeAssetService.ingestResourceTranscript(
            resource.getId(),
            operatorId,
            request.title(),
            request.content()
        ));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping(value = "/resources/{id}/knowledge/transcript-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<?> ingestResourceTranscriptFile(@PathVariable Long id,
                                                       @RequestParam("file") MultipartFile file,
                                                       @RequestParam(required = false) String title,
                                                       Authentication authentication) {
        if (knowledgeAssetService == null) {
            throw new BizException(503, "知识底座索引能力未启用");
        }
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Resource resource = courseService.getResource(id, operatorId, isAdmin);
        return ApiResponse.ok(knowledgeAssetService.ingestResourceTranscriptFile(resource.getId(), operatorId, title, file));
    }

    /**
     * 教师端：更新资源元数据。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/resources/{id}")
    public ApiResponse<Resource> updateResource(@PathVariable Long id,
                                                @RequestBody Resource resource,
                                                Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        resource.setId(id);
        Resource updated = courseService.updateResource(resource, operatorId, isAdmin);
        log.info("[COURSE][RESOURCE][UPDATE] operator={} admin={} resource={}", operatorId, isAdmin, id);
        return ApiResponse.ok(updated);
    }

    /**
     * 教师端：删除资源。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @DeleteMapping("/resources/{id}")
    public ApiResponse<Void> deleteResource(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        courseService.deleteResource(id, operatorId, isAdmin);
        log.info("[COURSE][RESOURCE][DELETE] operator={} admin={} resource={}", operatorId, isAdmin, id);
        return ApiResponse.ok(null);
    }

    /**
     * 教师端资源列表。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/resources")
    public ApiResponse<List<CourseResourceView>> listResources(@RequestParam(required = false) Long courseId,
                                                               Authentication authentication) {
        List<Course> courses;
        if (courseId != null) {
            if (!SecurityUtils.isAdmin(authentication)) {
                courseService.assertCourseOwnedBy(courseId, SecurityUtils.currentUserIdOrNull(authentication));
            }
            courses = List.of();
        } else if (SecurityUtils.isAdmin(authentication)) {
            courses = courseService.listAllCourses();
        } else {
            courses = courseService.listTeachingCourses(SecurityUtils.currentUserIdOrNull(authentication));
        }

        Set<Long> courseIds = courseId != null
            ? Set.of(courseId)
            : courses.stream().map(Course::getId).collect(java.util.stream.Collectors.toSet());
        List<Resource> resources = courseService.listResourcesByCourseIds(courseIds);
        Map<Long, KnowledgeAssetService.ResourceKnowledgeSummary> knowledgeSummary = knowledgeAssetService == null
            ? Map.of()
            : knowledgeAssetService.summarizeResources(resources.stream()
                .map(Resource::getId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet()));
        return ApiResponse.ok(resources.stream().map(item -> toResourceView(item, knowledgeSummary)).toList());
    }

    private CourseResourceView toResourceView(Resource item,
                                             Map<Long, KnowledgeAssetService.ResourceKnowledgeSummary> knowledgeSummary) {
        if (item == null) {
            return null;
        }
        KnowledgeAssetService.ResourceKnowledgeSummary summary = knowledgeSummary == null ? null : knowledgeSummary.get(item.getId());
        return new CourseResourceView(
            item.getId(),
            item.getCourseId(),
            item.getSectionId(),
            normalizeResourceType(item.getType(), item.getUrl()),
            resourceTypeLabel(item.getType(), item.getUrl()),
            item.getUrl(),
            item.getSize(),
            item.getCreatedAt(),
            extractFileName(item.getUrl()),
            summary == null ? null : summary.latestStatus(),
            summary == null ? null : summary.chunkCount(),
            summary == null ? null : String.join(",", summary.assetKinds())
        );
    }

    /**
     * 教师端章节查询（供 AI 题目生成器选择章节）。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/sections")
    public ApiResponse<Object> listSections(@RequestParam(required = false) Long courseId,
                                            @RequestParam(required = false) Long page,
                                            @RequestParam(required = false) Long size,
                                            Authentication authentication) {
        if (courseId != null) {
            if (!SecurityUtils.isAdmin(authentication)) {
                courseService.assertCourseOwnedBy(courseId, SecurityUtils.currentUserIdOrNull(authentication));
            }
            return buildSectionResponse(courseService.listSectionsByCourseId(courseId), page, size);
        }
        List<Course> courses = SecurityUtils.isAdmin(authentication)
            ? courseService.listAllCourses()
            : courseService.listTeachingCourses(SecurityUtils.currentUserIdOrNull(authentication));
        List<Section> sections = courses.stream()
            .flatMap(course -> courseService.listSectionsByCourseId(course.getId()).stream())
            .toList();
        return buildSectionResponse(sections, page, size);
    }

    private ApiResponse<Object> buildSectionResponse(List<Section> sections, Long page, Long size) {
        if (page == null && size == null) {
            return ApiResponse.ok(sections);
        }
        long safePage = page == null || page <= 0 ? 1 : page;
        long safeSize = size == null || size <= 0 ? 20 : Math.min(size, 200);
        Page<Section> result = new Page<>(safePage, safeSize, sections.size());
        long from = (safePage - 1) * safeSize;
        if (from >= sections.size()) {
            result.setRecords(List.of());
            return ApiResponse.ok(result);
        }
        long to = Math.min(from + safeSize, sections.size());
        result.setRecords(sections.subList((int) from, (int) to));
        return ApiResponse.ok(result);
    }

    private String extractFileName(String url) {
        if (url == null || url.isBlank()) {
            return "未命名资源";
        }
        int slash = url.lastIndexOf('/');
        if (slash < 0 || slash == url.length() - 1) {
            return url;
        }
        return url.substring(slash + 1);
    }

    private String normalizeResourceType(String rawType, String url) {
        String fileName = extractFileName(url);
        int idx = fileName.lastIndexOf('.');
        if (idx >= 0 && idx < fileName.length() - 1) {
            String extension = fileName.substring(idx + 1).toLowerCase();
            if (List.of("pdf", "doc", "docx", "ppt", "pptx", "txt", "md",
                "mp4", "webm", "mov", "avi", "mp3", "wav", "ogg",
                "srt", "vtt", "png", "jpg", "jpeg", "gif", "webp").contains(extension)) {
                return extension;
            }
        }
        return rawType == null ? "file" : rawType.trim().toLowerCase();
    }

    private String resourceTypeLabel(String rawType, String url) {
        String normalized = normalizeResourceType(rawType, url);
        return switch (normalized) {
            case "pdf" -> "PDF";
            case "doc" -> "DOC";
            case "docx" -> "DOCX";
            case "ppt" -> "PPT";
            case "pptx" -> "PPTX";
            case "txt" -> "TXT";
            case "md" -> "MD";
            case "mp4" -> "MP4";
            case "webm" -> "WEBM";
            case "mov" -> "MOV";
            case "avi" -> "AVI";
            case "mp3" -> "MP3";
            case "wav" -> "WAV";
            case "ogg" -> "OGG";
            case "srt" -> "SRT";
            case "vtt" -> "VTT";
            case "png" -> "PNG";
            case "jpg", "jpeg" -> "JPG";
            case "gif" -> "GIF";
            case "webp" -> "WEBP";
            default -> normalized.toUpperCase();
        };
    }

    /**
     * 课程 AI 配置请求体。
     */
    public record CourseAiProfileRequest(Boolean enabled,
                                         String personaName,
                                         String personaDescription,
                                         String tone,
                                         Integer expertiseLevel,
                                         Integer friendlinessLevel,
                                         Integer citationPreference,
                                         String knowledgeOutline,
                                         String responseGuidelines,
                                         String sampleQuestions) {

        CourseAiProfile toEntity() {
            CourseAiProfile profile = new CourseAiProfile();
            profile.setEnabled(enabled);
            profile.setPersonaName(personaName);
            profile.setPersonaDescription(personaDescription);
            profile.setTone(tone);
            profile.setExpertiseLevel(expertiseLevel);
            profile.setFriendlinessLevel(friendlinessLevel);
            profile.setCitationPreference(citationPreference);
            profile.setKnowledgeOutline(knowledgeOutline);
            profile.setResponseGuidelines(responseGuidelines);
            profile.setSampleQuestions(sampleQuestions);
            return profile;
        }
    }

    public record ResourceTranscriptRequest(String title, String content) {
    }
}
