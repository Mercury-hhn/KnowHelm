package com.example.learning.modules.podcast;

import cn.xfyun.api.TtsClient;
import cn.xfyun.model.response.TtsResponse;
import cn.xfyun.service.tts.AbstractTtsWebSocketListener;
import com.example.learning.ai.EvidenceChainService;
import com.example.learning.ai.EvidenceItem;
import com.example.learning.ai.AiModelInvoker;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import com.example.learning.modules.rag.PersonalPodcastChunks;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Response;
import okhttp3.WebSocket;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 播客生成服务：AI脚本生成 + 讯飞TTS合成。
 */
@Slf4j
@Service
public class PodcastService {

    private final JdbcTemplate jdbcTemplate;
    private final FileStorageService storageService;
    private final AiModelInvoker aiModelInvoker;
    private final EvidenceChainService evidenceChainService;
    private final KnowledgeAssetService knowledgeAssetService;
    private final AdminSettingsService adminSettingsService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DocumentFileCleanupService fileCleanup;
    @org.springframework.beans.factory.annotation.Autowired
    private PodcastAudioCompletionService audioCompletion;

    @Value("${xfyun.tts.app-id:}")
    private String appId;

    @Value("${xfyun.tts.api-key:}")
    private String apiKey;

    @Value("${xfyun.tts.api-secret:}")
    private String apiSecret;

    @Value("${xfyun.tts.enabled:false}")
    private boolean ttsEnabled;

    @Value("${xfyun.tts.host:tts-api.xfyun.cn}")
    private String ttsHost;

    @Value("${xfyun.tts.path:/v2/tts}")
    private String ttsPath;

    @Value("${xfyun.tts.voice:xiaoyan}")
    private String voice;

    @Value("${xfyun.tts.speed:50}")
    private int speed;

    @Value("${xfyun.tts.volume:50}")
    private int volume;

    @Value("${xfyun.tts.pitch:50}")
    private int pitch;

    @Value("${xfyun.tts.timeout-seconds:60}")
    private int timeoutSeconds;

    private final ExecutorService executorService;
    private final ConcurrentHashMap<Long, TtsAttempt> activeTts = new ConcurrentHashMap<>();
    private final Set<Long> queuedAudio = ConcurrentHashMap.newKeySet();
    private volatile boolean shuttingDown;

    public PodcastService(JdbcTemplate jdbcTemplate,
                          FileStorageService storageService,
                          ObjectProvider<AiModelInvoker> aiModelInvokerProvider,
                          ObjectProvider<EvidenceChainService> evidenceChainServiceProvider,
                          ObjectProvider<KnowledgeAssetService> knowledgeAssetServiceProvider,
                          AdminSettingsService adminSettingsService) {
        this.jdbcTemplate = jdbcTemplate;
        this.storageService = storageService;
        this.aiModelInvoker = aiModelInvokerProvider.getIfAvailable();
        this.evidenceChainService = evidenceChainServiceProvider.getIfAvailable();
        this.knowledgeAssetService = knowledgeAssetServiceProvider.getIfAvailable();
        this.adminSettingsService = adminSettingsService;
        this.executorService = Executors.newFixedThreadPool(2);
    }

