package com.example.learning.modules.course.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.peer.mapper.PeerReviewTaskMapper;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.storage.FileReferenceLockService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.learning.config.RedisCacheConfig;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 课程服务：封装课程、章节、资源的增删改查业务逻辑。
 */
@Service
public class CourseService {

    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;
    private final ResourceMapper resourceMapper;
    private final UserService userService;

    // P0-4 FIX: Add mappers for cascade deletion
    private final EnrollMapper enrollMapper;
    private final AssignmentMapper assignmentMapper;
    private final SubmissionMapper submissionMapper;
    private final QuizMapper quizMapper;
    private final QuizAttemptMapper quizAttemptMapper;
    private final PeerReviewTaskMapper peerReviewTaskMapper;
    private final LearningPathMapper learningPathMapper;

    @Autowired(required = false)
    private FileReferenceLockService referenceLocks;

    @Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public CourseService(CourseMapper courseMapper,
                        SectionMapper sectionMapper,
                        ResourceMapper resourceMapper,
                        UserService userService,
                        EnrollMapper enrollMapper,
                        AssignmentMapper assignmentMapper,
                        SubmissionMapper submissionMapper,
                        QuizMapper quizMapper,
                        QuizAttemptMapper quizAttemptMapper,
                        PeerReviewTaskMapper peerReviewTaskMapper,
                        LearningPathMapper learningPathMapper) {
        this.courseMapper = courseMapper;
        this.sectionMapper = sectionMapper;
        this.resourceMapper = resourceMapper;
        this.userService = userService;
        this.enrollMapper = enrollMapper;
        this.assignmentMapper = assignmentMapper;
        this.submissionMapper = submissionMapper;
        this.quizMapper = quizMapper;
        this.quizAttemptMapper = quizAttemptMapper;
        this.peerReviewTaskMapper = peerReviewTaskMapper;
        this.learningPathMapper = learningPathMapper;
    }

    /**
     * 分页查询课程，可按关键字/标签过滤。
     * 人数和热门排序读取当前报名事实，不使用可能陈旧的课程列表缓存。
     */
    public Page<Course> queryCourses(String kw, String tag, String sort, long page, long size) {
        // FUNC-006 FIX: 限制分页大小
        if (size <= 0) size = 20;
        if (size > 100) size = 100;
        if (page <= 0) throw new BizException(400, "页码必须大于0");
        final long offset;
        try {
            offset = Math.multiplyExact(page - 1, size);
        } catch (ArithmeticException ex) {
            throw new BizException(400, "分页范围过大");
        }
        long total = courseMapper.countPublishedCatalog(kw, tag);
        Page<Course> result = new Page<>(page, size, total);
        if (offset < total) {
            result.setRecords(courseMapper.selectPublishedCatalog(kw, tag, "hot".equalsIgnoreCase(sort), size, offset));
        }
        return result;
    }

    /**
     * 查询课程详情，包含章节及资源。
     * 结果缓存10分钟。
     */
    public CourseDetail detail(Long id) {
        Course course = courseMapper.selectById(id);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        List<Section> sections = sectionMapper.selectList(new LambdaQueryWrapper<Section>()
            .eq(Section::getCourseId, id)
            .orderByAsc(Section::getSort));
        List<Resource> resources = resourceMapper.selectList(new LambdaQueryWrapper<Resource>()
            .eq(Resource::getCourseId, id));
        Map<Long, List<Resource>> grouped = resources.stream()
            .collect(Collectors.groupingBy(resource -> resource.getSectionId() == null ? 0L : resource.getSectionId()));
        return new CourseDetail(course, sections, grouped);
    }

    public CourseDetail detail(Long id, Long operatorId, boolean isAdmin) {
        CourseDetail detail = detail(id);
        assertCourseVisible(detail.course(), operatorId, isAdmin);
        return detail;
    }

    /**
     * 创建课程。
     */
    @Transactional
    public Course createCourse(Course course, Long teacherId) {
        return createCourse(course, teacherId, false);
    }

