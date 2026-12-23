package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.service.LearnService;
import com.example.learning.modules.admin.service.AdminSettingsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * AI endpoints for assistant chat and quiz generation.
 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiService aiService;
    private final LearnService learnService;
    private final AiModelInvoker invoker;
    private final CourseMapper courseMapper;
    private final AssistantSessionService assistantSessionService;
    private final InnovationMetricService innovationMetricService;
    private final AssistantFeatureRegistry assistantFeatureRegistry;
    private final AssistantMemoryService assistantMemoryService;
    private final AssistantChatTurnOrchestrator assistantChatTurnOrchestrator;
    private final AssistantSavedAssetService assistantSavedAssetService;
    private final AdminSettingsService adminSettingsService;
    private final AssistantQuizDraftService assistantQuizDraftService;

    @Autowired(required = false)
    private com.example.learning.modules.course.mapper.SectionMapper sectionMapper;

    @Autowired(required = false)
    private AssistantReferenceResolverService assistantReferenceResolverService;

    @Autowired
    public AiController(AiService aiService,
                        LearnService learnService,
                        AiModelInvoker invoker,
                        CourseMapper courseMapper,
                        AssistantSessionService assistantSessionService,
                        InnovationMetricService innovationMetricService,
                        AssistantFeatureRegistry assistantFeatureRegistry,
                        AssistantMemoryService assistantMemoryService,
                        AssistantChatTurnOrchestrator assistantChatTurnOrchestrator,
                        AssistantSavedAssetService assistantSavedAssetService,
                        AdminSettingsService adminSettingsService,
                        AssistantQuizDraftService assistantQuizDraftService) {
        this.aiService = aiService;
        this.learnService = learnService;
        this.invoker = invoker;
        this.courseMapper = courseMapper;
        this.assistantSessionService = assistantSessionService;
        this.innovationMetricService = innovationMetricService;
        this.assistantFeatureRegistry = assistantFeatureRegistry;
        this.assistantMemoryService = assistantMemoryService;
        this.assistantChatTurnOrchestrator = assistantChatTurnOrchestrator;
        this.assistantSavedAssetService = assistantSavedAssetService;
        this.adminSettingsService = adminSettingsService;
        this.assistantQuizDraftService = assistantQuizDraftService;
    }

    /** Backward-compatible constructor for focused controller contract tests. */
    public AiController(AiService aiService,
                        LearnService learnService,
                        AiModelInvoker invoker,
                        CourseMapper courseMapper,
                        AssistantSessionService assistantSessionService,
                        InnovationMetricService innovationMetricService,
                        AssistantFeatureRegistry assistantFeatureRegistry,
                        AssistantMemoryService assistantMemoryService,
                        AssistantChatTurnOrchestrator assistantChatTurnOrchestrator,
                        AssistantSavedAssetService assistantSavedAssetService) {
        this(aiService, learnService, invoker, courseMapper, assistantSessionService,
            innovationMetricService, assistantFeatureRegistry, assistantMemoryService,
            assistantChatTurnOrchestrator, assistantSavedAssetService, null, null);
    }

    /**
     * Conversation endpoint for study assistant.
     */
    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/chat")
    public ApiResponse<AssistantChatResponse> chat(@Valid @RequestBody AssistantChatRequest request,
                                                   Authentication authentication) {
        requireAiEnabled();
        Long userId = SecurityUtils.currentUserId(authentication);
        validateCourseAccess(userId, request.courseId());
        boolean hasSession = request.sessionId() != null;
        boolean hasTurn = request.turnId() != null && !request.turnId().isBlank();
        if (hasSession != hasTurn) {
            throw new BizException(400, "ASSISTANT_SESSION_AND_TURN_REQUIRED_TOGETHER");
        }
        if (hasSession) {
            assistantFeatureRegistry.requireWorkspaceWrite();
        }
        boolean hasExtraContext = request.readingContext() != null
            || (request.references() != null && !request.references().isEmpty());
        AssistantChatResponse response;
        if (!hasSession) {
            if (hasExtraContext && assistantReferenceResolverService != null) {
                AssistantReferenceResolverService.ResolvedContext resolved = assistantReferenceResolverService.resolve(
                    userId, request.courseId(), request.readingContext(), List.of(), request.references());
                response = aiService.assistantChatWithSources(
                    userId, request.courseId(), request.message(), request.history(), resolved);
            } else {
                response = aiService.assistantChatWithSources(
                    userId, request.courseId(), request.message(), request.history());
            }
        } else {
            response = hasExtraContext
                ? assistantChatTurnOrchestrator.chat(
                    userId,
                    request.courseId(),
                    request.message(),
                    request.history(),
                    request.sessionId(),
                    request.turnId(),
                    request.readingContext(),
                    request.references())
                : assistantChatTurnOrchestrator.chat(
                    userId,
                    request.courseId(),
                    request.message(),
                    request.history(),
                    request.sessionId(),
                    request.turnId());
        }
        innovationMetricService.recordCourseEvent(userId, request.courseId(), "assistant", "chat");
        return ApiResponse.ok(response);
    }

    /**
     * 可恢复流式对话端点（SSE）：边生成边持久化 partial_content，支持断线恢复、立即作答与截断续写。
     */
    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping(value = "/assistant/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@Valid @RequestBody AssistantChatRequest request,
                                 Authentication authentication) {
        requireAiEnabled();
        Long userId = SecurityUtils.currentUserId(authentication);
        validateCourseAccess(userId, request.courseId());
        if (request.sessionId() == null || request.turnId() == null || request.turnId().isBlank()) {
            throw new BizException(400, "ASSISTANT_SESSION_AND_TURN_REQUIRED_TOGETHER");
        }
        assistantFeatureRegistry.requireWorkspaceWrite();
        innovationMetricService.recordCourseEvent(userId, request.courseId(), "assistant", "chat");
        return assistantChatTurnOrchestrator.chatStream(
            userId,
            request.courseId(),
            request.message(),
            request.history(),
            request.sessionId(),
            request.turnId(),
            request.readingContext(),
            request.references());
    }

    private void validateCourseAccess(Long userId, Long courseId) {
        if (courseMapper.selectById(courseId) == null) {
            throw new BizException(404, "课程不存在");
        }
        if (!learnService.enrolled(userId, courseId)) {
            throw new BizException(403, "未报名该课程");
        }
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/features")
    public ApiResponse<AssistantFeatureRegistry.AssistantFeatureSnapshot> features() {
        return ApiResponse.ok(assistantFeatureRegistry.snapshot());
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/sessions")
    public ApiResponse<List<AssistantSessionSummary>> listSessions(Authentication authentication) {
        return ApiResponse.ok(assistantSessionService.listSessions(SecurityUtils.currentUserId(authentication)));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/sessions/{sessionId}")
    public ApiResponse<AssistantSessionDetail> getSession(@PathVariable Long sessionId,
                                                          Authentication authentication) {
        return ApiResponse.ok(assistantSessionService.getSession(SecurityUtils.currentUserId(authentication), sessionId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/sessions/{sessionId}/turns")
    public ApiResponse<List<AssistantTurnService.TurnView>> listTurns(@PathVariable Long sessionId,
                                                                       Authentication authentication) {
        return ApiResponse.ok(assistantChatTurnOrchestrator.listTurns(
            SecurityUtils.currentUserId(authentication), sessionId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/sessions/{sessionId}/turns/{requestId}/activities")
    public ApiResponse<List<AssistantActivityService.ActivityView>> listTurnActivities(
            @PathVariable Long sessionId,
            @PathVariable String requestId,
            Authentication authentication) {
        return ApiResponse.ok(assistantChatTurnOrchestrator.listActivities(
            SecurityUtils.currentUserId(authentication), sessionId, requestId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/sessions/{sessionId}/turns/{requestId}/stop")
    public ApiResponse<AssistantTurnService.TurnView> stopTurn(@PathVariable Long sessionId,
                                                               @PathVariable String requestId,
                                                               Authentication authentication) {
        return ApiResponse.ok(assistantChatTurnOrchestrator.stop(
            SecurityUtils.currentUserId(authentication), sessionId, requestId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping(value = "/assistant/sessions/{sessionId}/turns/{requestId}/resume",
                produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter resumeTurnStream(@PathVariable Long sessionId,
                                       @PathVariable String requestId,
                                       Authentication authentication) {
        requireAiEnabled();
        return assistantChatTurnOrchestrator.resumeStream(
            SecurityUtils.currentUserId(authentication), sessionId, requestId);
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/sessions/{sessionId}/turns/{requestId}/answer-now")
    public ApiResponse<Map<String, Object>> answerNow(@PathVariable Long sessionId,
                                                      @PathVariable String requestId,
                                                      Authentication authentication) {
        return ApiResponse.ok(assistantChatTurnOrchestrator.requestAnswerNow(
            SecurityUtils.currentUserId(authentication), sessionId, requestId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/sessions/{sessionId}/turns/{requestId}/continue")
    public ApiResponse<AssistantChatTurnOrchestrator.ContinueTurnResult> continueTurn(
            @PathVariable Long sessionId,
            @PathVariable String requestId,
            @RequestBody(required = false) AssistantContinueRequest request,
            Authentication authentication) {
        requireAiEnabled();
        assistantFeatureRegistry.requireWorkspaceWrite();
        String newRequestId = request == null ? null : request.newRequestId();
        List<Map<String, String>> history = request == null ? List.of() : request.history();
        return ApiResponse.ok(assistantChatTurnOrchestrator.continueTurn(
            SecurityUtils.currentUserId(authentication), sessionId, requestId, newRequestId, history));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/sessions")
    public ApiResponse<AssistantSessionDetail> createSession(@Valid @RequestBody AssistantSessionSaveRequest request,
                                                             Authentication authentication) {
        assistantFeatureRegistry.requireWorkspaceWrite();
        return ApiResponse.ok(assistantSessionService.createSession(SecurityUtils.currentUserId(authentication), request));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/sessions/{sessionId}/quiz-drafts")
    public ApiResponse<AssistantQuizDraftService.DraftResult> generateQuizDraft(
            @PathVariable Long sessionId,
            @Valid @RequestBody AssistantQuizDraftRequest request,
            Authentication authentication) {
        requireAiEnabled();
        Long userId = SecurityUtils.currentUserId(authentication);
        validateCourseAccess(userId, request.courseId());
        assistantFeatureRegistry.requireWorkspaceWrite();
        if (assistantQuizDraftService == null) throw new BizException(503, "ASSISTANT_QUIZ_DRAFT_UNAVAILABLE");
        return ApiResponse.ok(assistantQuizDraftService.generate(userId, new AssistantQuizDraftService.Request(
            sessionId, request.courseId(), request.sectionId(), request.requestId(), request.topic(),
            request.count(), request.type(), request.difficulty())));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PutMapping("/assistant/sessions/{sessionId}")
    public ApiResponse<AssistantSessionDetail> updateSession(@PathVariable Long sessionId,
                                                             @Valid @RequestBody AssistantSessionSaveRequest request,
                                                             Authentication authentication) {
        assistantFeatureRegistry.requireWorkspaceWrite();
        return ApiResponse.ok(assistantSessionService.updateSession(SecurityUtils.currentUserId(authentication), sessionId, request));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @DeleteMapping("/assistant/sessions/{sessionId}")
    public ApiResponse<Void> deleteSession(@PathVariable Long sessionId,
                                           @RequestParam(defaultValue = "false") boolean permanent,
                                           Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if (permanent) {
            assistantSessionService.permanentlyDeleteSession(userId, sessionId);
        } else {
            assistantSessionService.softDeleteSession(userId, sessionId);
        }
        return ApiResponse.ok(null);
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/sessions/trash")
    public ApiResponse<List<AssistantSessionSummary>> listTrashedSessions(Authentication authentication) {
        return ApiResponse.ok(assistantSessionService.listTrashedSessions(SecurityUtils.currentUserId(authentication)));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/sessions/{sessionId}/restore")
    public ApiResponse<AssistantSessionSummary> restoreSession(@PathVariable Long sessionId,
                                                               Authentication authentication) {
        return ApiResponse.ok(assistantSessionService.restoreSession(
            SecurityUtils.currentUserId(authentication), sessionId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @DeleteMapping("/assistant/sessions/{sessionId}/permanent")
    public ApiResponse<Void> permanentlyDeleteSession(@PathVariable Long sessionId,
                                                      Authentication authentication) {
        assistantSessionService.permanentlyDeleteSession(SecurityUtils.currentUserId(authentication), sessionId);
        return ApiResponse.ok(null);
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PutMapping("/assistant/sessions/{sessionId}/pinned-refs")
    public ApiResponse<List<AssistantReferenceResolverService.ReferenceItem>> updatePinnedRefs(
            @PathVariable Long sessionId,
            @RequestBody(required = false) List<AssistantReferenceResolverService.ReferenceItem> refs,
            Authentication authentication) {
        assistantFeatureRegistry.requireWorkspaceWrite();
        return ApiResponse.ok(assistantSessionService.updatePinnedRefs(
            SecurityUtils.currentUserId(authentication), sessionId, refs));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/reference-candidates")
    public ApiResponse<AssistantReferenceResolverService.ReferenceCandidatesView> referenceCandidates(
            @RequestParam Long courseId,
            @RequestParam(required = false) String q,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        validateCourseAccess(userId, courseId);
        if (assistantReferenceResolverService == null) {
            return ApiResponse.ok(new AssistantReferenceResolverService.ReferenceCandidatesView(
                List.of(), List.of(), List.of()));
        }
        return ApiResponse.ok(assistantReferenceResolverService.listCandidates(userId, courseId, q));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/sessions/{sessionId}/saved-assets")
    public ApiResponse<AssistantSavedAssetService.SavedAssetView> saveAssistantAsset(
            @PathVariable Long sessionId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @Valid @RequestBody AssistantSavedAssetRequest request,
            Authentication authentication) {
        assistantFeatureRegistry.requireSaveWrite();
        return ApiResponse.ok(assistantSavedAssetService.save(
            SecurityUtils.currentUserId(authentication),
            sessionId,
            idempotencyKey == null ? requestId : idempotencyKey,
            new AssistantSavedAssetService.SaveCommand(
                request.sourceTurnId(), request.kind(), request.title(), request.selectedText())
        ));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/saved-assets")
    public ApiResponse<List<AssistantSavedAssetService.SavedAssetView>> listAssistantAssets(
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) String kind,
            Authentication authentication) {
        assistantFeatureRegistry.requireSaveWrite();
        return ApiResponse.ok(assistantSavedAssetService.list(
            SecurityUtils.currentUserId(authentication), courseId, kind));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @DeleteMapping("/assistant/saved-assets/{assetId}")
    public ApiResponse<Void> softDeleteAssistantAsset(@PathVariable Long assetId, Authentication authentication) {
        assistantFeatureRegistry.requireSaveWrite();
        assistantSavedAssetService.softDelete(SecurityUtils.currentUserId(authentication), assetId);
        return ApiResponse.ok(null);
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/saved-assets/trash")
    public ApiResponse<List<AssistantSavedAssetService.SavedAssetView>> listTrashedAssistantAssets(
            Authentication authentication) {
        assistantFeatureRegistry.requireSaveWrite();
        return ApiResponse.ok(assistantSavedAssetService.listTrash(SecurityUtils.currentUserId(authentication)));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/saved-assets/{assetId}/restore")
    public ApiResponse<AssistantSavedAssetService.SavedAssetView> restoreAssistantAsset(
            @PathVariable Long assetId,
            Authentication authentication) {
        assistantFeatureRegistry.requireSaveWrite();
        return ApiResponse.ok(assistantSavedAssetService.restore(
            SecurityUtils.currentUserId(authentication), assetId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @DeleteMapping("/assistant/saved-assets/{assetId}/permanent")
    public ApiResponse<Void> permanentlyDeleteAssistantAsset(
            @PathVariable Long assetId,
            Authentication authentication) {
        assistantFeatureRegistry.requireSaveWrite();
        assistantSavedAssetService.permanentlyDelete(SecurityUtils.currentUserId(authentication), assetId);
        return ApiResponse.ok(null);
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/memories")
    public ApiResponse<List<AssistantMemoryView>> listMemories(@RequestParam(required = false) Long courseId,
                                                               @RequestParam(required = false) String scopeType,
                                                               @RequestParam(required = false) String status,
                                                               Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        return ApiResponse.ok(assistantMemoryService.listMemories(
            SecurityUtils.currentUserId(authentication), courseId, scopeType, status));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/memories/suggestions")
    public ApiResponse<AssistantMemoryView> suggestMemory(@Valid @RequestBody AssistantMemoryCreateRequest request,
                                                          Authentication authentication) {
        return ApiResponse.ok(assistantMemoryService.createSuggestion(
            SecurityUtils.currentUserId(authentication), request));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/memories/{memoryId}/confirm")
    public ApiResponse<AssistantMemoryView> confirmMemory(@PathVariable Long memoryId,
                                                          Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        return ApiResponse.ok(assistantMemoryService.confirm(SecurityUtils.currentUserId(authentication), memoryId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PutMapping("/assistant/memories/{memoryId}")
    public ApiResponse<AssistantMemoryView> updateMemory(@PathVariable Long memoryId,
                                                         @Valid @RequestBody AssistantMemoryUpdateRequest request,
                                                         Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        return ApiResponse.ok(assistantMemoryService.update(SecurityUtils.currentUserId(authentication), memoryId, request));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PatchMapping("/assistant/memories/{memoryId}/status")
    public ApiResponse<AssistantMemoryView> updateMemoryStatus(@PathVariable Long memoryId,
                                                               @Valid @RequestBody AssistantMemoryStatusRequest request,
                                                               Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        return ApiResponse.ok(assistantMemoryService.updateStatus(SecurityUtils.currentUserId(authentication), memoryId, request));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @DeleteMapping("/assistant/memories/{memoryId}")
    public ApiResponse<Void> deleteMemory(@PathVariable Long memoryId,
                                          Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        assistantMemoryService.delete(SecurityUtils.currentUserId(authentication), memoryId);
        return ApiResponse.ok(null);
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/memories/l1-traces")
    public ApiResponse<List<AssistantMemoryService.L1TraceView>> listL1MemoryTraces(
            @RequestParam(required = false) Long courseId,
            Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        return ApiResponse.ok(assistantMemoryService.listL1Traces(
            SecurityUtils.currentUserId(authentication), courseId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/assistant/memories/synthesize")
    public ApiResponse<AssistantMemoryView> synthesizeCourseMemory(
            @Valid @RequestBody AssistantMemorySynthesizeRequest request,
            Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        return ApiResponse.ok(assistantMemoryService.synthesizeCourseProfile(
            SecurityUtils.currentUserId(authentication), request.courseId()));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assistant/memories/graph")
    public ApiResponse<AssistantMemoryService.MemoryGraphView> getMemoryGraph(
            @RequestParam(required = false) Long courseId,
            Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        return ApiResponse.ok(assistantMemoryService.getMemoryGraph(
            SecurityUtils.currentUserId(authentication), courseId));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @DeleteMapping("/assistant/memories")
    public ApiResponse<Map<String, Integer>> clearMemories(@RequestParam(required = false) Long courseId,
                                                           @RequestParam(required = false) String scopeType,
                                                           Authentication authentication) {
        assistantFeatureRegistry.requireMemoryWrite();
        int deleted = assistantMemoryService.clear(
            SecurityUtils.currentUserId(authentication),
            new AssistantMemoryClearRequest(courseId, scopeType)
        );
        return ApiResponse.ok(Map.of("deleted", deleted));
    }

    /**
     * Generate quiz items via AI (teacher/admin only).
     * 支持难度分级和自动验证。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/quiz/generate")
    public ApiResponse<QuizGenerateResponse> generate(@Valid @RequestBody QuizGenerateRequest request,
                                                      Authentication authentication) {
        requireAiEnabled();
        validateTeacherSectionOwnership(request.sectionId(), authentication);
        List<String> types = request.types() == null ? List.of() : request.types();
        String difficulty = request.difficulty() == null ? "medium" : request.difficulty();
        boolean autoValidate = request.autoValidate() == null || request.autoValidate();
        boolean includeFigures = Boolean.TRUE.equals(request.includeFigures());

        QuizGenerateResponse response = aiService.generateQuizEnhanced(
            request.sectionId(),
            types,
            request.count(),
            difficulty,
            autoValidate,
            includeFigures
        );
        innovationMetricService.recordSectionEvent(null, request.sectionId(), "quiz_generation", "generate");
        return ApiResponse.ok(response);
    }

    /**
     * Mimic Mode: 上传试卷PDF，生成相同风格的模拟题。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/quiz/mimic")
    public ApiResponse<QuizGenerateResponse> mimicExam(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "5") int count,
            @RequestParam(required = false) Long courseId,
            Authentication authentication) {
        requireAiEnabled();
        if (courseId != null) {
            validateTeacherCourseOwnership(courseId, authentication);
        }
        QuizGenerateResponse response = aiService.mimicExamQuestions(file, count, courseId);
        innovationMetricService.recordCourseEvent(null, courseId, "quiz_generation", "mimic");
        return ApiResponse.ok(response);
    }

    private void validateTeacherSectionOwnership(Long sectionId, Authentication authentication) {
        if (sectionId == null || authentication == null || SecurityUtils.isAdmin(authentication)) {
            return;
        }
        if (sectionMapper == null) {
            return;
        }
        com.example.learning.modules.course.entity.Section section = sectionMapper.selectById(sectionId);
        if (section == null) {
            throw new BizException(404, "章节不存在");
        }
        validateTeacherCourseOwnership(section.getCourseId(), authentication);
    }

    private void validateTeacherCourseOwnership(Long courseId, Authentication authentication) {
        if (courseId == null || authentication == null || SecurityUtils.isAdmin(authentication)) {
            return;
        }
        Long operatorId = SecurityUtils.currentUserId(authentication);
        com.example.learning.modules.course.entity.Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        if (!java.util.Objects.equals(course.getTeacherId(), operatorId)) {
            throw new BizException(403, "无权使用他人课程知识库出题");
        }
    }

    /**
     * 验证单道题目的答案正确性。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/quiz/validate")
    public ApiResponse<QuizValidateResponse> validateQuestion(@Valid @RequestBody QuizValidateRequest question) {
        requireAiEnabled();
        return ApiResponse.ok(aiService.validateQuizQuestion(question));
    }

    private void requireAiEnabled() {
        if (adminSettingsService != null) adminSettingsService.requireAiEnabled();
    }

    public record AssistantChatRequest(@NotNull Long courseId,
                                       @NotBlank String message,
                                       List<Map<String, String>> history,
                                       Long sessionId,
                                       @Size(max = 128) String turnId,
                                       AssistantReferenceResolverService.ReadingContext readingContext,
                                       List<AssistantReferenceResolverService.ReferenceItem> references) {
        public AssistantChatRequest(Long courseId,
                                    String message,
                                    List<Map<String, String>> history) {
            this(courseId, message, history, null, null, null, null);
        }

        public AssistantChatRequest(Long courseId,
                                    String message,
                                    List<Map<String, String>> history,
                                    Long sessionId,
                                    String turnId) {
            this(courseId, message, history, sessionId, turnId, null, null);
        }
    }

    public record AssistantChatResponse(
            String answer,
            List<RagSource> sources,
            List<EvidenceItem> evidence,
            List<AssistantMemoryView> memorySuggestions,
            String finishReason,
            Boolean truncated
    ) {
        public AssistantChatResponse(String answer,
                                     List<RagSource> sources,
                                     List<EvidenceItem> evidence) {
            this(answer, sources, evidence, List.of(), null, false);
        }

        public AssistantChatResponse(String answer,
                                     List<RagSource> sources,
                                     List<EvidenceItem> evidence,
                                     List<AssistantMemoryView> memorySuggestions) {
            this(answer, sources, evidence, memorySuggestions, null, false);
        }
    }

    public record AssistantContinueRequest(
            @Size(max = 128) String newRequestId,
            List<Map<String, String>> history
    ) {}

    public record AssistantMemorySynthesizeRequest(
            @NotNull Long courseId
    ) {}

    public record AssistantQuizDraftRequest(@NotNull Long courseId,
                                            Long sectionId,
                                            @NotBlank @Size(max = 128) String requestId,
                                            @NotBlank @Size(max = 500) String topic,
                                            @Min(1) @Max(5) Integer count,
                                            String type,
                                            String difficulty) {}

    public record AssistantSessionSaveRequest(
            Long courseId,
            @Size(max = 120) String title,
            List<AssistantSessionMessagePayload> messages
    ) {}

    public record AssistantSessionSummary(
            Long id,
            Long courseId,
            String title,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            Integer messageCount,
            LocalDateTime deletedAt
    ) {
        public AssistantSessionSummary(Long id, Long courseId, String title,
                                       LocalDateTime createdAt, LocalDateTime updatedAt, Integer messageCount) {
            this(id, courseId, title, createdAt, updatedAt, messageCount, null);
        }
    }

    public record AssistantSessionDetail(
            Long id,
            Long courseId,
            String title,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<AssistantSessionMessagePayload> messages,
            List<AssistantReferenceResolverService.ReferenceItem> pinnedRefs
    ) {
        public AssistantSessionDetail(Long id, Long courseId, String title,
                                      LocalDateTime createdAt, LocalDateTime updatedAt,
                                      List<AssistantSessionMessagePayload> messages) {
            this(id, courseId, title, createdAt, updatedAt, messages, List.of());
        }
    }

    public record AssistantSessionMessagePayload(
            @NotBlank String role,
            @NotBlank String content,
            LocalDateTime timestamp,
            List<EvidenceItem> evidence,
            Long turnId
    ) {
        public AssistantSessionMessagePayload(String role, String content, LocalDateTime timestamp,
                                              List<EvidenceItem> evidence) {
            this(role, content, timestamp, evidence, null);
        }
    }

    public record AssistantMemoryCreateRequest(
            String scopeType,
            Long courseId,
            @NotBlank @Size(max = 1000) String content,
            Long sourceSessionId,
            Long sourceMessageId,
            String sourceTurnId,
            Boolean refusal
    ) {}

    public record AssistantMemoryUpdateRequest(
            String scopeType,
            Long courseId,
            @Size(max = 1000) String content,
            String status
    ) {}

    public record AssistantMemoryStatusRequest(
            @NotBlank String status
    ) {}

    public record AssistantSavedAssetRequest(
            @NotNull Long sourceTurnId,
            @NotBlank String kind,
            @Size(max = 120) String title,
            @Size(max = 24000) String selectedText
    ) {}

    public record AssistantMemoryClearRequest(
            Long courseId,
            String scopeType
    ) {}

    public record AssistantMemoryView(
            Long id,
            Long courseId,
            String scopeType,
            String status,
            String content,
            Long sourceSessionId,
            Long sourceMessageId,
            String sourceTurnId,
            Integer useCount,
            LocalDateTime lastUsedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt,
            String memoryLayer,
            String sourceType,
            Long sourceRefId,
            List<Map<String, Object>> evidenceIds,
            Double confidence
    ) {
        public AssistantMemoryView(Long id,
                                   Long courseId,
                                   String scopeType,
                                   String status,
                                   String content,
                                   Long sourceSessionId,
                                   Long sourceMessageId,
                                   String sourceTurnId,
                                   Integer useCount,
                                   LocalDateTime lastUsedAt,
                                   LocalDateTime createdAt,
                                   LocalDateTime updatedAt,
                                   LocalDateTime deletedAt) {
            this(id, courseId, scopeType, status, content, sourceSessionId, sourceMessageId, sourceTurnId,
                useCount, lastUsedAt, createdAt, updatedAt, deletedAt, "L2", null, null, List.of(), 0.85d);
        }
    }

    public record RagSource(
            String source,
            String content,
            Long courseId
    ) {}

    public record QuizGenerateRequest(@NotNull Long sectionId,
                                      List<String> types,
                                      @Min(1) @Max(20) int count,
                                      String difficulty,
                                      Boolean autoValidate,
                                      Boolean includeFigures) {
        public QuizGenerateRequest(Long sectionId,
                                   List<String> types,
                                   int count,
                                   String difficulty,
                                   Boolean autoValidate) {
            this(sectionId, types, count, difficulty, autoValidate, false);
        }
    }

    public record QuizGenerateResponse(
            List<Map<String, Object>> questions,
            int requested,
            int generated,
            int validated,
            double passRate,
            long durationMs,
            boolean mock,
            List<EvidenceItem> evidence
    ) {}

    /**
     * 单题验证请求。
     */
    public record QuizValidateRequest(
        @NotBlank String stem,
        String type,
        List<String> options,
        @NotBlank String answer
    ) {
    }

    /**
     * 单题验证结果。
     */
    public record QuizValidateResponse(
        boolean valid,
        String message,
        List<String> errors
    ) {
    }
}
