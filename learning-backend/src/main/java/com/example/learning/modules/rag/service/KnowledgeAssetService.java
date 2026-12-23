package com.example.learning.modules.rag.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.rag.DocumentParseSubService;
import com.example.learning.modules.rag.RagEmbeddingSupport;
import com.example.learning.modules.rag.TextSplitter;
import com.example.learning.modules.rag.entity.KnowledgeAsset;
import com.example.learning.modules.rag.mapper.KnowledgeAssetMapper;
import com.example.learning.modules.rag.model.KnowledgeAssetView;
import com.example.learning.storage.FileStorageService;
import com.example.learning.storage.FileReferenceLockService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.sql.PreparedStatement;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Service
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class KnowledgeAssetService {

    public static final String KIND_RESOURCE_FILE = "RESOURCE_FILE";
    public static final String KIND_RESOURCE_TRANSCRIPT = "RESOURCE_TRANSCRIPT";
    public static final String KIND_PODCAST_SCRIPT = "PODCAST_SCRIPT";
    private static final Set<String> SUBTITLE_TYPES = Set.of("srt", "vtt");

    private final KnowledgeAssetMapper knowledgeAssetMapper;
    private final CourseMapper courseMapper;
    private final ResourceMapper resourceMapper;
    private final ClassroomMapper classroomMapper;
    private final JdbcTemplate jdbcTemplate;
    private final RagEmbeddingSupport embeddingSupport;
    private final DocumentParseSubService documentParseSubService;
    private final FileStorageService fileStorageService;
    private final AdminSettingsService adminSettingsService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FileReferenceLockService referenceLocks;

    public KnowledgeAssetService(KnowledgeAssetMapper knowledgeAssetMapper,
                                 CourseMapper courseMapper,
                                 ResourceMapper resourceMapper,
                                 ClassroomMapper classroomMapper,
                                 @Qualifier("pgJdbcTemplate") JdbcTemplate jdbcTemplate,
                                 RagEmbeddingSupport embeddingSupport,
                                 DocumentParseSubService documentParseSubService,
                                 FileStorageService fileStorageService,
                                 AdminSettingsService adminSettingsService) {
        this.knowledgeAssetMapper = knowledgeAssetMapper;
        this.courseMapper = courseMapper;
        this.resourceMapper = resourceMapper;
        this.classroomMapper = classroomMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingSupport = embeddingSupport;
        this.documentParseSubService = documentParseSubService;
        this.fileStorageService = fileStorageService;
        this.adminSettingsService = Objects.requireNonNull(adminSettingsService);
    }

    public boolean isIndexingEnabled() {
        return adminSettingsService.isAiEnabled();
    }

    @Transactional
    public KnowledgeAssetView autoIndexResourceFile(Resource resource, Long ownerId) {
        if (!isIndexingEnabled()) {
            return null;
        }
        if (resource == null || resource.getId() == null || !supportsResourceFile(resource)) {
            return null;
        }
        return ingestResourceFile(resource.getId(), ownerId);
    }

    @Transactional
    public KnowledgeAssetView ingestResourceFile(Long resourceId, Long ownerId) {
        adminSettingsService.requireAiEnabled();
        Resource resource = requireResource(resourceId);
        if (referenceLocks != null) {
            referenceLocks.lockReferences(resource.getUrl());
        }
        String contentType = resolveContentType(resource.getUrl());
        if (!documentParseSubService.supportsType(contentType)) {
            throw new BizException(400, "该资源类型暂不支持自动切块入库");
        }
        KnowledgeAsset asset = prepareAsset(
            findLatestByResource(resourceId, KIND_RESOURCE_FILE),
            ownerId,
            resource.getCourseId(),
            null,
            resource.getSectionId(),
            resourceId,
            null,
            KIND_RESOURCE_FILE,
            resolveTitle(resource.getUrl()),
            contentType,
            resource.getUrl(),
            fileStorageService.resolveRelativePathFromUrl(resource.getUrl()),
            null,
            "course"
        );
        saveAsset(asset);
        try {
            byte[] data = fileStorageService.readStoredBytesByUrl(resource.getUrl());
            List<DocumentParseSubService.PageText> pages = documentParseSubService.parseByType(contentType, data);
            List<DocumentParseSubService.ChunkPayload> chunks = documentParseSubService.buildChunks(pages);
            String textContent = joinChunks(chunks);
            asset.setTextContent(textContent);
            int chunkCount = indexChunks(asset, chunks, textContent);
            asset.setStatus(chunkCount > 0 ? "READY" : "EMPTY");
            asset.setChunkCount(chunkCount);
            asset.setUpdatedAt(LocalDateTime.now());
            knowledgeAssetMapper.updateById(asset);
            return toView(asset);
        } catch (Exception ex) {
            markFailed(asset, ex);
            throw ex;
        }
    }

    @Transactional
    public KnowledgeAssetView ingestResourceTranscript(Long resourceId, Long ownerId, String title, String transcript) {
        adminSettingsService.requireAiEnabled();
        Resource resource = requireResource(resourceId);
        if (!StringUtils.hasText(transcript)) {
            throw new BizException(400, "字幕内容不能为空");
        }
        if (referenceLocks != null) {
            referenceLocks.lockReferences(resource.getUrl());
        }
        KnowledgeAsset asset = prepareAsset(
            findLatestByResource(resourceId, KIND_RESOURCE_TRANSCRIPT),
            ownerId,
            resource.getCourseId(),
            null,
            resource.getSectionId(),
            resourceId,
            null,
            KIND_RESOURCE_TRANSCRIPT,
            StringUtils.hasText(title) ? title.trim() : resolveTitle(resource.getUrl()) + " 字幕",
            "text/plain",
            resource.getUrl(),
            null,
            transcript,
            "course"
        );
        saveAsset(asset);
        try {
            int chunkCount = indexText(asset, transcript);
            asset.setStatus(chunkCount > 0 ? "READY" : "EMPTY");
            asset.setChunkCount(chunkCount);
            asset.setUpdatedAt(LocalDateTime.now());
            knowledgeAssetMapper.updateById(asset);
            return toView(asset);
        } catch (Exception ex) {
            markFailed(asset, ex);
            throw ex;
        }
    }

    @Transactional
    public KnowledgeAssetView ingestResourceTranscriptFile(Long resourceId,
                                                           Long ownerId,
                                                           String title,
                                                           MultipartFile file) {
        adminSettingsService.requireAiEnabled();
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "字幕文件不能为空");
        }
        String ext = fileStorageService.determineExtension(file);
        if (!SUBTITLE_TYPES.contains(ext)) {
            throw new BizException(400, "仅支持 srt / vtt 字幕文件");
        }
        try {
            String parsed = parseSubtitleText(new String(file.getBytes(), StandardCharsets.UTF_8), ext);
            return ingestResourceTranscript(resourceId, ownerId, title, parsed);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(500, "字幕文件解析失败：" + ex.getMessage());
        }
    }

    @Transactional
    public KnowledgeAssetView ingestPodcastScript(Long podcastId,
                                                  Long ownerId,
                                                  Long courseId,
                                                  Long sectionId,
                                                  String title,
                                                  String script) {
        adminSettingsService.requireAiEnabled();
        if (podcastId == null || !StringUtils.hasText(script)) {
            return null;
        }
        // Share the podcast row lock with deletion. A late generator must not
        // recreate personal assets after their parent has been removed.
        List<Long> existing = jdbcTemplate.queryForList(
            "SELECT id FROM podcast WHERE id = ? AND user_id = ? FOR UPDATE",
            Long.class, podcastId, ownerId);
        if (existing.isEmpty()) {
            return null;
        }
        KnowledgeAsset asset = prepareAsset(
            findLatestByPodcast(podcastId, KIND_PODCAST_SCRIPT),
            ownerId,
            courseId,
            null,
            sectionId,
            null,
            podcastId,
            KIND_PODCAST_SCRIPT,
            StringUtils.hasText(title) ? title.trim() : "播客脚本 " + podcastId,
            "text/plain",
            "podcast:" + podcastId,
            null,
            script,
            "private"
        );
        saveAsset(asset);
        try {
            int chunkCount = indexText(asset, script);
            asset.setStatus(chunkCount > 0 ? "READY" : "EMPTY");
            asset.setChunkCount(chunkCount);
            asset.setUpdatedAt(LocalDateTime.now());
            knowledgeAssetMapper.updateById(asset);
            return toView(asset);
        } catch (Exception ex) {
            markFailed(asset, ex);
            return toView(asset);
        }
    }

    public String loadAssetText(Long assetId) {
        KnowledgeAsset asset = knowledgeAssetMapper.selectById(assetId);
        if (asset == null) {
            throw new BizException(404, "知识资产不存在");
        }
        return loadAssetText(asset);
    }

    public ExtractableAssetText loadAuthorizedAssetText(Long assetId,
                                                        Long requestedCourseId,
                                                        Long operatorId,
                                                        boolean isAdmin) {
        KnowledgeAsset asset = knowledgeAssetMapper.selectById(assetId);
        if (asset == null) {
            throw new BizException(404, "知识资产不存在");
        }
        AssetRelationSnapshot relations = resolveAssetRelations(asset, true);
        Long courseId = resolveConsistentCourseId(asset, relations, requestedCourseId);
        if (courseId == null) {
            throw new BizException(400, "知识资产缺少课程归属，无法抽取知识图谱");
        }
        if (!isAdmin) {
            if (operatorId == null) {
                throw new BizException(401, "未登录或会话已失效");
            }
            TeacherAssetScope scope = loadTeacherAssetScope(operatorId);
            if (!isExtractableByTeacher(asset, scope, operatorId)) {
                throw new BizException(403, "无权限使用该知识资产");
            }
        }
        return new ExtractableAssetText(courseId, loadAssetText(asset));
    }

    private String loadAssetText(KnowledgeAsset asset) {
        if (StringUtils.hasText(asset.getTextContent())) {
            return asset.getTextContent();
        }
        List<String> chunks = jdbcTemplate.query(
            "SELECT content FROM qa_chunk WHERE source = ? ORDER BY id",
            (rs, rowNum) -> rs.getString("content"),
            sourceForAsset(asset.getId())
        );
        String joined = String.join("\n", chunks);
        if (!StringUtils.hasText(joined)) {
            throw new BizException(404, "知识资产暂无可用文本");
        }
        return joined;
    }

    public List<KnowledgeAssetView> listAssets(Long courseId, Long resourceId, Long podcastId, Long ownerId) {
        LambdaQueryWrapper<KnowledgeAsset> wrapper = new LambdaQueryWrapper<KnowledgeAsset>()
            .eq(courseId != null, KnowledgeAsset::getCourseId, courseId)
            .eq(resourceId != null, KnowledgeAsset::getResourceId, resourceId)
            .eq(podcastId != null, KnowledgeAsset::getPodcastId, podcastId)
            .eq(ownerId != null, KnowledgeAsset::getOwnerId, ownerId)
            .orderByDesc(KnowledgeAsset::getUpdatedAt)
            .orderByDesc(KnowledgeAsset::getCreatedAt);
        return knowledgeAssetMapper.selectList(wrapper).stream()
            .map(this::toView)
            .toList();
    }

    public List<KnowledgeAssetView> listAssets(Long courseId,
                                               Long resourceId,
                                               Long podcastId,
                                               Long ownerId,
                                               Long operatorId,
                                               boolean isAdmin) {
        if (isAdmin) {
            return listAssets(courseId, resourceId, podcastId, ownerId);
        }
        if (operatorId == null) {
            throw new BizException(401, "未登录或会话已失效");
        }
        assertTeacherFiltersAuthorized(courseId, resourceId, podcastId, ownerId, operatorId);

        TeacherAssetScope scope = loadTeacherAssetScope(operatorId);
        LambdaQueryWrapper<KnowledgeAsset> wrapper = new LambdaQueryWrapper<KnowledgeAsset>()
            .eq(courseId != null, KnowledgeAsset::getCourseId, courseId)
            .eq(resourceId != null, KnowledgeAsset::getResourceId, resourceId)
            .eq(podcastId != null, KnowledgeAsset::getPodcastId, podcastId)
            .eq(ownerId != null, KnowledgeAsset::getOwnerId, ownerId)
            .and(owned -> {
                owned.eq(KnowledgeAsset::getOwnerId, operatorId);
                if (!scope.courseIds().isEmpty()) {
                    owned.or().in(KnowledgeAsset::getCourseId, scope.courseIds());
                }
                if (!scope.resourceIds().isEmpty()) {
                    owned.or().in(KnowledgeAsset::getResourceId, scope.resourceIds());
                }
                if (!scope.classIds().isEmpty()) {
                    owned.or().in(KnowledgeAsset::getClassId, scope.classIds());
                }
                if (!scope.podcastIds().isEmpty()) {
                    owned.or().in(KnowledgeAsset::getPodcastId, scope.podcastIds());
                }
            })
            .orderByDesc(KnowledgeAsset::getUpdatedAt)
            .orderByDesc(KnowledgeAsset::getCreatedAt);
        return knowledgeAssetMapper.selectList(wrapper).stream()
            .filter(asset -> isVisibleToTeacher(asset, scope, operatorId))
            .map(this::toView)
            .toList();
    }

    public Map<Long, ResourceKnowledgeSummary> summarizeResources(Set<Long> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return Map.of();
        }
        List<KnowledgeAsset> assets = knowledgeAssetMapper.selectList(new LambdaQueryWrapper<KnowledgeAsset>()
            .in(KnowledgeAsset::getResourceId, resourceIds)
            .orderByDesc(KnowledgeAsset::getUpdatedAt)
            .orderByDesc(KnowledgeAsset::getCreatedAt));
        Map<Long, ResourceKnowledgeSummary> summary = new LinkedHashMap<>();
        for (KnowledgeAsset asset : assets) {
            if (asset == null || asset.getResourceId() == null) {
                continue;
            }
            summary.compute(asset.getResourceId(), (resourceId, existing) -> {
                int totalChunks = (existing == null ? 0 : existing.chunkCount()) + defaultInt(asset.getChunkCount());
                String latestStatus = existing == null ? asset.getStatus() : existing.latestStatus();
                if (existing == null || isLater(asset.getUpdatedAt(), existing.updatedAt())) {
                    latestStatus = asset.getStatus();
                }
                List<String> kinds = new ArrayList<>(existing == null ? List.of() : existing.assetKinds());
                if (!kinds.contains(asset.getAssetKind())) {
                    kinds.add(asset.getAssetKind());
                }
                LocalDateTime updatedAt = existing == null || isLater(asset.getUpdatedAt(), existing.updatedAt())
                    ? asset.getUpdatedAt()
                    : existing.updatedAt();
                return new ResourceKnowledgeSummary(latestStatus, totalChunks, List.copyOf(kinds), updatedAt);
            });
        }
        return summary;
    }

    private KnowledgeAsset findLatestByResource(Long resourceId, String kind) {
        return knowledgeAssetMapper.selectOne(new LambdaQueryWrapper<KnowledgeAsset>()
            .eq(KnowledgeAsset::getResourceId, resourceId)
            .eq(KnowledgeAsset::getAssetKind, kind)
            .orderByDesc(KnowledgeAsset::getUpdatedAt)
            .last("LIMIT 1"));
    }

    private KnowledgeAsset findLatestByPodcast(Long podcastId, String kind) {
        return knowledgeAssetMapper.selectOne(new LambdaQueryWrapper<KnowledgeAsset>()
            .eq(KnowledgeAsset::getPodcastId, podcastId)
            .eq(KnowledgeAsset::getAssetKind, kind)
            .orderByDesc(KnowledgeAsset::getUpdatedAt)
            .last("LIMIT 1"));
    }

    private KnowledgeAsset prepareAsset(KnowledgeAsset asset,
                                        Long ownerId,
                                        Long courseId,
                                        Long classId,
                                        Long sectionId,
                                        Long resourceId,
                                        Long podcastId,
                                        String assetKind,
                                        String title,
                                        String contentType,
                                        String sourceUrl,
                                        String filePath,
                                        String textContent,
                                        String visibility) {
        KnowledgeAsset target = asset == null ? new KnowledgeAsset() : asset;
        target.setOwnerId(ownerId);
        target.setCourseId(courseId);
        target.setClassId(classId);
        target.setSectionId(sectionId);
        target.setResourceId(resourceId);
        target.setPodcastId(podcastId);
        target.setAssetKind(assetKind);
        target.setTitle(title);
        target.setContentType(contentType);
        target.setSourceUrl(sourceUrl);
        target.setFilePath(filePath);
        target.setTextContent(textContent);
        target.setVisibility(StringUtils.hasText(visibility) ? visibility : "course");
        target.setStatus("PARSING");
        target.setChunkCount(0);
        if (target.getCreatedAt() == null) {
            target.setCreatedAt(LocalDateTime.now());
        }
        target.setUpdatedAt(LocalDateTime.now());
        return target;
    }

    private void saveAsset(KnowledgeAsset asset) {
        if (asset.getId() == null) {
            knowledgeAssetMapper.insert(asset);
        } else {
            knowledgeAssetMapper.updateById(asset);
        }
    }

    private int indexText(KnowledgeAsset asset, String text) {
        List<String> parts = TextSplitter.split(text, 200, 500);
        if (parts.isEmpty()) {
            purgeChunks(asset.getId());
            return 0;
        }
        List<DocumentParseSubService.ChunkPayload> chunks = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            chunks.add(new DocumentParseSubService.ChunkPayload(i + 1, null, parts.get(i)));
        }
        return indexChunks(asset, chunks, text);
    }

    private int indexChunks(KnowledgeAsset asset,
                            List<DocumentParseSubService.ChunkPayload> chunks,
                            String textContent) {
        if (chunks == null || chunks.isEmpty()) {
            purgeChunks(asset.getId());
            return 0;
        }
        List<String> contents = chunks.stream().map(DocumentParseSubService.ChunkPayload::content).toList();
        List<List<Double>> vectors = embeddingSupport.generateEmbeddings(contents);
        if (vectors.size() != chunks.size()) {
            throw new BizException(500, "知识资产向量生成失败，数量不一致");
        }
        purgeChunks(asset.getId());
        insertChunks(asset, chunks, vectors);
        asset.setTextContent(textContent);
        return chunks.size();
    }

    private void insertChunks(KnowledgeAsset asset,
                              List<DocumentParseSubService.ChunkPayload> chunks,
                              List<List<Double>> vectors) {
        String sql = """
            INSERT INTO qa_chunk (source, owner_id, course_id, class_id, visibility, content, embedding, meta, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?::vector, ?::jsonb, now(), now())
            """;
        Map<String, Object> baseMeta = new HashMap<>();
        baseMeta.put("assetId", asset.getId());
        baseMeta.put("assetKind", asset.getAssetKind());
        baseMeta.put("title", asset.getTitle());
        baseMeta.put("fileName", asset.getTitle());
        baseMeta.put("contentType", asset.getContentType());
        baseMeta.put("sourceUrl", asset.getSourceUrl());
        baseMeta.put("sectionId", asset.getSectionId());
        baseMeta.put("resourceId", asset.getResourceId());
        baseMeta.put("podcastId", asset.getPodcastId());

        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws java.sql.SQLException {
                DocumentParseSubService.ChunkPayload chunk = chunks.get(i);
                ps.setString(1, sourceForAsset(asset.getId()));
                ps.setObject(2, asset.getOwnerId());
                ps.setObject(3, asset.getCourseId());
                ps.setObject(4, asset.getClassId());
                ps.setString(5, asset.getVisibility());
                ps.setString(6, chunk.content());
                ps.setString(7, embeddingSupport.toPgVector(vectors.get(i)));
                Map<String, Object> meta = new HashMap<>(baseMeta);
                meta.put("chunkIndex", chunk.index());
                meta.put("page", chunk.page());
                meta.put("length", chunk.content() == null ? 0 : chunk.content().length());
                ps.setString(8, embeddingSupport.toJson(meta));
            }

            @Override
            public int getBatchSize() {
                return chunks.size();
            }
        });
    }

    private void purgeChunks(Long assetId) {
        jdbcTemplate.update("DELETE FROM qa_chunk WHERE source = ?", sourceForAsset(assetId));
    }

    private void markFailed(KnowledgeAsset asset, Exception ex) {
        asset.setStatus("FAILED");
        asset.setChunkCount(0);
        asset.setUpdatedAt(LocalDateTime.now());
        knowledgeAssetMapper.updateById(asset);
        log.warn("[KNOWLEDGE_ASSET] index failed | asset={} | kind={} | msg={}",
            asset.getId(), asset.getAssetKind(), ex.getMessage());
    }

    private Resource requireResource(Long resourceId) {
        Resource resource = resourceMapper.selectById(resourceId);
        if (resource == null) {
            throw new BizException(404, "资源不存在");
        }
        return resource;
    }

    private void assertTeacherFiltersAuthorized(Long courseId,
                                                Long resourceId,
                                                Long podcastId,
                                                Long ownerId,
                                                Long operatorId) {
        if (ownerId != null && !Objects.equals(ownerId, operatorId)) {
            throw new BizException(403, "无权限查看该知识资产");
        }
        if (courseId != null) {
            requireOwnedCourse(courseId, operatorId);
        }
        if (resourceId != null) {
            Resource resource = requireResource(resourceId);
            requireOwnedCourse(resource.getCourseId(), operatorId);
        }
        if (podcastId != null) {
            requireAuthorizedPodcast(podcastId, operatorId);
        }
    }

    private Course requireOwnedCourse(Long courseId, Long operatorId) {
        if (courseId == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        if (!Objects.equals(course.getTeacherId(), operatorId)) {
            throw new BizException(403, "无权限查看该课程知识资产");
        }
        return course;
    }

    private void requireAuthorizedPodcast(Long podcastId, Long operatorId) {
        if (podcastId == null) {
            throw new BizException(400, "播客 ID 不能为空");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
            "SELECT p.user_id, p.course_id, c.teacher_id FROM podcast p LEFT JOIN course c ON c.id = p.course_id WHERE p.id = ?",
            podcastId
        );
        if (rows.isEmpty()) {
            throw new BizException(404, "播客不存在");
        }
        Map<String, Object> row = rows.get(0);
        Long userId = longValue(row.get("user_id"));
        Long teacherId = longValue(row.get("teacher_id"));
        if (!Objects.equals(userId, operatorId) && !Objects.equals(teacherId, operatorId)) {
            throw new BizException(403, "无权限查看该播客知识资产");
        }
    }

    private TeacherAssetScope loadTeacherAssetScope(Long operatorId) {
        List<Long> courseIds = courseMapper.selectList(new LambdaQueryWrapper<Course>()
                .select(Course::getId)
                .eq(Course::getTeacherId, operatorId))
            .stream()
            .map(Course::getId)
            .filter(Objects::nonNull)
            .toList();
        List<Long> resourceIds = courseIds.isEmpty()
            ? List.of()
            : resourceMapper.selectList(new LambdaQueryWrapper<Resource>()
                .select(Resource::getId)
                .in(Resource::getCourseId, courseIds))
                .stream()
                .map(Resource::getId)
                .filter(Objects::nonNull)
                .toList();
        List<Long> classIds = classroomMapper.selectList(new LambdaQueryWrapper<Classroom>()
                .select(Classroom::getId)
                .eq(Classroom::getTeacherId, operatorId))
            .stream()
            .map(Classroom::getId)
            .filter(Objects::nonNull)
            .toList();
        List<Long> podcastIds = loadAuthorizedPodcastIds(operatorId, courseIds);
        return new TeacherAssetScope(courseIds, resourceIds, classIds, podcastIds);
    }

    private List<Long> loadAuthorizedPodcastIds(Long operatorId, List<Long> courseIds) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT id FROM podcast WHERE user_id = ?");
        args.add(operatorId);
        if (courseIds != null && !courseIds.isEmpty()) {
            sql.append(" OR course_id IN (");
            for (int i = 0; i < courseIds.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append("?");
                args.add(courseIds.get(i));
            }
            sql.append(")");
        }
        try {
            return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> rs.getLong("id"), args.toArray());
        } catch (Exception ex) {
            log.debug("[KNOWLEDGE_ASSET] podcast scope lookup skipped | teacher={} | msg={}", operatorId, ex.getMessage());
            return List.of();
        }
    }

    private boolean isVisibleToTeacher(KnowledgeAsset asset, TeacherAssetScope scope, Long operatorId) {
        if (asset == null) {
            return false;
        }
        if (Objects.equals(asset.getOwnerId(), operatorId)) {
            return true;
        }
        if (asset.getPodcastId() != null || KIND_PODCAST_SCRIPT.equals(asset.getAssetKind())) {
            return false;
        }
        return hasAnyRelation(asset) && areAllRelationsAuthorized(asset, scope);
    }

    private boolean isExtractableByTeacher(KnowledgeAsset asset, TeacherAssetScope scope, Long operatorId) {
        if (asset == null) {
            return false;
        }
        if (Objects.equals(asset.getOwnerId(), operatorId)) {
            return areAllRelationsAuthorized(asset, scope);
        }
        if (asset.getPodcastId() != null || KIND_PODCAST_SCRIPT.equals(asset.getAssetKind())) {
            return false;
        }
        return hasAnyRelation(asset) && areAllRelationsAuthorized(asset, scope);
    }

    private boolean hasAnyRelation(KnowledgeAsset asset) {
        return asset.getCourseId() != null
            || asset.getResourceId() != null
            || asset.getClassId() != null
            || asset.getPodcastId() != null;
    }

    private boolean areAllRelationsAuthorized(KnowledgeAsset asset, TeacherAssetScope scope) {
        if (asset.getCourseId() != null) {
            if (!scope.courseIds().contains(asset.getCourseId())) {
                return false;
            }
        }
        if (asset.getResourceId() != null) {
            if (!scope.resourceIds().contains(asset.getResourceId())) {
                return false;
            }
        }
        if (asset.getClassId() != null) {
            if (!scope.classIds().contains(asset.getClassId())) {
                return false;
            }
        }
        if (asset.getPodcastId() != null) {
            if (!scope.podcastIds().contains(asset.getPodcastId())) {
                return false;
            }
        }
        return true;
    }

    private AssetRelationSnapshot resolveAssetRelations(KnowledgeAsset asset, boolean failClosed) {
        Resource resource = null;
        if (asset.getResourceId() != null) {
            resource = resourceMapper.selectById(asset.getResourceId());
            if (resource == null && failClosed) {
                throw new BizException(403, "知识资产资源归属不可验证");
            }
        }
        PodcastScope podcast = null;
        if (asset.getPodcastId() != null) {
            podcast = loadPodcastScope(asset.getPodcastId());
            if (podcast == null && failClosed) {
                throw new BizException(403, "知识资产播客归属不可验证");
            }
        }
        return new AssetRelationSnapshot(resource, podcast);
    }

    private Long resolveConsistentCourseId(KnowledgeAsset asset,
                                           AssetRelationSnapshot relations,
                                           Long requestedCourseId) {
        Long courseId = null;
        courseId = mergeCourseId(courseId, asset.getCourseId());
        if (relations.resource() != null) {
            courseId = mergeCourseId(courseId, relations.resource().getCourseId());
        }
        if (relations.podcast() != null) {
            courseId = mergeCourseId(courseId, relations.podcast().courseId());
        }
        if (requestedCourseId != null) {
            if (courseId == null || !Objects.equals(courseId, requestedCourseId)) {
                throw new BizException(403, "请求课程与知识资产归属不一致");
            }
        }
        return courseId;
    }

    private Long mergeCourseId(Long current, Long candidate) {
        if (candidate == null) {
            return current;
        }
        if (current != null && !Objects.equals(current, candidate)) {
            throw new BizException(403, "知识资产课程归属不一致");
        }
        return candidate;
    }

    private PodcastScope loadPodcastScope(Long podcastId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
            "SELECT p.user_id, p.course_id, c.teacher_id FROM podcast p LEFT JOIN course c ON c.id = p.course_id WHERE p.id = ?",
            podcastId
        );
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        return new PodcastScope(
            longValue(row.get("user_id")),
            longValue(row.get("course_id")),
            longValue(row.get("teacher_id"))
        );
    }

    private Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String resolveContentType(String url) {
        String ext = fileStorageService.resolveExtensionFromUrl(url);
        if (!StringUtils.hasText(ext)) {
            throw new BizException(400, "无法识别资源文件类型");
        }
        return ext;
    }

    public boolean supportsResourceFile(Resource resource) {
        if (resource == null || !StringUtils.hasText(resource.getUrl())) {
            return false;
        }
        String ext = fileStorageService.resolveExtensionFromUrl(resource.getUrl());
        return documentParseSubService.supportsType(ext);
    }

    private String resolveTitle(String url) {
        String raw = url == null ? "" : url.trim();
        int slash = raw.lastIndexOf('/');
        return slash >= 0 && slash < raw.length() - 1 ? raw.substring(slash + 1) : raw;
    }

    private String joinChunks(Collection<DocumentParseSubService.ChunkPayload> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (DocumentParseSubService.ChunkPayload chunk : chunks) {
            if (chunk == null || !StringUtils.hasText(chunk.content())) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append('\n');
            }
            builder.append(chunk.content());
        }
        return builder.toString();
    }

    private String sourceForAsset(Long assetId) {
        return "asset:" + assetId;
    }

    private boolean isLater(LocalDateTime left, LocalDateTime right) {
        if (left == null) {
            return false;
        }
        if (right == null) {
            return true;
        }
        return left.isAfter(right);
    }

    private int defaultInt(Integer value) {
        return value == null ? 0 : value;
    }

    private KnowledgeAssetView toView(KnowledgeAsset asset) {
        return new KnowledgeAssetView(
            asset.getId(),
            asset.getOwnerId(),
            asset.getCourseId(),
            asset.getClassId(),
            asset.getSectionId(),
            asset.getResourceId(),
            asset.getPodcastId(),
            asset.getAssetKind(),
            asset.getTitle(),
            asset.getContentType(),
            asset.getSourceUrl(),
            asset.getVisibility(),
            asset.getStatus(),
            defaultInt(asset.getChunkCount()),
            asset.getUpdatedAt(),
            preview(asset.getTextContent())
        );
    }

    private String parseSubtitleText(String text, String ext) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder builder = new StringBuilder();
        for (String rawLine : normalized.split("\n")) {
            String line = rawLine == null ? "" : rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.matches("^\\d+$")) {
                continue;
            }
            if ("vtt".equalsIgnoreCase(ext) && line.startsWith("WEBVTT")) {
                continue;
            }
            if (line.contains("-->")) {
                continue;
            }
            line = line.replaceAll("<[^>]+>", "").trim();
            if (!StringUtils.hasText(line)) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append('\n');
            }
            builder.append(line);
        }
        return builder.toString();
    }

    private String preview(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String normalized = text.trim().replaceAll("\\s+", " ");
        return normalized.length() <= 180 ? normalized : normalized.substring(0, 180) + "...";
    }

    public record ResourceKnowledgeSummary(
        String latestStatus,
        int chunkCount,
        List<String> assetKinds,
        LocalDateTime updatedAt
    ) {
    }

    public record ExtractableAssetText(Long courseId, String text) {
    }

    private record TeacherAssetScope(
        List<Long> courseIds,
        List<Long> resourceIds,
        List<Long> classIds,
        List<Long> podcastIds
    ) {
    }

    private record AssetRelationSnapshot(Resource resource, PodcastScope podcast) {
    }

    private record PodcastScope(Long userId, Long courseId, Long courseTeacherId) {
    }
}
