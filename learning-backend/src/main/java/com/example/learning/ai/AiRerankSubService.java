package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.analytics.service.AiRerankMetricService;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.service.ProfileService;
import com.example.learning.modules.recommend.model.CourseSummary;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * AI 重排子服务：负责课程推荐重排逻辑，包括灰度控制、画像构建、提示词生成、
 * 模型决策解析及指标记录，确保推荐体验稳定。
 */
@Slf4j
@Service
public class AiRerankSubService {

    private final AiModelInvoker invoker;
    private final ProfileService profileService;
    private final AiRerankMetricService aiRerankMetricService;
    private final UserService userService;
    private final boolean rerankEnabled;
    private final int rerankGrayPercent;
    private final int rerankMaxCandidates;

    public AiRerankSubService(AiModelInvoker invoker,
                              ProfileService profileService,
                              AiRerankMetricService aiRerankMetricService,
                              UserService userService,
                              @Value("${ai.rerank.enabled:true}") boolean rerankEnabled,
                              @Value("${ai.rerank.gray-percent:100}") int rerankGrayPercent,
                              @Value("${ai.rerank.max-candidates:8}") int rerankMaxCandidates) {
        this.invoker = invoker;
        this.profileService = profileService;
        this.aiRerankMetricService = aiRerankMetricService;
        this.userService = userService;
        this.rerankEnabled = rerankEnabled;
        this.rerankGrayPercent = Math.max(0, Math.min(100, rerankGrayPercent));
        this.rerankMaxCandidates = Math.max(1, rerankMaxCandidates);
    }

