package com.example.learning.modules.quiz;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.entity.QuizAttempt;
import com.example.learning.modules.quiz.entity.QuizQuestion;
import com.example.learning.common.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/quizzes")
@RequiredArgsConstructor
public class QuizController {

    private final QuizService quizService;

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping
    public ApiResponse<Quiz> create(@RequestBody Map<String, Object> body, Authentication auth) {
        return ApiResponse.ok(quizService.create(SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth), body));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/{id}/questions")
    public ApiResponse<List<QuizQuestion>> addQuestions(
            @PathVariable Long id,
            @RequestBody List<Map<String, Object>> questions,
            Authentication auth) {
        return ApiResponse.ok(quizService.addQuestions(SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth), id, questions));
    }

    public record DraftCreateRequest(Map<String, Object> quiz, List<Map<String, Object>> questions) {}

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/drafts")
    public ApiResponse<Quiz> createDraft(@RequestBody DraftCreateRequest body, Authentication auth) {
        if (body == null) throw new BizException(400, "草稿内容不能为空");
        return ApiResponse.ok(quizService.createDraft(SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth),
            body.quiz(), body.questions()));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/{id}/publish")
    public ApiResponse<Quiz> publish(@PathVariable Long id, Authentication auth) {
        return ApiResponse.ok(quizService.publish(SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth), id));
    }

    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getDetail(@PathVariable Long id, Authentication auth) {
        return ApiResponse.ok(quizService.getQuizWithQuestions(id, SecurityUtils.currentUserId(auth), SecurityUtils.currentRole(auth), SecurityUtils.isAdmin(auth)));
    }

    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @GetMapping("/course/{courseId}")
    public ApiResponse<List<Map<String, Object>>> listByCourse(@PathVariable Long courseId, Authentication auth) {
        return ApiResponse.ok(quizService.listByCourse(courseId, SecurityUtils.currentUserId(auth), SecurityUtils.currentRole(auth), SecurityUtils.isAdmin(auth)));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/{id}/attempt")
    public org.springframework.http.ResponseEntity<ApiResponse<QuizAttempt>> myAttempt(
            @PathVariable Long id, Authentication auth) {
        return org.springframework.http.ResponseEntity.ok()
            .cacheControl(org.springframework.http.CacheControl.noStore().cachePrivate())
            .body(ApiResponse.ok(quizService.getMyAttempt(SecurityUtils.currentUserId(auth), id)));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/{id}/start")
    public ApiResponse<QuizAttempt> start(@PathVariable Long id, Authentication auth) {
        return ApiResponse.ok(quizService.startAttempt(SecurityUtils.currentUserId(auth), id));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PutMapping("/{id}/submit")
    public ApiResponse<QuizAttempt> submit(
            @PathVariable Long id,
            @RequestBody Map<String, Object> answers,
            Authentication auth) {
        return ApiResponse.ok(quizService.submit(SecurityUtils.currentUserId(auth), id, answers));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/{id}/results")
    public ApiResponse<List<Map<String, Object>>> results(@PathVariable Long id, Authentication auth) {
        return ApiResponse.ok(quizService.getResults(SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth), id));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/attempts/{attemptId}/grade")
    public ApiResponse<QuizAttempt> gradeAttempt(
            @PathVariable Long attemptId,
            @RequestBody Map<String, Object> body,
            Authentication auth) {
        Integer score = exactScore(body.get("score"));
        Object rawFeedback = body.get("feedback");
        if (rawFeedback != null && !(rawFeedback instanceof String)) {
            throw new BizException(400, "批阅反馈必须是文字");
        }
        String feedback = (String) rawFeedback;
        if (feedback != null && feedback.length() > 1000) {
            throw new BizException(400, "批阅反馈不能超过1000字符");
        }
        Map<Long, Integer> questionScores = null;
        if (body.get("questionScores") != null && !(body.get("questionScores") instanceof Map<?, ?>)) {
            throw new BizException(400, "逐题分数必须是题目ID到整数得分的对象");
        }
        if (body.get("questionScores") instanceof Map<?, ?> raw) {
            questionScores = new java.util.LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : raw.entrySet()) {
                try {
                    String key = String.valueOf(entry.getKey());
                    Long questionId = Long.valueOf(key);
                    if (questionId <= 0 || !key.equals(questionId.toString())) throw new NumberFormatException();
                    questionScores.put(questionId, exactScore(entry.getValue()));
                } catch (RuntimeException ex) {
                    throw new BizException(400, "逐题分数格式不正确");
                }
            }
        }
        return ApiResponse.ok(quizService.gradeAttempt(
            SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth), attemptId, score, feedback, questionScores));
    }

    private static Integer exactScore(Object value) {
        if (!(value instanceof Number number)) throw new BizException(400, "分数必须是非负整数");
        try {
            int score = new java.math.BigDecimal(number.toString()).intValueExact();
            if (score < 0) throw new ArithmeticException();
            return score;
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new BizException(400, "分数必须是有效范围内的非负整数");
        }
    }
}
