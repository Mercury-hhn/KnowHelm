package com.example.learning.ai.controller;

import com.example.learning.ai.AiController;
import com.example.learning.ai.AiModelInvoker;
import com.example.learning.ai.AiService;
import com.example.learning.ai.AssistantFeatureRegistry;
import com.example.learning.ai.EvidenceChainService;
import com.example.learning.ai.EvidenceItem;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.service.LearnService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.util.CollectionUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ai/assistant")
public class GroundedAnswerController {

    public static final int GROUNDED_ANSWER_CONTRACT_ERROR_CODE = 422;
    public static final String UNSUPPORTED_INPUT_ERROR = "UNSUPPORTED_GROUNDED_INPUT";
    public static final String INSUFFICIENT_EVIDENCE_ERROR = "INSUFFICIENT_EVIDENCE";

    private final AiService aiService;
    private final LearnService learnService;
    private final AiModelInvoker invoker;
    private final CourseMapper courseMapper;
    private final InnovationMetricService innovationMetricService;
    private final AssistantFeatureRegistry assistantFeatureRegistry;
    private final ObjectProvider<EvidenceChainService> evidenceChainServiceProvider;
    private final AdminSettingsService adminSettingsService;

    public GroundedAnswerController(AiService aiService,
                                    LearnService learnService,
                                    AiModelInvoker invoker,
                                    CourseMapper courseMapper,
                                    InnovationMetricService innovationMetricService,
                                    AssistantFeatureRegistry assistantFeatureRegistry,
                                    ObjectProvider<EvidenceChainService> evidenceChainServiceProvider,
                                    AdminSettingsService adminSettingsService) {
        this.aiService = aiService;
        this.learnService = learnService;
        this.invoker = invoker;
        this.courseMapper = courseMapper;
        this.innovationMetricService = innovationMetricService;
        this.assistantFeatureRegistry = assistantFeatureRegistry;
        this.evidenceChainServiceProvider = evidenceChainServiceProvider;
        this.adminSettingsService = adminSettingsService;
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/grounded-answer")
    public ApiResponse<?> answer(@Valid @RequestBody GroundedAnswerRequest request,
                                 Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if (request.sessionId() != null) {
            assistantFeatureRegistry.requireWorkspaceWrite();
        }
        List<String> unsupportedFields = request.unsupportedFields();
        if (!unsupportedFields.isEmpty()) {
            return contractError(
                UNSUPPORTED_INPUT_ERROR,
                "save/refs/attachments are not supported until grounded asset resolvers are implemented",
                unsupportedFields
            );
        }
        validateCourseAccess(userId, request.courseId());
        adminSettingsService.requireAiEnabled();
        List<EvidenceItem> strongEvidence = collectStrongEvidence(userId, request);
        if (strongEvidence.isEmpty()) {
            return insufficientEvidenceError();
        }
        AiController.AssistantChatResponse response = aiService.groundedAssistantChatWithEvidence(
            userId,
            request.courseId(),
            request.message(),
            strongEvidence,
            request.history()
        );
        AiController.AssistantChatResponse groundedResponse = new AiController.AssistantChatResponse(
            response.answer(),
            response.sources() == null ? List.of() : response.sources(),
            strongEvidence,
            List.of()
        );
        innovationMetricService.recordCourseEvent(userId, request.courseId(), "assistant", "grounded_answer");
        return ApiResponse.ok(groundedResponse);
    }

    private ApiResponse<GroundedAnswerError> insufficientEvidenceError() {
        return contractError(
            INSUFFICIENT_EVIDENCE_ERROR,
            "Grounded answer requires at least one precise evidence item",
            List.of("evidence")
        );
    }

    private ApiResponse<GroundedAnswerError> contractError(String errorCode,
                                                           String message,
                                                           List<String> fields) {
        return new ApiResponse<>(
            GROUNDED_ANSWER_CONTRACT_ERROR_CODE,
            errorCode,
            new GroundedAnswerError(errorCode, message, fields)
        );
    }

    private List<EvidenceItem> collectStrongEvidence(Long userId, GroundedAnswerRequest request) {
        EvidenceChainService evidenceChainService = evidenceChainServiceProvider.getIfAvailable();
        if (evidenceChainService == null) {
            return List.of();
        }
        List<EvidenceItem> evidence = evidenceChainService.collectCourseEvidence(
            request.courseId(),
            userId,
            request.message()
        );
        if (CollectionUtils.isEmpty(evidence)) {
            return List.of();
        }
        return evidence.stream()
            .filter(this::isStrongEvidence)
            .toList();
    }

    private boolean isStrongEvidence(EvidenceItem item) {
        if (item == null || Boolean.FALSE.equals(item.valid())) {
            return false;
        }
        return Boolean.TRUE.equals(item.valid())
            || "rag_chunk".equals(item.type())
            || "knowledge_entity".equals(item.type());
    }

    private void validateCourseAccess(Long userId, Long courseId) {
        if (courseMapper.selectById(courseId) == null) {
            throw new BizException(404, "课程不存在");
        }
        if (!learnService.enrolled(userId, courseId)) {
            throw new BizException(403, "未报名该课程");
        }
    }

    public record GroundedAnswerRequest(
        @NotNull Long courseId,
        @NotBlank String message,
        Long sessionId,
        List<Map<String, Object>> refs,
        List<Map<String, Object>> attachments,
        List<Map<String, String>> history,
        Boolean save
    ) {
        public boolean saveEnabled() {
            return Boolean.TRUE.equals(save);
        }

        public List<String> unsupportedFields() {
            java.util.ArrayList<String> fields = new java.util.ArrayList<>();
            if (saveEnabled()) {
                fields.add("save");
            }
            if (!CollectionUtils.isEmpty(refs)) {
                fields.add("refs");
            }
            if (!CollectionUtils.isEmpty(attachments)) {
                fields.add("attachments");
            }
            return List.copyOf(fields);
        }
    }
}