    /**
     * 基于 Spring AI 执行课程重排：结合画像与候选元数据构造提示词，调用模型获得得分/理由，
     * 若链路不可用则退化为基础排序并记录重排指标，确保推荐体验稳定。
     */
    public List<CourseSummary> rerank(Long userId, String scene, List<CourseSummary> candidates) {
        List<CourseSummary> normalized = normalizeCandidates(candidates);
        if (normalized.isEmpty()) {
            return normalized;
        }
        if (!invoker.isMock() && invoker.getChatModel() == null) {
            throw new BizException(503, "AI 重排暂不可用，请先配置 ChatModel 后重试");
        }
        String status = "skip";
        List<CourseSummary> result;
        if (!shouldApplyRerank(userId, scene, normalized.size())) {
            if (log.isDebugEnabled()) {
                log.debug("[AI][RERANK] skip | user={} | scene={} | reason=gate-disabled", userId, scene);
            }
            result = enrichWithFallback(normalized);
            recordRerankMetric(userId, scene, status, normalized, result);
            return result;
        }

        List<CourseSummary> limited = limitCandidates(normalized);
        try {
            UserProfile profile = fetchUserProfile(userId);
            List<Message> messages = buildRerankMessages(scene, profile, limited);
            if (log.isDebugEnabled() && !messages.isEmpty()) {
                Message last = messages.get(messages.size() - 1);
                log.debug("[AI][RERANK] request | user={} | scene={} | candidates={} | promptLength={}",
                    userId, scene, limited.size(), textLength(last instanceof UserMessage um ? um.getText() : String.valueOf(last)));
            }
            String raw = invoker.callWithTimeout(() ->
                invoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
            if (log.isInfoEnabled()) {
                log.info("[AI][RERANK] response | user={} | scene={} | rawLength={}", userId, scene, textLength(raw));
            }
            List<RerankDecision> decisions = parseRerankDecisions(raw, limited);
            if (decisions.isEmpty()) {
                log.warn("[AI][RERANK] empty decisions | user={} | scene={}", userId, scene);
                status = "skip";
                result = enrichWithFallback(normalized);
            } else {
                status = "success";
                result = applyDecisions(normalized, decisions);
            }
        } catch (BizException ex) {
            log.warn("[AI][RERANK] business error | user={} | scene={} | msg={}", userId, scene, ex.getMessage());
            status = "error";
            result = enrichWithFallback(normalized);
        } catch (Exception ex) {
            log.error("[AI][RERANK] unexpected error | user={} | scene={}", userId, scene, ex);
            status = "error";
            result = enrichWithFallback(normalized);
        }
        recordRerankMetric(userId, scene, status, normalized, result);
        return result;
    }

    // ========== Private Helpers ==========

    private List<CourseSummary> normalizeCandidates(List<CourseSummary> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<CourseSummary> normalized = new ArrayList<>(candidates.size());
        for (CourseSummary candidate : candidates) {
            if (candidate == null || candidate.id() == null) {
                continue;
            }
            double baseScore = roundScore(ensureBaseScore(candidate));
            List<String> tags = sanitizeTags(candidate);
            normalized.add(new CourseSummary(
                candidate.id(),
                candidate.title(),
                candidate.description(),
                candidate.cover(),
                candidate.tags(),
                candidate.enrollCount(),
                candidate.viewCount(),
                candidate.progress(),
                candidate.favored(),
                baseScore,
                candidate.aiScore(),
                candidate.aiReason(),
                tags
            ));
        }
        return normalized;
    }

    private boolean shouldApplyRerank(Long userId, String scene, int candidateSize) {
        if (!rerankEnabled || invoker.isMock()) {
            return false;
        }
        if (candidateSize <= 1) {
            return false;
        }
        if (userId == null) {
            return false;
        }
        if (rerankGrayPercent < 100) {
            long bucket = Math.floorMod(userId, 100);
            return bucket < rerankGrayPercent;
        }
        return true;
    }

    private List<CourseSummary> limitCandidates(List<CourseSummary> normalized) {
        if (normalized.size() <= rerankMaxCandidates) {
            return normalized;
        }
        return new ArrayList<>(normalized.subList(0, rerankMaxCandidates));
    }

    private List<CourseSummary> enrichWithFallback(List<CourseSummary> candidates) {
        List<CourseSummary> enriched = new ArrayList<>(candidates.size());
        for (CourseSummary candidate : candidates) {
            double base = candidate.baseScore() == null ? 0d : candidate.baseScore();
            enriched.add(candidate.withAiMeta(roundScore(base), fallbackReason(candidate)));
        }
        return enriched;
    }

    private UserProfile fetchUserProfile(Long userId) {
        if (userId == null || profileService == null) {
            return null;
        }
        try {
            return profileService.getOrCreateUserProfile(userId);
        } catch (Exception ex) {
            if (log.isDebugEnabled()) {
                log.debug("[AI][RERANK] profile unavailable | user={}", userId, ex);
            }
            return null;
        }
    }

    private List<Message> buildRerankMessages(String scene, UserProfile profile, List<CourseSummary> candidates) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("你是在线学习平台的课程排序助手。请结合学员画像与候选课程的基础分，输出 JSON 数组，字段包含 id、score(0-1之间越大越靠前)、reason(简短中文说明，不超过40个字)。不要返回除 JSON 以外的内容。"));
        StringBuilder builder = new StringBuilder();
        builder.append("场景: ").append(StringUtils.hasText(scene) ? scene : "recommend:home:personal").append("\n\n");
        builder.append("学员画像:\n").append(buildUserProfileContext(profile)).append("\n\n");
        builder.append("候选课程(含基础分 baseScore 值越高越相关):\n");
        int index = 1;
        for (CourseSummary candidate : candidates) {
            builder.append(index++).append(". id=").append(candidate.id());
            if (StringUtils.hasText(candidate.title())) {
                builder.append(" | 标题=").append(trimText(candidate.title(), 48));
            }
            builder.append(" | baseScore=").append(candidate.baseScore() == null ? "0" : candidate.baseScore());
            if (candidate.progress() != null) {
                builder.append(" | progress=").append(candidate.progress()).append("%");
            }
            if (Boolean.TRUE.equals(candidate.favored())) {
                builder.append(" | favored=true");
            }
            if (!candidate.tagList().isEmpty()) {
                builder.append(" | tags=").append(String.join("/", candidate.tagList()));
            }
            builder.append("\n");
            if (StringUtils.hasText(candidate.description())) {
                builder.append("   摘要: ").append(trimText(candidate.description(), 80)).append("\n");
            }
        }
        builder.append("\n请仅输出JSON数组，每项为 {\"id\":课程ID,\"score\":0-1之间的数值,\"reason\":\"不超过40个字\"}。");
        messages.add(new UserMessage(builder.toString()));
        return messages;
    }

    private String buildUserProfileContext(UserProfile profile) {
        if (profile == null) {
            return "暂无画像数据，优先参考基础热度。";
        }
        List<String> metrics = new ArrayList<>();
        if (profile.getWeeklyStudySeconds() != null && profile.getWeeklyStudySeconds() > 0) {
            metrics.add("近7天学习" + formatHours(profile.getWeeklyStudySeconds()));
        }
        if (profile.getMonthlyStudySeconds() != null && profile.getMonthlyStudySeconds() > 0) {
            metrics.add("近30天学习" + formatHours(profile.getMonthlyStudySeconds()));
        }
        if (profile.getActiveDays7d() != null && profile.getActiveDays7d() > 0) {
            metrics.add("近7天活跃" + profile.getActiveDays7d() + "天");
        }
        if (profile.getStreakDays() != null && profile.getStreakDays() > 0) {
            metrics.add("连续学习" + profile.getStreakDays() + "天");
        }
        if (profile.getCompletionRate() != null && profile.getCompletionRate() > 0) {
            metrics.add("课程完成率" + Math.round(profile.getCompletionRate()) + "%");
        }
        if (profile.getConsistencyScore() != null && profile.getConsistencyScore() > 0) {
            metrics.add("坚持度评分" + Math.round(profile.getConsistencyScore()));
        }
        if (StringUtils.hasText(profile.getPreferredDifficulty())) {
            metrics.add("偏好难度: " + profile.getPreferredDifficulty().trim());
        }
        if (StringUtils.hasText(profile.getLearningMotivation())) {
            metrics.add("学习动机: " + trimText(profile.getLearningMotivation(), 30));
        }
        if (StringUtils.hasText(profile.getInterests())) {
            metrics.add(summarizeJson("兴趣标签", profile.getInterests()));
        }
        if (StringUtils.hasText(profile.getWeakTopics())) {
            metrics.add(summarizeJson("薄弱知识点", profile.getWeakTopics()));
        }
        if (StringUtils.hasText(profile.getRiskFlags())) {
            metrics.add(summarizeJson("风险提示", profile.getRiskFlags()));
        }
        return metrics.isEmpty() ? "暂无画像数据，优先参考基础热度。" : String.join("；", metrics);
    }

    private List<RerankDecision> parseRerankDecisions(String raw, List<CourseSummary> candidates) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        try {
            List<Map<String, Object>> rows = JsonUtils.parseList(raw);
            if (rows == null || rows.isEmpty()) {
                return List.of();
            }
            Set<Long> candidateIds = candidates.stream()
                .map(CourseSummary::id)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
            Map<Long, RerankDecision> byId = new LinkedHashMap<>();
            for (Map<String, Object> row : rows) {
                if (row == null || row.isEmpty()) {
                    continue;
                }
                Long id = asLong(row.get("id"));
                if (id == null || !candidateIds.contains(id)) {
                    continue;
                }
                Double scoreValue = asDouble(row.get("score"));
                String reasonValue = row.get("reason") != null ? row.get("reason").toString() : null;
                byId.put(id, new RerankDecision(id, clampScore(scoreValue), truncateReason(reasonValue)));
            }
            return new ArrayList<>(byId.values());
        } catch (Exception ex) {
            log.warn("[AI][RERANK] parse failure | rawLength={}", textLength(raw), ex);
            return List.of();
        }
    }

    private List<CourseSummary> applyDecisions(List<CourseSummary> candidates, List<RerankDecision> decisions) {
        Map<Long, RerankDecision> byId = decisions.stream()
            .collect(Collectors.toMap(RerankDecision::id, decision -> decision, (a, b) -> a, LinkedHashMap::new));
        Map<Long, Integer> originalOrder = new HashMap<>();
        for (int i = 0; i < candidates.size(); i++) {
            originalOrder.put(candidates.get(i).id(), i);
        }
        List<CourseSummary> sorted = new ArrayList<>(candidates);
        sorted.sort((left, right) -> {
            double leftScore = byId.containsKey(left.id()) ? byId.get(left.id()).score() : ensureBaseScore(left);
            double rightScore = byId.containsKey(right.id()) ? byId.get(right.id()).score() : ensureBaseScore(right);
            int compare = Double.compare(rightScore, leftScore);
            if (compare != 0) {
                return compare;
            }
            return Integer.compare(
                originalOrder.getOrDefault(left.id(), Integer.MAX_VALUE),
                originalOrder.getOrDefault(right.id(), Integer.MAX_VALUE)
            );
        });
        List<CourseSummary> result = new ArrayList<>(sorted.size());
        for (CourseSummary candidate : sorted) {
            RerankDecision decision = byId.get(candidate.id());
            double finalScore = decision != null ? decision.score() : roundScore(ensureBaseScore(candidate));
            String reason = decision != null && StringUtils.hasText(decision.reason())
                ? decision.reason()
                : fallbackReason(candidate);
            result.add(candidate.withAiMeta(roundScore(finalScore), reason));
        }
        return result;
    }

    private String fallbackReason(CourseSummary candidate) {
        List<String> tags = candidate.tagList() != null ? candidate.tagList() : List.of();
        if (!tags.isEmpty()) {
            return "关注标签：" + String.join("/", tags.subList(0, Math.min(3, tags.size())));
        }
        if (candidate.enrollCount() != null && candidate.enrollCount() > 0) {
            return "根据课程热度推荐";
        }
        return "基础热度排序";
    }

    private void recordRerankMetric(Long userId,
                                    String scene,
                                    String status,
                                    List<CourseSummary> original,
                                    List<CourseSummary> reordered) {
        if (aiRerankMetricService == null) {
            return;
        }
        Long teacherId = resolveTeacherId(userId, scene);
        if (teacherId == null) {
            return;
        }
        int originalSize = original == null ? 0 : original.size();
        int returnedSize = reordered == null ? 0 : reordered.size();
        boolean adopted = "success".equalsIgnoreCase(status) && hasOrderChanged(original, reordered);
        aiRerankMetricService.recordMetric(teacherId, scene, status, adopted, originalSize, returnedSize);
    }

    private boolean hasOrderChanged(List<CourseSummary> original, List<CourseSummary> reordered) {
        if (original == null || reordered == null || original.size() != reordered.size()) {
            return true;
        }
        for (int i = 0; i < original.size(); i++) {
            Long left = original.get(i).id();
            Long right = reordered.get(i).id();
            if (!Objects.equals(left, right)) {
                return true;
            }
        }
        return false;
    }

    private Long resolveTeacherId(Long userId, String scene) {
        if (userId == null || scene == null || !scene.startsWith("teach:")) {
            return null;
        }
        if (userService == null) {
            return userId;
        }
        return userService.findById(userId)
            .filter(user -> isTeacherRole(user.getRole()))
            .map(User::getId)
            .orElse(null);
    }

    private boolean isTeacherRole(String role) {
        if (role == null) {
            return false;
        }
        String normalized = role.toUpperCase();
        return normalized.equals("TEACHER") || normalized.equals("ADMIN");
    }

    // ========== Utility Methods ==========

    private double ensureBaseScore(CourseSummary candidate) {
        if (candidate.baseScore() != null) {
            return candidate.baseScore();
        }
        int enroll = candidate.enrollCount() == null ? 0 : Math.max(candidate.enrollCount(), 0);
        int view = candidate.viewCount() == null ? 0 : Math.max(candidate.viewCount(), 0);
        double base = Math.log1p(enroll) + 0.6 * Math.log1p(view);
        if (Boolean.TRUE.equals(candidate.favored())) {
            base += 0.8;
        }
        if (candidate.progress() != null && candidate.progress() > 70) {
            base += 0.2;
        }
        return base;
    }

    private double roundScore(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private List<String> sanitizeTags(CourseSummary candidate) {
        if (candidate.tagList() != null && !candidate.tagList().isEmpty()) {
            return candidate.tagList();
        }
        if (!StringUtils.hasText(candidate.tags())) {
            return List.of();
        }
        return Stream.of(candidate.tags().split(","))
            .map(String::trim)
            .filter(tag -> !tag.isBlank())
            .map(String::toLowerCase)
            .distinct()
            .toList();
    }

    private double clampScore(Double value) {
        if (value == null || Double.isNaN(value)) {
            return 0d;
        }
        double v = value;
        if (v > 1.0) {
            v = Math.min(v, 100d) / 100d;
        }
        if (v < 0d) {
            v = 0d;
        }
        return roundScore(v);
    }

    private String truncateReason(String reason) {
        if (!StringUtils.hasText(reason)) {
            return null;
        }
        String trimmed = reason.strip();
        return trimmed.length() <= 40 ? trimmed : trimmed.substring(0, 40);
    }

    private Long asLong(Object value) {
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

    private Double asDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(value.toString());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String summarizeJson(String label, String json) {
        if (!StringUtils.hasText(json)) {
            return "";
        }
        String cleaned = json.replaceAll("\\s+", " ").trim();
        if (cleaned.length() > 60) {
            cleaned = cleaned.substring(0, 60) + "...";
        }
        return label + ":" + cleaned;
    }

    private String trimText(String text, int limit) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String trimmed = text.strip();
        return trimmed.length() <= limit ? trimmed : trimmed.substring(0, limit) + "...";
    }

    private String formatHours(Long seconds) {
        if (seconds == null || seconds <= 0) {
            return "0小时";
        }
        double hours = seconds / 3600.0;
        return (Math.round(hours * 10.0) / 10.0) + "小时";
    }

    private int textLength(String text) {
        return text == null ? 0 : text.length();
    }

    private record RerankDecision(Long id, double score, String reason) {
    }
}
