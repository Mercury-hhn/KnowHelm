package com.example.learning.modules.rag;
import lombok.Data;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.rag.model.RagChunkView;
import com.example.learning.modules.rag.model.RagDocumentView;
import com.example.learning.modules.rag.model.RagIndexStatusView;
import com.example.learning.modules.rag.model.RagRebuildResultView;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * RAG 入口：提供文档切片写入与检索测试。
 */
@RestController
@RequestMapping("/api/rag")
@Validated
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class RagController {

    private final RagService ragService;
    private final DocumentRagService documentRagService;
    private final EnrollMapper enrollMapper;
    private final ClassMemberMapper classMemberMapper;
    private final RagAuthorizationService authorizationService;
    @Autowired(required = false)
    private DocumentFigureService documentFigureService;

    public RagController(RagService ragService, DocumentRagService documentRagService,
                         EnrollMapper enrollMapper,
                         ClassMemberMapper classMemberMapper,
                         RagAuthorizationService authorizationService) {
        this.ragService = ragService;
        this.documentRagService = documentRagService;
        this.enrollMapper = enrollMapper;
        this.classMemberMapper = classMemberMapper;
        this.authorizationService = authorizationService;
    }

    /**
     * 写入简单的文本切片，便于本地/演示环境快速校验向量生成。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/ingest")
    public ApiResponse<RagWriteResponse> ingest(@Valid @RequestBody RagIngestRequest request,
                                                Authentication authentication) {
        RagAuthorizationService.RagScope scope = authorizationService.resolveWriteScope(
            authentication,
            request.ownerId(),
            request.courseId(),
            request.classId()
        );
        List<Long> ids = ragService.upsertChunks(
            request.source(),
            scope.ownerId(),
            scope.courseId(),
            scope.classId(),
            request.visibility(),
            request.contents()
        );
        return ApiResponse.ok(new RagWriteResponse(ids.size(), ids));
    }

    /**
     * 上传文件并触发解析/切分/向量化。userId 从认证信息中提取，防止伪造。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @PostMapping(value = "/doc/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<RagDocIngestResponse> uploadDoc(@RequestParam("file") MultipartFile file,
                                                       @RequestParam(required = false) Long courseId,
                                                       @RequestParam(required = false) Long classId,
                                                       @RequestParam(required = false, defaultValue = "course") String visibility,
                                                       Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if (!SecurityUtils.hasAuthority(authentication, "ADMIN")
                && !SecurityUtils.hasAuthority(authentication, "TEACHER")
                && !"private".equalsIgnoreCase(visibility)) {
            throw new BizException(403, "学生仅支持 private 可见性");
        }
        if (SecurityUtils.hasAuthority(authentication, "STUDENT")) {
            requireStudentUploadScope(userId, courseId, classId);
        }
        if (SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            authorizationService.requireTeacherCourse(authentication, courseId);
            authorizationService.requireTeacherClass(authentication, classId);
        }
        DocumentRagService.IngestResult result = documentRagService.ingestDocument(file, userId, courseId, classId, visibility);
        return ApiResponse.ok(new RagDocIngestResponse(
            result.documentId(),
            result.chunkCount(),
            result.fileUrl(),
            result.status()
        ));
    }

    /**
     * 按文档权限读取抽取出来的 PDF 讲义源配图（PNG）。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @GetMapping(value = "/figures/{figureId}/image", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> getFigureImage(@PathVariable Long figureId,
                                                 Authentication authentication) {
        if (documentFigureService == null) {
            throw new BizException(404, "讲义配图服务未启用");
        }
        byte[] bytes = documentFigureService.loadAuthorizedFigureImage(figureId, authentication);
        return ResponseEntity.ok()
            .contentType(MediaType.IMAGE_PNG)
            .cacheControl(CacheControl.maxAge(300, TimeUnit.SECONDS).cachePrivate())
            .body(bytes);
    }

    private void requireStudentUploadScope(Long userId, Long courseId, Long classId) {
        if (courseId != null) {
            Long enrolled = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
                .eq(Enroll::getUserId, userId)
                .eq(Enroll::getCourseId, courseId));
            if (enrolled == null || enrolled == 0) {
                throw new BizException(403, "未加入该课程，不能将私有文档绑定到课程");
            }
        }
        if (classId != null) {
            Long member = classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
                .eq(ClassMember::getClassId, classId)
                .eq(ClassMember::getUserId, userId));
            if (member == null || member == 0) {
                throw new BizException(403, "未加入该班级，不能将私有文档绑定到班级");
            }
        }
    }

    /**
     * 重新向量化指定文档。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @PostMapping("/doc/{id}/reindex")
    public ApiResponse<RagDocIngestResponse> reindexDoc(@PathVariable("id") Long documentId,
                                                        Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if (SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            authorizationService.requireTeacherDocumentAccess(authentication, documentId);
        }
        boolean privileged = SecurityUtils.hasAuthority(authentication, "ADMIN");
        DocumentRagService.IngestResult result = documentRagService.reindexDocument(documentId, userId, privileged);
        return ApiResponse.ok(new RagDocIngestResponse(
            result.documentId(),
            result.chunkCount(),
            result.fileUrl(),
            result.status()
        ));
    }

    /**
     * 从中断检查点继续向量化指定文档（仅计算剩余分块）。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @PostMapping({"/documents/{docId}/resume-index", "/doc/{docId}/resume-index"})
    public ApiResponse<RagDocIngestResponse> resumeIndexDoc(@PathVariable("docId") Long documentId,
                                                            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if (SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            authorizationService.requireTeacherDocumentAccess(authentication, documentId);
        }
        boolean privileged = SecurityUtils.hasAuthority(authentication, "ADMIN");
        DocumentRagService.IngestResult result = documentRagService.resumeIndexDocument(documentId, userId, privileged);
        return ApiResponse.ok(new RagDocIngestResponse(
            result.documentId(),
            result.chunkCount(),
            result.fileUrl(),
            result.status()
        ));
    }

    /**
     * 删除指定文档，并同步清理对应切片。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @DeleteMapping("/doc/{id}")
    public ApiResponse<RagDeleteDocResponse> deleteDoc(@PathVariable("id") Long documentId,
                                                       Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if (SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            authorizationService.requireTeacherDocumentAccess(authentication, documentId);
        }
        boolean privileged = SecurityUtils.hasAuthority(authentication, "ADMIN");
        int deletedChunks = documentRagService.deleteDocument(documentId, userId, privileged);
        return ApiResponse.ok(new RagDeleteDocResponse(deletedChunks));
    }

    /**
     * 直接提交原始文本，由服务端切分后入库。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/ingest/raw")
    public ApiResponse<RagWriteResponse> ingestRaw(@Valid @RequestBody RagRawRequest request,
                                                   Authentication authentication) {
        RagAuthorizationService.RagScope scope = authorizationService.resolveWriteScope(
            authentication,
            request.ownerId(),
            request.courseId(),
            request.classId()
        );
        List<Long> ids = ragService.ingestRawText(
            request.source(),
            scope.ownerId(),
            scope.courseId(),
            scope.classId(),
            request.visibility(),
            request.rawText()
        );
        return ApiResponse.ok(new RagWriteResponse(ids.size(), ids));
    }

    /**
     * 删除指定范围的切片，便于重建。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/purge")
    public ApiResponse<RagPurgeResponse> purge(@Valid @RequestBody RagPurgeRequest request,
                                               Authentication authentication) {
        RagAuthorizationService.RagScope scope = authorizationService.resolveTeacherOwnedScope(
            authentication,
            request.ownerId(),
            request.courseId(),
            request.classId()
        );
        int deleted = ragService.purge(request.source(), scope.courseId(), scope.classId(), scope.ownerId());
        return ApiResponse.ok(new RagPurgeResponse(deleted));
    }

    /**
     * 查看当前索引状态（管理端）。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/status")
    public ApiResponse<RagIndexStatusView> status(@RequestParam(required = false) Long courseId,
                                                    @RequestParam(required = false) Long ownerId,
                                                    Authentication authentication) {
        RagAuthorizationService.RagScope scope = authorizationService.resolveTeacherOwnedScope(
            authentication,
            ownerId,
            courseId,
            null
        );
        return ApiResponse.ok(documentRagService.indexStatus(scope.courseId(), scope.ownerId()));
    }

    /**
     * 批量重建文档索引（管理端）。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/rebuild")
    public ApiResponse<RagRebuildResultView> rebuild(@RequestBody RagRebuildRequest request,
                                                     Authentication authentication) {
        if (request == null || (request.courseId() == null && request.ownerId() == null)) {
            throw new BizException(400, "请至少指定 courseId 或 ownerId");
        }
        Long userId = SecurityUtils.currentUserId(authentication);
        RagAuthorizationService.RagScope scope = authorizationService.resolveTeacherOwnedScope(
            authentication,
            request.ownerId(),
            request.courseId(),
            null
        );
        return ApiResponse.ok(documentRagService.rebuildDocuments(scope.courseId(), scope.ownerId(), userId, true));
    }

    /**
     * 获取文档列表。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @GetMapping("/documents")
    public ApiResponse<List<RagDocumentView>> listDocuments(
             @RequestParam(required = false) Long courseId,
             Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if (SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            authorizationService.requireTeacherCourse(authentication, courseId);
        }
        boolean privileged = SecurityUtils.hasAuthority(authentication, "ADMIN");
        return ApiResponse.ok(documentRagService.listDocuments(userId, courseId, privileged));
    }

    /**
     * 基于向量检索切片，返回最相似的 Top-K。
     * 增加课程归属校验：学生只能检索已选课程的文档。
     */
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @GetMapping("/search")
    public ApiResponse<List<RagChunkView>> search(@RequestParam @NotBlank String query,
                                                          @RequestParam(required = false) Long courseId,
                                                          @RequestParam(required = false) Long classId,
                                                          @RequestParam(required = false) Long ownerId,
                                                          @RequestParam(required = false) @Min(1) Integer limit,
                                                          Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);

        boolean admin = SecurityUtils.hasAuthority(authentication, "ADMIN");
        boolean teacher = SecurityUtils.hasAuthority(authentication, "TEACHER");

        // 学生查询：必须限定 courseId，且只返回 course/private（private 仅本人可见）
        if (!admin && !teacher) {
            if (courseId == null) {
                throw new BizException(400, "学生检索需指定 courseId");
            }
            Long enrolled = enrollMapper.selectCount(
                new LambdaQueryWrapper<Enroll>()
                    .eq(Enroll::getUserId, userId)
                    .eq(Enroll::getCourseId, courseId)
            );
            if (enrolled == null || enrolled == 0) {
                return ApiResponse.ok(List.of());
            }
            return ApiResponse.ok(
                ragService.searchCourseVisibleForStudent(query, courseId, userId, limit).stream()
                    .map(chunk -> new RagChunkView(
                        chunk.id(),
                        chunk.source(),
                        chunk.courseId(),
                        chunk.classId(),
                        chunk.visibility(),
                        chunk.content(),
                        chunk.meta(),
                        chunk.distance()
                    ))
                    .toList()
            );
        }

        RagAuthorizationService.RagScope scope = authorizationService.resolveTeacherOwnedScope(
            authentication,
            ownerId,
            courseId,
            classId
        );
        boolean teacherScopedToCourseOrClass = teacher && (scope.courseId() != null || scope.classId() != null);
        var chunks = teacher && !teacherScopedToCourseOrClass
            ? ragService.searchOwnedOnly(query, scope.courseId(), scope.classId(), scope.ownerId(), limit)
            : ragService.search(query, scope.courseId(), scope.classId(), scope.ownerId(), limit);
        return ApiResponse.ok(
            chunks.stream()
                .map(chunk -> new RagChunkView(
                    chunk.id(),
                    chunk.source(),
                    chunk.courseId(),
                    chunk.classId(),
                    chunk.visibility(),
                    chunk.content(),
                    chunk.meta(),
                    chunk.distance()
                ))
                .toList()
        );
    }

    /**
     * 简单写入类接口返回。
     */
    public record RagWriteResponse(int count, List<Long> ids) {
    }

    /**
     * 文档上传/重建返回。
     */
    public record RagDocIngestResponse(Long documentId, int chunkCount, String fileUrl, String status) {
    }

    /**
     * 文档删除返回。
     */
    public record RagDeleteDocResponse(int deletedChunks) {
    }

    /**
     * 切片清理返回。
     */
    public record RagPurgeResponse(int deleted) {
    }

    public record RagIngestRequest(
        @NotBlank String source,
        Long ownerId,
        Long courseId,
        Long classId,
        String visibility,
        @NotEmpty List<@NotBlank String> contents
    ) {
    }

    public record RagRawRequest(
        @NotBlank String source,
        Long ownerId,
        Long courseId,
        Long classId,
        String visibility,
        @NotBlank String rawText
    ) {
    }

    public record RagPurgeRequest(
        String source,
        Long ownerId,
        Long courseId,
        Long classId
    ) {
    }

    public record RagRebuildRequest(
        Long courseId,
        Long ownerId
    ) {
    }
}