    @PreDestroy
    public void shutdown() {
        shuttingDown = true;
        executorService.shutdownNow();
        activeTts.values().forEach(TtsAttempt::cancel);
        for (Long podcastId : queuedAudio) {
            try {
                keepPendingScript(podcastId);
                queuedAudio.remove(podcastId);
            } catch (RuntimeException failure) {
                log.warn("[Podcast] Unable to settle queued synthesis during shutdown | podcastId={}", podcastId);
            }
        }
        // Let cancelled workers persist their terminal state before Spring destroys the datasource.
        try {
            if (!executorService.awaitTermination(5, TimeUnit.SECONDS)) {
                log.warn("[Podcast] Synthesis workers did not finish before the shutdown deadline");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            log.warn("[Podcast] Interrupted while waiting for synthesis workers to finish");
        }
    }

    /**
     * 生成播客。
     */
    public PodcastResult generatePodcast(Long userId, Long courseId, Long sectionId, String title, String content) {
        PodcastDraftResult draft = generateScriptDraftWithEvidence(userId, courseId, sectionId, title, content);
        String script = draft.script();
        adminSettingsService.requireAiEnabled();

        String initialStatus = ttsEnabled ? "pending" : "script_only";

        // 2. 创建数据库记录
        Long podcastId = insertPodcast(userId, courseId, sectionId, title, script, initialStatus);
        if (knowledgeAssetService != null) {
            knowledgeAssetService.ingestPodcastScript(podcastId, userId, courseId, sectionId, title, script);
        }

        // 3. 异步生成音频
        boolean accepted = ttsEnabled && submitAudio(podcastId, script);

        return new PodcastResult(
            podcastId,
            accepted ? "processing" : "script_only",
            draft.scriptPreview(),
            draft.evidence()
        );
    }

    boolean submitAudio(Long podcastId, String script) {
        queuedAudio.add(podcastId);
        try {
            if (shuttingDown) throw new RejectedExecutionException("service stopping");
            executorService.execute(() -> {
                queuedAudio.remove(podcastId);
                asyncGenerateAudio(podcastId, script);
            });
            return true;
        } catch (RejectedExecutionException stopped) {
            queuedAudio.remove(podcastId);
            keepPendingScript(podcastId);
            return false;
        }
    }

    private void keepPendingScript(Long podcastId) {
        jdbcTemplate.update("UPDATE podcast SET status = 'script_only' WHERE id = ? AND status = 'pending'", podcastId);
    }

    public String generateScriptDraft(Long userId, Long courseId, Long sectionId, String title, String content) {
        return generatePodcastScript(userId, courseId, sectionId, title, content);
    }

    public PodcastDraftResult generateScriptDraftWithEvidence(Long userId, Long courseId, Long sectionId, String title, String content) {
        String script = generatePodcastScript(userId, courseId, sectionId, title, content);
        adminSettingsService.requireAiEnabled();
        List<EvidenceItem> evidence = evidenceChainService != null
            ? evidenceChainService.collectCourseEvidence(courseId, userId, title + " " + content)
            : List.of();
        String preview = script.length() > 200 ? script.substring(0, 200) + "..." : script;
        return new PodcastDraftResult(script, preview, evidence);
    }

    private String generatePodcastScript(Long userId, Long courseId, Long sectionId, String title, String content) {
        // Check outside the provider fallback: disabled AI must not create template output.
        adminSettingsService.requireAiEnabled();
        assertInputScope(userId, courseId, sectionId);
        String cleanTitle = sanitizeText(title, "学习主题");
        String cleanContent = sanitizeText(content, "");
        String context = buildPodcastContext(courseId, sectionId);
        List<String> ragSnippets = fetchRagSnippets(courseId, userId, cleanTitle + " " + cleanContent);

        if (aiModelInvoker != null) {
            aiModelInvoker.ensureCapability("播客文案生成");
            if (!aiModelInvoker.isMock() && aiModelInvoker.hasChatModel()) {
                try {
                    String script = aiModelInvoker.callWithTimeout("podcast-script", () -> {
                        List<Message> messages = List.of(
                            new SystemMessage("""
                                你是在线学习平台的播客编导，负责把课程内容整理成适合 TTS 朗读的中文播客脚本。
                                要求：
                                1. 只输出纯文本，不要 JSON、Markdown、项目符号或标题说明。
                                2. 结构清晰，包含开场、核心讲解、总结三部分，但不要显式写出小标题。
                                3. 语言自然、口语化，句子尽量简短，方便语音合成。
                                4. 严格依据提供的"参考资料"组织内容，不得编造资料外的知识点。
                                5. 如参考资料为空，则基于通识进行严谨总结，避免不可验证的断言。
                                6. 可以适度补充连接句和过渡句，但不要空话套话。
                                """),
                            new UserMessage(buildPodcastPrompt(cleanTitle, cleanContent, context, ragSnippets))
                        );
                        return aiModelInvoker.getChatModel()
                            .call(new Prompt(messages))
                            .getResult()
                            .getOutput()
                            .getText();
                    });
                    String normalized = normalizePodcastScript(script);
                    if (StringUtils.hasText(normalized)) {
                        return normalized;
                    }
                    throw new BizException(502, "播客文案生成结果为空，请稍后重试");
                } catch (BizException ex) {
                    throw ex;
                } catch (Exception ex) {
                    log.error("[Podcast] AI script generation failed in real mode: {}", ex.getMessage(), ex);
                    throw new BizException(503, "播客文案生成服务暂时不可用，请稍后重试");
                }
            }
        }

        return buildFallbackPodcastScript(cleanTitle, cleanContent, context);
    }

    private String buildPodcastPrompt(String title, String content, String context, List<String> ragSnippets) {
        StringBuilder builder = new StringBuilder();
        builder.append("播客标题：").append(title).append("\n");
        if (StringUtils.hasText(context)) {
            builder.append("课程上下文：\n").append(context).append("\n");
        }
        if (StringUtils.hasText(content)) {
            builder.append("原始素材：\n").append(content).append("\n");
        }
        if (ragSnippets != null && !ragSnippets.isEmpty()) {
            builder.append("参考资料（课程授权范围内的关键词匹配片段）：\n");
            for (int i = 0; i < ragSnippets.size(); i++) {
                builder.append("[").append(i + 1).append("] ")
                    .append(ragSnippets.get(i)).append("\n");
            }
            builder.append("注意：必须严格基于上述参考资料展开讲解，如资料未覆盖的内容请说明\"该细节建议查阅课程原文\"，不要编造事实。\n");
        }
        builder.append("请直接输出一篇可用于语音合成的完整播客脚本，控制在 1200 字以内。");
        return builder.toString();
    }

    /**
     * 从 qa_chunk 中按关键词匹配当前用户可读的片段，作为 RAG 上下文。
     * 如果 RAG 未启用或无数据，返回空列表。
     */
    private List<String> fetchRagSnippets(Long courseId, Long userId, String query) {
        if (courseId == null || query == null || query.isBlank()) {
            return List.of();
        }
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT content FROM qa_chunk WHERE course_id = ? AND content IS NOT NULL " +
                "AND COALESCE(visibility, 'course') IN ('course', 'private') " +
                "AND (COALESCE(visibility, 'course') <> 'private' OR owner_id = ?) " +
                PersonalPodcastChunks.READ_FILTER +
                "AND (content ILIKE ? OR content ILIKE ? OR content ILIKE ?) " +
                "ORDER BY length(content) ASC LIMIT 8",
                courseId,
                userId,
                userId,
                "%" + extractKeyword(query, 0) + "%",
                "%" + extractKeyword(query, 1) + "%",
                "%" + extractKeyword(query, 2) + "%"
            );
            List<String> snippets = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                Object content = row.get("content");
                if (content == null) continue;
                String text = content.toString().trim();
                if (text.length() > 400) text = text.substring(0, 400) + "...";
                snippets.add(text);
            }
            return snippets;
        } catch (Exception ex) {
            log.debug("[Podcast] RAG snippet lookup skipped: {}", ex.getMessage());
            return List.of();
        }
    }

    private String extractKeyword(String query, int index) {
        String[] tokens = query.split("[\\s\\p{Punct}]+");
        int count = 0;
        for (String t : tokens) {
            if (t.length() >= 2) {
                if (count == index) return t;
                count++;
            }
        }
        return tokens.length > 0 ? tokens[0] : "";
    }

    private void assertInputScope(Long userId, Long courseId, Long sectionId) {
        if (userId == null) {
            throw new BizException(401, "未登录或会话已失效");
        }
        boolean allowed = courseId == null
            ? sectionId == null && Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM users WHERE id = ? AND role IN ('STUDENT', 'TEACHER'))", Boolean.class, userId))
            : canReadCourse(userId, courseId);
        if (allowed && sectionId != null) {
            allowed = Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM section WHERE id = ? AND course_id = ?)", Boolean.class, sectionId, courseId));
        }
        if (!allowed) {
            throw new BizException(404, "课程或章节不存在或无权限访问");
        }
    }

    // Learning content uses the same owner/enrollment boundary as the course knowledge graph.
    private boolean canReadCourse(Long userId, Long courseId) {
        if (userId == null || courseId == null) return false;
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
            SELECT EXISTS (
                SELECT 1 FROM course c JOIN users u ON u.id = ?
                WHERE c.id = ? AND (
                    (u.role = 'TEACHER' AND c.teacher_id = u.id)
                    OR (u.role = 'STUDENT' AND c.status = 1 AND EXISTS (
                        SELECT 1 FROM enroll e WHERE e.course_id = c.id AND e.user_id = u.id
                    ))
                )
            )
            """, Boolean.class, userId, courseId));
    }

    private String buildPodcastContext(Long courseId, Long sectionId) {
        List<String> lines = new ArrayList<>();
        if (courseId != null) {
            try {
                Map<String, Object> course = jdbcTemplate.queryForMap(
                    "SELECT title, description, tags FROM course WHERE id = ?",
                    courseId
                );
                appendContextLine(lines, "课程名称", course.get("title"));
                appendContextLine(lines, "课程简介", course.get("description"));
                appendContextLine(lines, "课程标签", course.get("tags"));
            } catch (EmptyResultDataAccessException ignored) {
                // ignore
            }
        }
        if (sectionId != null) {
            try {
                Map<String, Object> section = jdbcTemplate.queryForMap(
                    "SELECT title, sort FROM section WHERE id = ?",
                    sectionId
                );
                appendContextLine(lines, "章节标题", section.get("title"));
                appendContextLine(lines, "章节序号", section.get("sort"));
            } catch (EmptyResultDataAccessException ignored) {
                // ignore
            }
        }
        return String.join("\n", lines);
    }

    private void appendContextLine(List<String> lines, String label, Object value) {
        if (value == null) {
            return;
        }
        String text = value.toString().trim();
        if (!StringUtils.hasText(text)) {
            return;
        }
        lines.add(label + "：" + text);
    }

    private String normalizePodcastScript(String script) {
        if (!StringUtils.hasText(script)) {
            return "";
        }
        String text = script
            .replaceAll("(?s)```.*?```", "")
            .replaceAll("(?m)^#{1,6}\\s*", "")
            .replaceAll("(?m)^\\s*[-*•]\\s*", "")
            .replaceAll("\\r\\n", "\n")
            .replaceAll("\\n{3,}", "\n\n")
            .trim();
        if (text.length() > 2200) {
            text = text.substring(0, 2200).trim();
        }
        return text;
    }

    private String sanitizeText(String value, String fallback) {
        String normalized = StringUtils.hasText(value)
            ? value.replaceAll("\\s+", " ").trim()
            : "";
        if (!StringUtils.hasText(normalized)) {
            return fallback;
        }
        if (normalized.length() > 2400) {
            return normalized.substring(0, 2400).trim();
        }
        return normalized;
    }

    private String buildFallbackPodcastScript(String title, String content, String context) {
        StringBuilder script = new StringBuilder();
        script.append("大家好，欢迎收听本期学习播客。\n\n");
        script.append("今天我们围绕").append(title).append("展开讲解。\n\n");
        if (StringUtils.hasText(context)) {
            script.append("先把课程背景快速梳理一下：").append(context).append("\n\n");
        }
        if (StringUtils.hasText(content)) {
            script.append(content).append("\n\n");
        }
        script.append("最后我们用一句话总结：把今天的重点再过一遍，配合课后复习，理解会更扎实。");
        return normalizePodcastScript(script.toString());
    }

    private Long insertPodcast(Long userId, Long courseId, Long sectionId, String title, String script, String status) {
        String sql = """
            INSERT INTO podcast (user_id, course_id, section_id, title, script, status, created_at)
            VALUES (?, ?, ?, ?, ?, ?, now())
            RETURNING id
            """;
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, new String[]{"id"});
            ps.setLong(1, userId);
            ps.setObject(2, courseId);
            ps.setObject(3, sectionId);
            ps.setString(4, title);
            ps.setString(5, script);
            ps.setString(6, status);
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new BizException(500, "无法创建播客记录");
        }
        return key.longValue();
    }

    public void asyncGenerateAudio(Long podcastId, String script) {
        String generatedAudioUrl = null;
        boolean ownsAttempt = false;
        try {
            // A queued job may start after an administrator disabled AI.
            if (shuttingDown || !adminSettingsService.isAiEnabled()) {
                keepPendingScript(podcastId);
                return;
            }
            int claimed = jdbcTemplate.update(
                "UPDATE podcast SET status = 'processing' WHERE id = ? AND status = 'pending'",
                podcastId
            );
            if (claimed != 1) {
                return;
            }
            ownsAttempt = true;
            byte[] audioData = synthesize(podcastId, script);
            
            // 保存音频文件
            String fileName = "podcast_" + podcastId + ".mp3";
            generatedAudioUrl = FileStorageService.withNamespace("podcasts", () -> storageService.saveBytes(audioData, fileName, "audio/mpeg"));
            
            // 更新数据库
            if (!audioCompletion.complete(podcastId, generatedAudioUrl)) {
                throw new BizException(409, "播客已被删除或状态已变化");
            }
            log.info("[Podcast] Generated audio for podcast {}", podcastId);
        } catch (AiDisabledException e) {
            if (ownsAttempt) updatePodcastStatusIfProcessing(podcastId, "script_only");
        } catch (Exception e) {
            if (generatedAudioUrl != null && !isCommittedAudio(podcastId, generatedAudioUrl)) {
                try {
                    cleanupGeneratedAudio(generatedAudioUrl);
                } catch (RuntimeException cleanupFailure) {
                    log.warn("[Podcast] failed to clean generated audio after database failure | podcastId={}", podcastId,
                        cleanupFailure);
                    e.addSuppressed(cleanupFailure);
                }
            }
            log.error("[Podcast] Failed to generate audio for podcast {}: {}", podcastId, e.getMessage(), e);
            try {
                if (ownsAttempt) updatePodcastStatusIfProcessing(podcastId, "failed");
            } catch (RuntimeException statusFailure) {
                log.warn("[Podcast] Unable to persist synthesis failure | podcastId={}", podcastId);
            }
        }
    }

    private void updatePodcastStatusIfProcessing(Long podcastId, String status) {
        jdbcTemplate.update("UPDATE podcast SET status = ? WHERE id = ? AND status = 'processing'", status, podcastId);
    }

    private boolean isCommittedAudio(Long podcastId, String audioUrl) {
        try {
            Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM podcast WHERE id = ? AND status = 'completed' AND audio_url = ?",
                Integer.class, podcastId, audioUrl
            );
            return count != null && count > 0;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void cleanupGeneratedAudio(String audioUrl) {
        if (fileCleanup == null) {
            // The completion may have committed. Preserve bytes for orphan reconciliation.
            log.warn("[Podcast] Generated audio needs reference reconciliation; cleanup service unavailable");
            return;
        }
        storageService.resolveOwnedRelativePathFromUrl(audioUrl)
            .ifPresent(fileCleanup::enqueueForReferenceCheck);
    }

    /**
     * 讯飞TTS合成（WebSocket API）。
     */
    private byte[] synthesize(Long podcastId, String text) throws Exception {
        if (shuttingDown || !adminSettingsService.isAiEnabled()) throw new AiDisabledException();
        if (!ttsEnabled || appId.isEmpty()) {
            throw new BizException(500, "语音合成服务未配置");
        }

        CompletableFuture<byte[]> future = new CompletableFuture<>();
        TtsClient ttsClient = buildTtsClient();
        TtsAttempt attempt = new TtsAttempt(ttsClient, future);
        activeTts.put(podcastId, attempt);

        try {
            // Deletion may have committed between the pending claim and registration.
            if (shuttingDown || !Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM podcast WHERE id = ? AND status = 'processing')", Boolean.class, podcastId))) {
                attempt.cancel();
            }
            attempt.send(text, new AbstractTtsWebSocketListener() {
                @Override
                public void onSuccess(byte[] bytes) {
                    future.complete(bytes);
                }

                @Override
                public void onFail(WebSocket webSocket, Throwable t, Response response) {
                    future.completeExceptionally(new BizException(502,
                        "讯飞TTS连接失败: " + (t == null ? "unknown" : t.getMessage())));
                }

                @Override
                public void onBusinessFail(WebSocket webSocket, TtsResponse response) {
                    if (webSocket != null) {
                        webSocket.close(1000, "business-fail");
                    }
                    int code = response == null ? -1 : response.getCode();
                    String message = response == null ? "unknown" : response.getMessage();
                    future.completeExceptionally(new BizException(502,
                        "讯飞TTS调用失败 code=" + code + " msg=" + message));
                }
            });
            return future.get(timeoutSeconds + 5L, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            throw new BizException(504, "讯飞TTS调用超时");
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof BizException bizException) {
                throw bizException;
            }
            throw new BizException(502,
                "讯飞TTS调用失败: " + (cause == null ? "unknown" : cause.getMessage()));
        } finally {
            activeTts.remove(podcastId, attempt);
            ttsClient.closeWebsocket();
        }
    }

    private static class TtsAttempt {
        private final TtsClient client;
        private final CompletableFuture<byte[]> future;
        private boolean cancelled;

        private TtsAttempt(TtsClient client, CompletableFuture<byte[]> future) {
            this.client = client;
            this.future = future;
        }

        synchronized void send(String text, AbstractTtsWebSocketListener listener) throws Exception {
            if (!cancelled) client.send(text, listener);
        }

        synchronized void cancel() {
            cancelled = true;
            future.completeExceptionally(new BizException(409, "播客合成已取消"));
            try { client.closeWebsocket(); } catch (RuntimeException ignored) { }
        }
    }

    TtsClient buildTtsClient() {
        return new TtsClient.Builder()
            .signature(appId, apiKey, apiSecret)
            .hostUrl(String.format("https://%s%s", ttsHost, ttsPath))
            .aue("lame")
            .sfl(1)
            .auf("audio/L16;rate=16000")
            .vcn(voice)
            .speed(speed)
            .volume(volume)
            .pitch(pitch)
            .bgs(0)
            .tte("UTF8")
            .reg("0")
            .rdn("0")
            .ent("intp65")
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .callTimeout(timeoutSeconds + 5L, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build();
    }

    private static class AiDisabledException extends BizException {
        private AiDisabledException() {
            super(503, "AI 功能已被管理员关闭");
        }
    }

    /**
     * 获取播客列表。
     */
    public List<Map<String, Object>> listPodcasts(Long userId, Long courseId) {
        String sql = """
            SELECT id, user_id, course_id, section_id, title, status, audio_url, duration_seconds,
                   LEFT(script, 180) AS script_preview, created_at
            FROM podcast WHERE user_id = ?
            """ + (courseId != null ? " AND course_id = ?" : "") +
            " ORDER BY created_at DESC";
        
        Object[] args = courseId != null ? new Object[]{userId, courseId} : new Object[]{userId};
        
        return jdbcTemplate.query(sql, args, (rs, rowNum) -> {
            Map<String, Object> podcast = new HashMap<>();
            podcast.put("id", rs.getLong("id"));
            podcast.put("userId", rs.getLong("user_id"));
            podcast.put("courseId", rs.getObject("course_id"));
            podcast.put("sectionId", rs.getObject("section_id"));
            podcast.put("title", rs.getString("title"));
            podcast.put("status", rs.getString("status"));
            podcast.put("audioUrl", rs.getString("audio_url"));
            podcast.put("durationSeconds", rs.getObject("duration_seconds"));
            podcast.put("scriptPreview", rs.getString("script_preview"));
            podcast.put("createdAt", rs.getTimestamp("created_at"));
            return podcast;
        });
    }

    /**
     * 获取播客详情。
     */
    public Map<String, Object> getPodcast(Long id, Long userId) {
        String sql = "SELECT * FROM podcast WHERE id = ? AND user_id = ?";
        Map<String, Object> podcast;
        try {
            podcast = jdbcTemplate.queryForMap(sql, id, userId);
        } catch (EmptyResultDataAccessException ex) {
            throw new BizException(404, "播客不存在或无权限访问");
        }
        Long courseId = longValue(podcast.get("course_id"));
        String title = stringValue(podcast.get("title"));
        String script = stringValue(podcast.get("script"));
        List<EvidenceItem> evidence = evidenceChainService != null && adminSettingsService.isAiEnabled()
            && canReadCourse(userId, courseId)
            ? evidenceChainService.collectCourseEvidence(courseId, userId, title + " " + script)
            : List.of();
        Map<String, Object> detail = new HashMap<>(podcast);
        detail.put("evidence", evidence);
        return detail;
    }

    /**
     * 删除播客。
     */
    @Transactional
    public void deletePodcast(Long id, Long userId) {
        Map<String, Object> podcast;
        try {
            podcast = jdbcTemplate.queryForMap(
                "SELECT audio_url FROM podcast WHERE id = ? AND user_id = ? FOR UPDATE",
                id,
                userId
            );
        } catch (EmptyResultDataAccessException ex) {
            throw new BizException(404, "播客不存在或无权限删除");
        }

        jdbcTemplate.update("DELETE FROM podcast WHERE id = ? AND user_id = ?", id, userId);
        jdbcTemplate.update("""
            DELETE FROM qa_chunk
            WHERE source IN (SELECT 'asset:' || id::text FROM knowledge_asset WHERE podcast_id = ?)
               OR (owner_id = ? AND (source = ? OR meta->>'podcastId' = ?))
            """, id, userId, "podcast:" + id, Long.toString(id));
        jdbcTemplate.update("DELETE FROM knowledge_asset WHERE podcast_id = ?", id);
        cancelAfterCommit(id);
        Object audioUrl = podcast.get("audio_url");
        if (audioUrl != null && StringUtils.hasText(audioUrl.toString())) {
            String url = audioUrl.toString();
            if (fileCleanup != null) {
                storageService.resolveOwnedRelativePathFromUrl(url)
                    .ifPresent(fileCleanup::enqueueAfterCommit);
            } else {
                try {
                    storageService.deleteByUrl(url);
                } catch (BizException ex) {
                    log.warn("[Podcast] delete audio file failed | podcastId={} | msg={}", id, ex.getMessage());
                }
            }
        }
    }

    private void cancelAfterCommit(Long podcastId) {
        Runnable cancel = () -> {
            TtsAttempt attempt = activeTts.get(podcastId);
            if (attempt != null) attempt.cancel();
        };
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { cancel.run(); }
            });
        } else {
            cancel.run();
        }
    }

    /**
     * 管理员查询所有播客。
     */
    public List<Map<String, Object>> listPodcastsForAdmin(String status, int page, int size) {
        String sql = "SELECT * FROM podcast" +
            (status != null ? " WHERE status = ?" : "") +
            " ORDER BY created_at DESC LIMIT ? OFFSET ?";
        
        Object[] args = status != null 
            ? new Object[]{status, size, (page - 1) * size}
            : new Object[]{size, (page - 1) * size};
        
        return jdbcTemplate.queryForList(sql, args);
    }

    private Long longValue(Object value) {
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

    private String stringValue(Object value) {
        return value == null ? "" : value.toString();
    }

    public record PodcastResult(Long id, String status, String scriptPreview, List<EvidenceItem> evidence) {}

    public record PodcastDraftResult(String script, String scriptPreview, List<EvidenceItem> evidence) {}
}