    @Transactional
    public Course createCourse(Course course, Long operatorId, boolean isAdmin) {
        course.setId(null);
        Long resolvedTeacherId = isAdmin && course.getTeacherId() != null
            ? requireTeacherUser(course.getTeacherId(), "负责教师")
            : operatorId;
        course.setTeacherId(resolvedTeacherId);
        validateOwnedFileReference(course.getCover(), null, Set.of("covers"), "课程封面", isAdmin);
        if (course.getCreatedAt() == null) {
            course.setCreatedAt(LocalDateTime.now());
        }
        if (referenceLocks != null) {
            referenceLocks.lockReferences(course.getCover());
        }
        courseMapper.insert(course);
        return course;
    }

    /**
     * 更新课程。
     */
    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public void updateCourse(Course course, Long teacherId) {
        updateCourse(course, teacherId, false);
    }

    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public void updateCourse(Course course, Long operatorId, boolean isAdmin) {
        if (course.getId() == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        // Cover saves and ordinary edits share row-before-file locking order.
        Course existing = loadManagedCourse(course.getId(), operatorId, isAdmin, true);
        if (referenceLocks != null) {
            referenceLocks.lockReferences(existing.getCover(), course.getCover());
        }
        if (course.getTitle() != null) {
            existing.setTitle(course.getTitle());
        }
        if (course.getDescription() != null) {
            existing.setDescription(course.getDescription());
        }
        if (course.getCover() != null) {
            validateOwnedFileReference(course.getCover(), existing.getCover(), Set.of("covers"), "课程封面", isAdmin);
            existing.setCover(course.getCover());
        }
        if (course.getTags() != null) {
            existing.setTags(course.getTags());
        }
        if (course.getStatus() != null) {
            if (!Set.of(0, 1, 2).contains(course.getStatus())) {
                throw new BizException(400, "不支持的课程状态值");
            }
            existing.setStatus(course.getStatus());
        }
        // P1-06: 禁止通过编辑课程接口篡改 viewCount / enrollCount 统计字段
        if (isAdmin && course.getTeacherId() != null) {
            existing.setTeacherId(requireTeacherUser(course.getTeacherId(), "负责教师"));
        }
        if (courseMapper.updateById(existing) == 0) {
            throw new BizException(404, "课程不存在");
        }
    }

    /**
     * 校验课程归属（仅校验，不修改数据）。
     */
    public void assertCourseOwnedBy(Long courseId, Long teacherId) {
        loadManagedCourse(courseId, teacherId, false);
    }

    public void assertCourseOwnedBy(Long courseId, Long operatorId, boolean isAdmin) {
        loadManagedCourse(courseId, operatorId, isAdmin);
    }

    /**
     * 删除课程并清理章节、资源。
     * P0-4 FIX: Add @CacheEvict annotation
     */
    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public void deleteCourse(Long id, Long teacherId) {
        deleteCourse(id, teacherId, false);
    }

    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public void deleteCourse(Long id, Long operatorId, boolean isAdmin) {
        loadManagedCourse(id, operatorId, isAdmin);
        doDeleteCourse(id);
    }

    /**
     * 管理员删除课程（跳过归属校验）。
     * P0-4 FIX: Add @CacheEvict annotation
     */
    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public void deleteCourse(Long id) {
        Course course = courseMapper.selectById(id);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        doDeleteCourse(id);
    }

    /**
     * P0-4 FIX: Implement complete cascade deletion
     * Delete all associated data in proper dependency order
     */
    private void doDeleteCourse(Long id) {
        // Match peer setup/close: assignment rows before peer task rows, in stable order.
        assignmentMapper.lockIdsByCourseId(id);
        // 1. Delete child records first (those that reference other course data)
        quizAttemptMapper.deleteByCourseId(id);      // Quiz attempts
        submissionMapper.deleteByCourseId(id);        // Assignment submissions
        peerReviewTaskMapper.deleteByCourseId(id);    // Peer review tasks

        // 2. Delete parent records (those referenced by the above)
        assignmentMapper.deleteByCourseId(id);        // Assignments
        quizMapper.deleteByCourseId(id);              // Quizzes
        learningPathMapper.deleteByCourseId(id);      // Learning paths

        // 3. Delete enrollment and ancillary course records (P2-05: prevent orphan records)
        enrollMapper.delete(new LambdaQueryWrapper<com.example.learning.modules.learn.entity.Enroll>()
            .eq(com.example.learning.modules.learn.entity.Enroll::getCourseId, id));
        if (jdbcTemplate != null) {
            for (String sql : List.of(
                "DELETE FROM progress WHERE course_id = ?",
                "DELETE FROM video_progress WHERE course_id = ?",
                "DELETE FROM favorite WHERE course_id = ?",
                "DELETE FROM study_session WHERE course_id = ?",
                "DELETE FROM wrong_question WHERE course_id = ?",
                "DELETE FROM course_ai_profile WHERE course_id = ?"
            )) {
                try {
                    jdbcTemplate.update(sql, id);
                } catch (org.springframework.dao.DataAccessException ignored) {
                    // ignore if optional table absent in minimal test schema
                }
            }
        }

        // 4. Delete course content (sections and resources)
        resourceMapper.delete(new LambdaQueryWrapper<Resource>()
            .eq(Resource::getCourseId, id));
        sectionMapper.delete(new LambdaQueryWrapper<Section>()
            .eq(Section::getCourseId, id));

        // 5. Finally delete the course itself
        courseMapper.deleteById(id);
    }

    /**
     * 创建章节。
     */
    public Section createSection(Section section, Long teacherId) {
        return createSection(section, teacherId, false);
    }

    public Section createSection(Section section, Long operatorId, boolean isAdmin) {
        if (section.getCourseId() == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        loadManagedCourse(section.getCourseId(), operatorId, isAdmin);
        section.setId(null);
        if (section.getCreatedAt() == null) {
            section.setCreatedAt(LocalDateTime.now());
        }
        sectionMapper.insert(section);
        return section;
    }

    /**
     * 章节更新。
     */
    @Transactional
    public Section updateSection(Section section, Long teacherId) {
        return updateSection(section, teacherId, false);
    }

    @Transactional
    public Section updateSection(Section section, Long operatorId, boolean isAdmin) {
        if (section.getId() == null) {
            throw new BizException(400, "章节 ID 不能为空");
        }
        Section existing = sectionMapper.selectById(section.getId());
        if (existing == null) {
            throw new BizException(404, "章节不存在");
        }
        loadManagedCourse(existing.getCourseId(), operatorId, isAdmin);
        // Editing is not a transfer: resources and knowledge assets keep their course scope.
        if (section.getCourseId() != null && !Objects.equals(section.getCourseId(), existing.getCourseId())) {
            throw new BizException(400, "章节所属课程不能通过编辑修改");
        }
        if (section.getTitle() != null) {
            existing.setTitle(section.getTitle());
        }
        if (section.getSort() != null) {
            // P2-19 FIX: 验证排序号唯一性
            Section conflict = sectionMapper.selectOne(
                new LambdaQueryWrapper<Section>()
                    .eq(Section::getCourseId, existing.getCourseId())
                    .eq(Section::getSort, section.getSort())
                    .ne(Section::getId, section.getId())
            );
            if (conflict != null) {
                throw new BizException(400,
                    "排序号 " + section.getSort() + " 已被章节 '" + conflict.getTitle() + "' 使用");
            }
            existing.setSort(section.getSort());
        }
        sectionMapper.updateById(existing);
        return existing;
    }

    /**
     * 删除章节，同时清理其下资源。
     * P0-5 FIX: Add @CacheEvict annotation
     */
    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public void deleteSection(Long sectionId, Long teacherId) {
        deleteSection(sectionId, teacherId, false);
    }

    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public void deleteSection(Long sectionId, Long operatorId, boolean isAdmin) {
        if (sectionId == null) {
            throw new BizException(400, "章节 ID 不能为空");
        }
        Section section = sectionMapper.selectById(sectionId);
        if (section == null) {
            throw new BizException(404, "章节不存在");
        }
        loadManagedCourse(section.getCourseId(), operatorId, isAdmin);
        resourceMapper.delete(new LambdaQueryWrapper<Resource>().eq(Resource::getSectionId, sectionId));
        sectionMapper.deleteById(sectionId);
    }

    /**
     * 上传资源记录。
     */
    public Resource createResource(Resource resource, Long teacherId) {
        return createResource(resource, teacherId, false);
    }

    @Transactional
    public Resource createResource(Resource resource, Long operatorId, boolean isAdmin) {
        if (resource.getCourseId() == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        assertResourceUploadTarget(resource.getCourseId(), resource.getSectionId(), operatorId, isAdmin);
        if (referenceLocks != null) {
            referenceLocks.lockReferences(resource.getUrl());
        }
        resource.setId(null);
        resourceMapper.insert(resource);
        return resource;
    }

    public void assertResourceUploadTarget(Long courseId, Long sectionId, Long operatorId, boolean isAdmin) {
        if (courseId == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        loadManagedCourse(courseId, operatorId, isAdmin);
        if (sectionId != null) {
            Section section = sectionMapper.selectById(sectionId);
            if (section == null || !Objects.equals(section.getCourseId(), courseId)) {
                throw new BizException(400, "章节不属于该课程");
            }
        }
    }

    /**
     * 资源更新。
     */
    @Transactional
    public Resource updateResource(Resource resource, Long teacherId) {
        return updateResource(resource, teacherId, false);
    }

    @Transactional
    public Resource updateResource(Resource resource, Long operatorId, boolean isAdmin) {
        if (resource.getId() == null) {
            throw new BizException(400, "资源 ID 不能为空");
        }
        Resource existing = resourceMapper.selectById(resource.getId());
        if (existing == null) {
            throw new BizException(404, "资源不存在");
        }
        loadManagedCourse(existing.getCourseId(), operatorId, isAdmin);
        Long targetCourseId = resource.getCourseId() != null ? resource.getCourseId() : existing.getCourseId();
        if (referenceLocks != null) {
            referenceLocks.lockReferences(existing.getUrl(), resource.getUrl());
        }
        if (!Objects.equals(targetCourseId, existing.getCourseId())) {
            loadManagedCourse(targetCourseId, operatorId, isAdmin);
        }
        if (resource.getUrl() != null) {
            validateOwnedFileReference(resource.getUrl(), existing.getUrl(), Set.of("resources"), "课程资源", isAdmin);
        }
        Long targetSectionId = resource.getSectionId();
        if (targetSectionId != null) {
            Section section = sectionMapper.selectById(targetSectionId);
            if (section == null || !Objects.equals(section.getCourseId(), targetCourseId)) {
                throw new BizException(400, "章节不属于当前课程");
            }
        }
        existing.setCourseId(targetCourseId);
        existing.setSectionId(targetSectionId);
        if (resource.getType() != null) {
            existing.setType(resource.getType());
        }
        if (resource.getUrl() != null) {
            existing.setUrl(resource.getUrl());
        }
        if (resource.getSize() != null) {
            existing.setSize(resource.getSize());
        }
        resourceMapper.updateById(existing);
        return existing;
    }

    /**
     * 删除资源。
     */
    @Transactional
    public void deleteResource(Long resourceId, Long teacherId) {
        deleteResource(resourceId, teacherId, false);
    }

    public void deleteResource(Long resourceId, Long operatorId, boolean isAdmin) {
        if (resourceId == null) {
            throw new BizException(400, "资源 ID 不能为空");
        }
        Resource resource = resourceMapper.selectById(resourceId);
        if (resource == null) {
            throw new BizException(404, "资源不存在");
        }
        loadManagedCourse(resource.getCourseId(), operatorId, isAdmin);
        resourceMapper.deleteById(resourceId);
    }

    public Resource getResource(Long resourceId, Long operatorId, boolean isAdmin) {
        if (resourceId == null) {
            throw new BizException(400, "资源 ID 不能为空");
        }
        Resource resource = resourceMapper.selectById(resourceId);
        if (resource == null) {
            throw new BizException(404, "资源不存在");
        }
        loadManagedCourse(resource.getCourseId(), operatorId, isAdmin);
        return resource;
    }

    private Course loadOwnedCourse(Long courseId, Long teacherId) {
        return loadManagedCourse(courseId, teacherId, false);
    }

    private Course loadManagedCourse(Long courseId, Long operatorId, boolean isAdmin) {
        return loadManagedCourse(courseId, operatorId, isAdmin, false);
    }

    private Course loadManagedCourse(Long courseId, Long operatorId, boolean isAdmin, boolean lock) {
        if (courseId == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        Course course = lock ? courseMapper.selectForUpdate(courseId) : courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在或无权访问");
        }
        // SECURITY-05: Use unified error message to prevent course ID enumeration
        if (!isAdmin && !Objects.equals(course.getTeacherId(), operatorId)) {
            throw new BizException(404, "课程不存在或无权访问");
        }
        return course;
    }

    /**
     * 聚合模型，包含课程、章节、资源分组。
     */
    public record CourseDetail(Course course, List<Section> sections, Map<Long, List<Resource>> sectionResources) {
    }

    /**
     * 查询教师名下课程（教师端工作台）。
     */
    public List<Course> listTeachingCourses(Long teacherId) {
        if (teacherId == null) {
            return List.of();
        }
        return courseMapper.selectList(new LambdaQueryWrapper<Course>()
            .eq(Course::getTeacherId, teacherId)
            .orderByDesc(Course::getCreatedAt));
    }

    public List<Course> listAllCourses() {
        return courseMapper.selectList(new LambdaQueryWrapper<Course>().orderByDesc(Course::getCreatedAt));
    }

    /**
     * 查询资源（按课程集合过滤）。
     */
    public List<Resource> listResourcesByCourseIds(Set<Long> courseIds) {
        if (courseIds == null || courseIds.isEmpty()) {
            return List.of();
        }
        return resourceMapper.selectList(new LambdaQueryWrapper<Resource>()
            .in(Resource::getCourseId, courseIds)
            .orderByDesc(Resource::getCreatedAt));
    }

    /**
     * 查询课程章节列表。
     */
    public List<Section> listSectionsByCourseId(Long courseId) {
        if (courseId == null) {
            return List.of();
        }
        return sectionMapper.selectList(new LambdaQueryWrapper<Section>()
            .eq(Section::getCourseId, courseId)
            .orderByAsc(Section::getSort));
    }

    public List<Section> listVisibleSectionsByCourseId(Long courseId, Long operatorId, boolean isAdmin) {
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        assertCourseVisible(course, operatorId, isAdmin);
        return listSectionsByCourseId(courseId);
    }

    private void assertCourseVisible(Course course, Long operatorId, boolean isAdmin) {
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        if (Integer.valueOf(1).equals(course.getStatus())) {
            return;
        }
        if (isAdmin || Objects.equals(course.getTeacherId(), operatorId)) {
            return;
        }
        throw new BizException(404, "课程不存在");
    }

    /**
     * 克隆课程：事务性拷贝课程、章节、资源。
     * 管理员可指定目标 teacherId；教师只能克隆到自己名下。
     * P0-5 FIX: Add @CacheEvict annotation
     */
    @Transactional
    @CacheEvict(value = RedisCacheConfig.CACHE_COURSES, allEntries = true)
    public Course cloneCourse(Long sourceCourseId, Long operatorId, boolean isAdmin, Long targetTeacherId) {
        if (sourceCourseId == null) {
            throw new BizException(400, "源课程 ID 不能为空");
        }
        Course source = courseMapper.selectById(sourceCourseId);
        if (source == null) {
            throw new BizException(404, "源课程不存在或无权访问");
        }
        // 教师仅可克隆自己的课程；管理员可克隆任意
        // SECURITY-05: Use unified error message to prevent course ID enumeration
        if (!isAdmin && !Objects.equals(source.getTeacherId(), operatorId)) {
            throw new BizException(404, "源课程不存在或无权访问");
        }

        Long resolvedTeacherId = isAdmin && targetTeacherId != null
            ? requireTeacherUser(targetTeacherId, "目标教师")
            : operatorId;

        // Lock all source references before writing the clone, so cleanup cannot
        // unlink a source file between the source read and clone insertion.
        List<Section> oldSections = sectionMapper.selectList(
            new LambdaQueryWrapper<Section>().eq(Section::getCourseId, sourceCourseId).orderByAsc(Section::getSort));
        List<Resource> oldResources = resourceMapper.selectList(
            new LambdaQueryWrapper<Resource>().eq(Resource::getCourseId, sourceCourseId));
        if (referenceLocks != null) {
            java.util.List<String> referencedPaths = new java.util.ArrayList<>();
            referencedPaths.add(source.getCover());
            oldResources.stream().map(Resource::getUrl).forEach(referencedPaths::add);
            referenceLocks.lockReferences(referencedPaths.toArray(String[]::new));
        }

        Course clone = new Course();
        clone.setTitle((source.getTitle() == null ? "未命名课程" : source.getTitle()) + "（副本）");
        clone.setDescription(source.getDescription());
        clone.setCover(source.getCover());
        clone.setTags(source.getTags());
        clone.setTeacherId(resolvedTeacherId);
        clone.setStatus(0); // DRAFT
        clone.setViewCount(0);
        clone.setEnrollCount(0);
        clone.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(clone);

        // 克隆章节，维护旧 → 新 ID 映射
        java.util.Map<Long, Long> sectionIdMap = new java.util.HashMap<>();
        for (Section oldSection : oldSections) {
            Section ns = new Section();
            ns.setCourseId(clone.getId());
            ns.setTitle(oldSection.getTitle());
            ns.setSort(oldSection.getSort());
            ns.setCreatedAt(LocalDateTime.now());
            sectionMapper.insert(ns);
            sectionIdMap.put(oldSection.getId(), ns.getId());
        }

        // 克隆资源（保持 section 关联）
        for (Resource oldResource : oldResources) {
            Resource nr = new Resource();
            nr.setCourseId(clone.getId());
            nr.setSectionId(oldResource.getSectionId() == null
                ? null
                : sectionIdMap.get(oldResource.getSectionId()));
            nr.setType(oldResource.getType());
            nr.setUrl(oldResource.getUrl());
            nr.setSize(oldResource.getSize());
            nr.setCreatedAt(LocalDateTime.now());
            resourceMapper.insert(nr);
        }

        return clone;
    }

    private static final Set<String> RESTRICTED_FILE_NAMESPACES = Set.of(
        "avatars", "submissions", "documents", "podcasts"
    );

    private void validateOwnedFileReference(String candidateUrl,
                                            String currentUrl,
                                            Set<String> allowedNamespaces,
                                            String fieldLabel,
                                            boolean isAdmin) {
        if (candidateUrl == null || candidateUrl.isBlank() || Objects.equals(candidateUrl, currentUrl)) {
            return;
        }
        String trimmed = candidateUrl.trim();
        String pathPart = trimmed;
        try {
            java.net.URI uri = java.net.URI.create(trimmed);
            if (uri.getPath() != null && !uri.getPath().isBlank()) {
                pathPart = uri.getPath();
            }
        } catch (IllegalArgumentException ignored) {
            // keep raw string
        }
        String lowerPath = pathPart.toLowerCase(java.util.Locale.ROOT);
        int filesIdx = lowerPath.indexOf("/files/");
        if (filesIdx < 0) {
            return;
        }
        String relative = pathPart.substring(filesIdx + "/files/".length());
        try {
            relative = java.net.URLDecoder.decode(relative, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw new BizException(400, fieldLabel + "文件路径格式非法");
        }
        String normalized = relative.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isBlank() || normalized.contains("..")) {
            throw new BizException(400, fieldLabel + "文件路径非法");
        }
        int slashIdx = normalized.indexOf('/');
        String namespace = slashIdx > 0 ? normalized.substring(0, slashIdx) : "";
        if (RESTRICTED_FILE_NAMESPACES.contains(namespace)) {
            throw new BizException(403, fieldLabel + "无权引用受保护的站内私有文件");
        }
        if (!isAdmin && allowedNamespaces != null && !allowedNamespaces.isEmpty()
            && !allowedNamespaces.contains(namespace)) {
            throw new BizException(403, fieldLabel + "仅支持引用本业务域上传的文件");
        }
    }

    private Long requireTeacherUser(Long teacherId, String fieldName) {
        if (teacherId == null) {
            throw new BizException(400, fieldName + " ID 不能为空");
        }
        User user = userService.findById(teacherId)
            .orElseThrow(() -> new BizException(404, fieldName + "不存在"));
        if (!"TEACHER".equalsIgnoreCase(user.getRole())) {
            throw new BizException(400, fieldName + "必须是教师用户");
        }
        return user.getId();
    }
}
