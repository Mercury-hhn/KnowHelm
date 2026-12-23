package com.example.learning.modules.learn.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.model.WrongQuestionAddRequest;
import com.example.learning.modules.learn.model.WrongQuestionExplainView;
import com.example.learning.modules.learn.model.WrongQuestionMasteredUpdateRequest;
import com.example.learning.modules.learn.model.WrongQuestionStatsView;
import com.example.learning.modules.learn.service.WrongQuestionService;
import com.example.learning.common.util.SecurityUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 错题本控制器
 */
@RestController
@PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
@RequestMapping("/api/learn/wrong-questions")
public class WrongQuestionController {

    private final WrongQuestionService wrongQuestionService;

    public WrongQuestionController(WrongQuestionService wrongQuestionService) {
        this.wrongQuestionService = wrongQuestionService;
    }


    /**
     * 获取错题列表
     */
    @GetMapping
    public ApiResponse<List<WrongQuestion>> list(
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) Boolean mastered,
            Authentication authentication) {
        return ApiResponse.ok(wrongQuestionService.listByUser(
            SecurityUtils.currentUserId(authentication), courseId, mastered));
    }

    /**
     * 获取复习模式题目
     */
    @GetMapping("/review")
    public ApiResponse<List<WrongQuestion>> getReviewQuestions(
            @RequestParam(defaultValue = "10") int count,
            Authentication authentication) {
        return ApiResponse.ok(wrongQuestionService.getReviewQuestions(
            SecurityUtils.currentUserId(authentication), count));
    }

    /**
     * 添加错题
     */
    @PostMapping
    public ApiResponse<WrongQuestion> add(
            @RequestBody WrongQuestionAddRequest body,
            Authentication authentication) {
        WrongQuestion wq = wrongQuestionService.addWrongQuestion(
            SecurityUtils.currentUserId(authentication),
            body.getCourseId(),
            body.getAssignmentId(),
            body.getQuestionContent(),
            body.getCorrectAnswer(),
            body.getUserAnswer()
        );
        return ApiResponse.ok(wq);
    }

    /**
     * 更新掌握状态
     */
    @PutMapping("/{id}")
    public ApiResponse<Void> updateMastered(
            @PathVariable Long id,
            @RequestBody WrongQuestionMasteredUpdateRequest body,
            Authentication authentication) {
        Boolean mastered = body.getMastered() == null ? Boolean.TRUE : body.getMastered();
        wrongQuestionService.updateMastered(SecurityUtils.currentUserId(authentication), id, mastered);
        return ApiResponse.ok(null);
    }

    /**
     * 删除错题
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(
            @PathVariable Long id,
            Authentication authentication) {
        wrongQuestionService.delete(SecurityUtils.currentUserId(authentication), id);
        return ApiResponse.ok(null);
    }

    /**
     * AI 解析错题
     */
    @PostMapping("/{id}/explain")
    public ApiResponse<WrongQuestionExplainView> explain(
            @PathVariable Long id,
            Authentication authentication) {
        return ApiResponse.ok(wrongQuestionService.explainQuestion(SecurityUtils.currentUserId(authentication), id));
    }

    /**
     * AI 出相似题
     */
    @PostMapping("/{id}/generate-similar")
    public ApiResponse<java.util.Map<String, String>> generateSimilar(
            @PathVariable Long id,
            Authentication authentication) {
        return ApiResponse.ok(wrongQuestionService.generateSimilarQuestion(
            SecurityUtils.currentUserId(authentication), id));
    }

    /**
     * 获取错题统计
     */
    @GetMapping("/stats")
    public ApiResponse<WrongQuestionStatsView> stats(Authentication authentication) {
        return ApiResponse.ok(wrongQuestionService.getStats(SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 导出 Anki 标准 UTF-8 BOM CSV（含公式注入防护与 RFC-4180 转义）。
     */
    @GetMapping(value = "/export/anki", produces = "text/csv; charset=UTF-8")
    public ResponseEntity<byte[]> exportAnkiCsv(
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) Boolean mastered,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        List<WrongQuestion> items = wrongQuestionService.listByUser(userId, courseId, mastered);
        String csv = buildAnkiCsv(items);
        byte[] bom = new byte[] { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF };
        byte[] body = csv.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, out, 0, bom.length);
        System.arraycopy(body, 0, out, bom.length, body.length);
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"wrong-questions-anki.csv\"")
            .header("X-Content-Type-Options", "nosniff")
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .body(out);
    }

    static String buildAnkiCsv(List<WrongQuestion> items) {
        StringBuilder sb = new StringBuilder("Front,Back,Tags\r\n");
        if (items != null) {
            for (WrongQuestion q : items) {
                String front = sanitizeText(q.getQuestionContent(), "");
                StringBuilder back = new StringBuilder();
                back.append("【正确答案】").append(sanitizeText(q.getCorrectAnswer(), "未标注"));
                if (StringUtils.hasText(q.getUserAnswer())) {
                    back.append("\n【我的作答】").append(q.getUserAnswer().trim());
                }
                if (StringUtils.hasText(q.getExplanation())) {
                    back.append("\n【解析】").append(q.getExplanation().trim());
                }
                String tags = "zhixing"
                    + (q.getCourseId() != null ? " course_" + q.getCourseId() : "")
                    + (Boolean.TRUE.equals(q.getMastered()) ? " mastered" : " unmastered");
                sb.append(csvCell(front)).append(',')
                    .append(csvCell(back.toString())).append(',')
                    .append(csvCell(tags)).append("\r\n");
            }
        }
        return sb.toString();
    }

    static String csvCell(String raw) {
        String value = raw == null ? "" : raw;
        String trimmedStart = value.stripLeading();
        if (!trimmedStart.isEmpty()) {
            char first = trimmedStart.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                value = "'" + value;
            }
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String sanitizeText(String text, String fallback) {
        return StringUtils.hasText(text) ? text.trim() : fallback;
    }
}
