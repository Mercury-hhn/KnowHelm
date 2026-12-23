package com.example.learning.modules.rag;

import com.example.learning.modules.rag.model.RagChunk;
import com.example.learning.modules.admin.service.AdminSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * RAG 服务门面：保持原有公开接口不变，内部委托给写入/检索子服务处理，
 * 以降低单文件复杂度并提升可维护性。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class RagService {

    private final RagIngestSubService ingestSubService;
    private final RagSearchSubService searchSubService;
    private final AdminSettingsService adminSettingsService;

    public RagService(RagIngestSubService ingestSubService,
                      RagSearchSubService searchSubService,
                      AdminSettingsService adminSettingsService) {
        this.ingestSubService = ingestSubService;
        this.searchSubService = searchSubService;
        this.adminSettingsService = java.util.Objects.requireNonNull(adminSettingsService);
    }

    /**
     * 写入/追加文档切片。
     */
    public List<Long> upsertChunks(String source,
                                   Long ownerId,
                                   Long courseId,
                                   Long classId,
                                   String visibility,
                                   List<String> contents) {
        adminSettingsService.requireAiEnabled();
        return ingestSubService.upsertChunks(source, ownerId, courseId, classId, visibility, contents);
    }

    /**
     * 清洗并切分原始文本后入库。
     */
    public List<Long> ingestRawText(String source,
                                    Long ownerId,
                                    Long courseId,
                                    Long classId,
                                    String visibility,
                                    String rawText) {
        adminSettingsService.requireAiEnabled();
        return ingestSubService.ingestRawText(source, ownerId, courseId, classId, visibility, rawText);
    }

    /**
     * 删除指定范围的切片，支持重建或清理。
     */
    public int purge(String source, Long courseId, Long classId, Long ownerId) {
        return ingestSubService.purge(source, courseId, classId, ownerId);
    }

    /**
     * 检索相似切片。
     */
    public List<RagChunk> search(String query, Long courseId, Long classId, Long ownerId, Integer limit) {
        adminSettingsService.requireAiEnabled();
        return searchSubService.search(query, courseId, classId, ownerId, limit);
    }

    /**
     * 仅检索指定 owner 的切片，不自动并入 ownerless/shared 切片。
     */
    public List<RagChunk> searchOwnedOnly(String query, Long courseId, Long classId, Long ownerId, Integer limit) {
        adminSettingsService.requireAiEnabled();
        return searchSubService.searchOwnedOnly(query, courseId, classId, ownerId, limit);
    }

    /**
     * 无用户身份的默认检索：允许课程/班级公共资料，但排除 private 切片。
     */
    public List<RagChunk> searchWithoutPrivate(String query, Long courseId, Long classId, Integer limit) {
        adminSettingsService.requireAiEnabled();
        return searchSubService.searchWithoutPrivate(query, courseId, classId, limit);
    }

    /**
     * 增强搜索：混合搜索（向量 + 关键词）+ 相关性阈值 + 结果去重。
     */
    public List<RagChunk> searchEnhanced(String query,
                                         Long courseId,
                                         Long classId,
                                         Long ownerId,
                                         Integer limit,
                                         Double distanceThreshold,
                                         boolean enableKeywordBoost) {
        adminSettingsService.requireAiEnabled();
        return searchSubService.searchEnhanced(query, courseId, classId, ownerId, limit, distanceThreshold, enableKeywordBoost);
    }

    /**
     * 无用户身份的默认增强检索：排除 private 切片。
     */
    public List<RagChunk> searchEnhancedWithoutPrivate(String query,
                                                       Long courseId,
                                                       Long classId,
                                                       Integer limit,
                                                       Double distanceThreshold,
                                                       boolean enableKeywordBoost) {
        adminSettingsService.requireAiEnabled();
        return searchSubService.searchEnhancedWithoutPrivate(query, courseId, classId, limit, distanceThreshold, enableKeywordBoost);
    }

    /**
     * 学生可见范围内的课程检索：只返回 course/private，且 private 仅对本人可见。
     */
    public List<RagChunk> searchCourseVisibleForStudent(String query, Long courseId, Long userId, Integer limit) {
        adminSettingsService.requireAiEnabled();
        return searchSubService.searchCourseVisibleForStudent(query, courseId, userId, limit);
    }

    /**
     * 学生可见范围内的课程增强检索：向量 + 关键词增强。
     */
    public List<RagChunk> searchCourseVisibleEnhancedForStudent(String query,
                                                                Long courseId,
                                                                Long userId,
                                                                Integer limit,
                                                                Double distanceThreshold,
                                                                boolean enableKeywordBoost) {
        adminSettingsService.requireAiEnabled();
        return searchSubService.searchCourseVisibleEnhancedForStudent(query, courseId, userId, limit, distanceThreshold, enableKeywordBoost);
    }
}
