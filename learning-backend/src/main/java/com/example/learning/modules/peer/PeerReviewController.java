package com.example.learning.modules.peer;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.peer.entity.PeerReviewResult;
import com.example.learning.modules.peer.entity.PeerReviewTask;
import com.example.learning.modules.peer.model.PeerReviewTaskView;
import com.example.learning.modules.peer.model.PeerReviewTaskStateView;
import com.example.learning.common.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PeerReviewController {

    private final PeerReviewService peerReviewService;

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/assignments/{id}/peer-review/task")
    public ApiResponse<PeerReviewTaskStateView> task(@PathVariable Long id, Authentication auth, jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
        return ApiResponse.ok(peerReviewService.getTaskState(
            SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth), id));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/assignments/{id}/peer-review/setup")
    public ApiResponse<PeerReviewTask> setup(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            Authentication auth) {
        int peerCount = body.containsKey("peerCount") ? exactPositiveInt(body.get("peerCount"), "互评人数") : 2;
        String rubric = body.get("rubric") == null ? null : body.get("rubric").toString();
        int maxScore = body.containsKey("maxScore") ? exactPositiveInt(body.get("maxScore"), "满分") : 100;
        return ApiResponse.ok(peerReviewService.setup(
            SecurityUtils.currentUserId(auth),
            SecurityUtils.isAdmin(auth),
            id,
            peerCount,
            rubric,
            maxScore));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/assignments/{id}/peer-review/close")
    public ApiResponse<PeerReviewTask> close(@PathVariable Long id, Authentication auth) {
        return ApiResponse.ok(peerReviewService.close(
            SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth), id));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/assignments/{id}/peer-review/apply-scores")
    public ApiResponse<Map<String, Object>> applyScores(@PathVariable Long id, Authentication auth) {
        return ApiResponse.ok(peerReviewService.applyScoresToSubmissions(
            SecurityUtils.currentUserId(auth), SecurityUtils.isAdmin(auth), id));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assignments/{id}/peer-review/my-tasks")
    public ApiResponse<List<PeerReviewTaskView>> myTasks(@PathVariable Long id, Authentication auth) {
        return ApiResponse.ok(peerReviewService.myTasks(SecurityUtils.currentUserId(auth), id));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/peer-review/my-tasks")
    public ApiResponse<List<PeerReviewTaskView>> myAllTasks(Authentication auth) {
        return ApiResponse.ok(peerReviewService.myAllTasks(SecurityUtils.currentUserId(auth)));
    }

    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/peer-review/{taskId}/submit")
    public ApiResponse<PeerReviewResult> submit(
            @PathVariable Long taskId,
            @RequestBody Map<String, Object> body,
            Authentication auth) {
        Long submissionId = exactPositiveLong(body.get("submissionId"), "提交 ID");
        int score = exactNonNegativeInt(body.get("score"), "分数");
        Object rawComment = body.get("comment");
        if (rawComment != null && !(rawComment instanceof String)) {
            throw new BizException(400, "互评评语必须是文本");
        }
        String comment = (String) rawComment;
        if (comment != null && comment.length() > 1000) {
            throw new BizException(400, "互评评语不能超过1000字符");
        }
        return ApiResponse.ok(peerReviewService.submitReview(SecurityUtils.currentUserId(auth), taskId, submissionId, score, comment));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/assignments/{id}/peer-review/report")
    public ApiResponse<List<Map<String, Object>>> report(@PathVariable Long id, Authentication auth) {
        return ApiResponse.ok(peerReviewService.getReport(
            SecurityUtils.currentUserId(auth),
            SecurityUtils.isAdmin(auth),
            id));
    }

    private static int exactPositiveInt(Object value, String fieldName) {
        int parsed = exactNonNegativeInt(value, fieldName);
        if (parsed <= 0) {
            throw new BizException(400, fieldName + "必须是正整数");
        }
        return parsed;
    }

    private static int exactNonNegativeInt(Object value, String fieldName) {
        if (!(value instanceof Number number) || hasDecimalToken(number)) {
            throw new BizException(400, fieldName + "必须是整数");
        }
        try {
            int parsed = new BigDecimal(number.toString()).intValueExact();
            if (parsed < 0) throw new ArithmeticException();
            return parsed;
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new BizException(400, fieldName + "必须是有效范围内的整数");
        }
    }

    private static long exactPositiveLong(Object value, String fieldName) {
        if (!(value instanceof Number number) || hasDecimalToken(number)) {
            throw new BizException(400, fieldName + "必须是整数");
        }
        try {
            long parsed = new BigDecimal(number.toString()).longValueExact();
            if (parsed <= 0) throw new ArithmeticException();
            return parsed;
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new BizException(400, fieldName + "必须是有效范围内的整数");
        }
    }

    private static boolean hasDecimalToken(Number number) {
        if (number instanceof Float || number instanceof Double) {
            return true;
        }
        if (number instanceof BigDecimal decimal) {
            return decimal.scale() > 0;
        }
        return false;
    }
}
