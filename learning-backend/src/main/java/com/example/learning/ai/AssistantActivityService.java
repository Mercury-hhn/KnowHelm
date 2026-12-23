package com.example.learning.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class AssistantActivityService {

    private final AssistantTurnMapper turnMapper;
    private final AssistantActivityMapper activityMapper;

    public AssistantActivityService(AssistantTurnMapper turnMapper,
                                    AssistantActivityMapper activityMapper) {
        this.turnMapper = turnMapper;
        this.activityMapper = activityMapper;
    }

    @Transactional
    public ActivityView start(Long turnId, String type, String summary) {
        return create(turnId, type, "RUNNING", summary, null, null, null, true);
    }

    @Transactional
    public ActivityView record(Long turnId, String type, String summary,
                               Long durationMs, Integer sourceCount, String failureCode) {
        return create(turnId, type, "COMPLETED", summary, durationMs, sourceCount, failureCode, false);
    }

    @Transactional
    public ActivityView finish(ActivityView activity,
                               String status,
                               Long durationMs,
                               Integer sourceCount,
                               String failureCode) {
        if (activity == null || activity.id() == null) {
            return activity;
        }
        LocalDateTime now = LocalDateTime.now();
        Long measuredDurationMs = normalizeDuration(durationMs, activity.createdAt(), now);
        activityMapper.finishIfRunning(
            activity.id(), normalizeStatus(status), measuredDurationMs, sourceCount, failureCode, now);
        return new ActivityView(
            activity.id(), activity.turnId(), activity.sequence(), activity.attempt(),
            activity.type(), normalizeStatus(status), activity.summary(), measuredDurationMs,
            sourceCount, failureCode, activity.createdAt(), now);
    }

    @Transactional
    public ActivityView stopRunningAndRecord(Long turnId, String summary) {
        requireTurn(turnId);
        LocalDateTime now = LocalDateTime.now();
        activityMapper.stopRunning(turnId, now);
        return create(turnId, "STOP", "COMPLETED", summary, null, null, null, false);
    }

    public List<ActivityView> list(Long turnId) {
        requireTurn(turnId);
        return activityMapper.selectList(new LambdaQueryWrapper<AssistantActivity>()
                .eq(AssistantActivity::getTurnId, turnId)
                .orderByAsc(AssistantActivity::getSequence)
                .orderByAsc(AssistantActivity::getId))
            .stream()
            .map(AssistantActivityService::toView)
            .toList();
    }

    private ActivityView create(Long turnId,
                                String type,
                                String status,
                                String summary,
                                Long durationMs,
                                Integer sourceCount,
                                String failureCode,
                                boolean requireRunning) {
        if (!lockTurn(turnId, requireRunning)) {
            return null;
        }
        Integer nextSequence = activityMapper.nextSequence(turnId);
        LocalDateTime now = LocalDateTime.now();
        AssistantActivity activity = new AssistantActivity();
        activity.setTurnId(turnId);
        activity.setSequence(nextSequence == null || nextSequence < 1 ? 1 : nextSequence);
        activity.setAttempt(1);
        activity.setType(normalizeType(type));
        activity.setStatus(normalizeStatus(status));
        activity.setSummary(normalizeSummary(summary));
        activity.setDurationMs(durationMs);
        activity.setSourceCount(sourceCount);
        activity.setFailureCode(failureCode);
        activity.setCreatedAt(now);
        activity.setUpdatedAt(now);
        activityMapper.insert(activity);
        return toView(activity);
    }

    private void requireTurn(Long turnId) {
        if (!lockTurn(turnId, false)) {
            throw new BizException(404, "ASSISTANT_TURN_NOT_FOUND");
        }
    }

    private boolean lockTurn(Long turnId, boolean requireRunning) {
        if (turnId == null || turnMapper.lockById(turnId) == null) {
            throw new BizException(404, "ASSISTANT_TURN_NOT_FOUND");
        }
        if (!requireRunning) {
            return true;
        }
        AssistantTurn turn = turnMapper.selectById(turnId);
        return turn != null && "RUNNING".equals(turn.getStatus());
    }

    private String normalizeType(String value) {
        if (!StringUtils.hasText(value)) {
            return "SYSTEM";
        }
        return value.trim().toUpperCase().replaceAll("[^A-Z0-9_:-]", "_");
    }

    private String normalizeStatus(String value) {
        if (!StringUtils.hasText(value)) {
            return "COMPLETED";
        }
        return value.trim().toUpperCase();
    }

    private String normalizeSummary(String value) {
        if (!StringUtils.hasText(value)) {
            return "Assistant activity";
        }
        String normalized = value.trim();
        return normalized.length() > 160 ? normalized.substring(0, 160) : normalized;
    }

    private static ActivityView toView(AssistantActivity activity) {
        return new ActivityView(
            activity.getId(), activity.getTurnId(), activity.getSequence(), activity.getAttempt(),
            activity.getType(), activity.getStatus(), activity.getSummary(), activity.getDurationMs(),
            activity.getSourceCount(), activity.getFailureCode(), activity.getCreatedAt(),
            activity.getUpdatedAt());
    }

    private static Long normalizeDuration(Long durationMs,
                                          LocalDateTime createdAt,
                                          LocalDateTime finishedAt) {
        if (durationMs != null && durationMs > 0) {
            return durationMs;
        }
        if (createdAt == null || finishedAt == null) {
            return durationMs;
        }
        return Math.max(0L, Duration.between(createdAt, finishedAt).toMillis());
    }

    public record ActivityView(Long id,
                               Long turnId,
                               Integer sequence,
                               Integer attempt,
                               String type,
                               String status,
                               String summary,
                               Long durationMs,
                               Integer sourceCount,
                               String failureCode,
                               LocalDateTime createdAt,
                               LocalDateTime updatedAt) {

        public long elapsedMillis() {
            if (createdAt == null) {
                return 0L;
            }
            return Math.max(0L, Duration.between(createdAt, LocalDateTime.now()).toMillis());
        }
    }
}
