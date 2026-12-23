package com.example.learning.modules.learn.controller;
import lombok.Data;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.model.StudySessionFinishRequest;
import com.example.learning.modules.learn.model.StudySessionHeartbeatRequest;
import com.example.learning.modules.learn.model.StudySessionPauseRequest;
import com.example.learning.modules.learn.model.StudySessionResumeRequest;
import com.example.learning.modules.learn.model.StudySessionStartRequest;
import com.example.learning.modules.learn.model.StudySessionFinishView;
import com.example.learning.modules.learn.model.StudySessionHeartbeatView;
import com.example.learning.modules.learn.model.StudySessionPauseView;
import com.example.learning.modules.learn.model.StudySessionResumeView;
import com.example.learning.modules.learn.model.StudySessionStartView;
import com.example.learning.modules.learn.service.StudySessionService;
import com.example.learning.common.util.SecurityUtils;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/**
 * 学习会话采集接口。
 */
@RestController
@RequestMapping("/api/study-sessions")
public class StudySessionController {

    private final StudySessionService studySessionService;

    public StudySessionController(StudySessionService studySessionService) {
        this.studySessionService = studySessionService;
    }

    @PostMapping
    public ApiResponse<StudySessionStartView> start(@RequestBody StudySessionStartRequest request,
                                                    Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        StudySession session = studySessionService.startSession(
            userId,
            request.getCourseId(),
            request.getSectionId(),
            request.getResourceId(),
            request.getSource(),
            request.getStartAt()
        );
        return ApiResponse.ok(new StudySessionStartView(session.getId(), session.getStatus(), session.getStartAt()));
    }

    @PutMapping("/{sessionId}/heartbeat")
    public ApiResponse<StudySessionHeartbeatView> heartbeat(@PathVariable Long sessionId,
                                                            @RequestBody(required = false) StudySessionHeartbeatRequest request,
                                                            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        LocalDateTime heartbeatAt = request != null ? request.getHeartbeatAt() : null;
        StudySession session = studySessionService.heartbeat(userId, sessionId, heartbeatAt);
        return ApiResponse.ok(new StudySessionHeartbeatView(session.getId(), session.getStatus(), session.getEndAt()));
    }

    @PutMapping("/{sessionId}/pause")
    public ApiResponse<StudySessionPauseView> pause(@PathVariable Long sessionId,
                                                    @RequestBody(required = false) StudySessionPauseRequest request,
                                                    Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        LocalDateTime pauseAt = request != null ? request.getPauseAt() : null;
        StudySession session = studySessionService.pauseSession(userId, sessionId, pauseAt);
        return ApiResponse.ok(new StudySessionPauseView(session.getId(), session.getStatus(), session.getEndAt(), session.getDurationSeconds()));
    }

    @PutMapping("/{sessionId}/resume")
    public ApiResponse<StudySessionResumeView> resume(@PathVariable Long sessionId,
                                                      @RequestBody(required = false) StudySessionResumeRequest request,
                                                      Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        LocalDateTime resumeAt = request != null ? request.getResumeAt() : null;
        StudySession session = studySessionService.resumeSession(userId, sessionId, resumeAt);
        return ApiResponse.ok(new StudySessionResumeView(session.getId(), session.getStatus(), session.getStartAt(), session.getEndAt()));
    }

    @PutMapping("/{sessionId}/finish")
    public ApiResponse<StudySessionFinishView> finish(@PathVariable Long sessionId,
                                                      @RequestBody StudySessionFinishRequest request,
                                                      Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        StudySessionStatus status = parseStatus(request.getStatus());
        StudySession session = studySessionService.finishSession(userId, sessionId, request.getEndAt(), status);
        return ApiResponse.ok(new StudySessionFinishView(session.getId(), session.getStatus(), session.getEndAt(), session.getDurationSeconds()));
    }


    private StudySessionStatus parseStatus(String value) {
        if (value == null || value.isBlank()) {
            return StudySessionStatus.COMPLETED;
        }
        try {
            return StudySessionStatus.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BizException(400, "不支持的学习会话结束状态");
        }
    }
}
