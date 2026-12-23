package com.example.learning.modules.admin.service;

import com.example.learning.ai.AiModelInvoker;
import com.example.learning.modules.rag.RagEmbeddingSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统运行就绪度轻量体检服务：检查数据库/pgvector、Redis、AI 对话与 Embedding 配置、
 * Rerank 开关、存储目录可写性及 SMTP/TTS 就绪状态；严禁返回任何密钥或密码明文。
 */
@Slf4j
@Service
public class AdminReadinessService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final ObjectProvider<AiModelInvoker> aiInvokerProvider;
    private final ObjectProvider<RagEmbeddingSupport> embeddingSupportProvider;
    private final AdminSettingsService adminSettingsService;

    @Value("${spring.ai.openai.base-url:}")
    private String chatBaseUrl = "";

    @Value("${spring.ai.openai.chat.options.model:}")
    private String chatModelName = "";

    @Value("${spring.ai.openai.embedding.base-url:}")
    private String embeddingBaseUrl = "";

    @Value("${ai.rerank.enabled:false}")
    private boolean rerankEnabled = false;

    @Value("${storage.local-path:}")
    private String storageLocalPath = "";

    @Value("${spring.mail.host:}")
    private String mailHost = "";

    @Value("${spring.mail.username:}")
    private String mailUsername = "";

    @Value("${xfyun.tts.enabled:false}")
    private boolean ttsEnabled = false;

    @Autowired
    public AdminReadinessService(JdbcTemplate jdbcTemplate,
                                 ObjectProvider<StringRedisTemplate> redisTemplateProvider,
                                 ObjectProvider<AiModelInvoker> aiInvokerProvider,
                                 ObjectProvider<RagEmbeddingSupport> embeddingSupportProvider,
                                 AdminSettingsService adminSettingsService) {
        this.jdbcTemplate = jdbcTemplate;
        this.redisTemplateProvider = redisTemplateProvider;
        this.aiInvokerProvider = aiInvokerProvider;
        this.embeddingSupportProvider = embeddingSupportProvider;
        this.adminSettingsService = adminSettingsService;
    }

    public ReadinessReport check() {
        List<ReadinessCheckItem> items = new ArrayList<>();
        items.add(checkPostgresAndPgvector());
        items.add(checkRedis());
        items.add(checkChatProvider());
        items.add(checkEmbeddingProvider());
        items.add(checkRerank());
        items.add(checkStorageWritable());
        items.add(checkMailAndTts());

        boolean anyError = items.stream().anyMatch(i -> "DOWN".equals(i.status()));
        boolean anyWarn = items.stream().anyMatch(i -> "WARN".equals(i.status()) || "MOCK".equals(i.status()));
        String overall = anyError ? "DEGRADED" : (anyWarn ? "PARTIAL" : "READY");
        return new ReadinessReport(overall, items, System.currentTimeMillis());
    }

    private ReadinessCheckItem checkPostgresAndPgvector() {
        long start = System.currentTimeMillis();
        try {
            Integer ping = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            String pgvectorVersion = null;
            try {
                pgvectorVersion = jdbcTemplate.queryForObject(
                    "SELECT extversion FROM pg_extension WHERE extname = 'vector' LIMIT 1", String.class);
            } catch (Exception ignored) {
                pgvectorVersion = null;
            }
            long ms = System.currentTimeMillis() - start;
            if (ping != null && ping == 1) {
                String summary = StringUtils.hasText(pgvectorVersion)
                    ? "PostgreSQL 正常 · pgvector v" + pgvectorVersion
                    : "PostgreSQL 正常（未检测到 pgvector 扩展）";
                String status = StringUtils.hasText(pgvectorVersion) ? "READY" : "WARN";
                return new ReadinessCheckItem("postgres", "PostgreSQL & pgvector", status, ms, summary,
                    "READY".equals(status) ? null : "请在数据库中执行 CREATE EXTENSION IF NOT EXISTS vector;");
            }
            return new ReadinessCheckItem("postgres", "PostgreSQL & pgvector", "DOWN", ms, "数据库连接返回异常", "请检查 DB_URL 与 PostgreSQL 服务状态");
        } catch (Exception ex) {
            return new ReadinessCheckItem("postgres", "PostgreSQL & pgvector", "DOWN", System.currentTimeMillis() - start,
                "数据库不可达", "请确认 PostgreSQL 已启动且配置正确");
        }
    }

    private ReadinessCheckItem checkRedis() {
        long start = System.currentTimeMillis();
        StringRedisTemplate redis = redisTemplateProvider != null ? redisTemplateProvider.getIfAvailable() : null;
        if (redis == null || redis.getConnectionFactory() == null) {
            return new ReadinessCheckItem("redis", "Redis 缓存与黑名单", "WARN", 0L,
                "未检测到 RedisTemplate Bean", "可检查 spring.data.redis 配置");
        }
        try {
            String pong = redis.getConnectionFactory().getConnection().ping();
            long ms = System.currentTimeMillis() - start;
            boolean ok = "PONG".equalsIgnoreCase(pong);
            return new ReadinessCheckItem("redis", "Redis 缓存与黑名单", ok ? "READY" : "WARN", ms,
                ok ? "Redis PING PONG 正常" : "Redis 响应异常", ok ? null : "请检查 Redis 服务状态与密码配置");
        } catch (Exception ex) {
            return new ReadinessCheckItem("redis", "Redis 缓存与黑名单", "DOWN", System.currentTimeMillis() - start,
                "Redis 不可达", "请启动 Redis 服务并核对 REDIS_PASSWORD");
        }
    }

    private ReadinessCheckItem checkChatProvider() {
        boolean aiEnabled = adminSettingsService == null || adminSettingsService.isAiEnabled();
        AiModelInvoker invoker = aiInvokerProvider != null ? aiInvokerProvider.getIfAvailable() : null;
        if (!aiEnabled) {
            return new ReadinessCheckItem("chat", "对话模型（Chat Provider）", "WARN", 0L,
                "管理员全局 AI 开关已关闭", "如需恢复助教与出题能力，请在下方开启 AI 功能开关");
        }
        if (invoker == null) {
            return new ReadinessCheckItem("chat", "对话模型（Chat Provider）", "WARN", 0L,
                "未加载 AiModelInvoker", "检查 AI 模块配置");
        }
        if (invoker.isMock()) {
            return new ReadinessCheckItem("chat", "对话模型（Chat Provider）", "MOCK", 0L,
                "Mock 模式已启用（无真实大模型计费调用）", "生产部署请关闭 Mock 并配置对话模型密钥");
        }
        boolean ready = invoker.hasChatModel();
        String host = safeHost(chatBaseUrl);
        String detail = ready
            ? ("模型 " + (StringUtils.hasText(chatModelName) ? chatModelName : "default") + (host != null ? " · " + host : ""))
            : "ChatModel 未注入（缺少认证密钥或启用开关）";
        return new ReadinessCheckItem("chat", "对话模型（Chat Provider）", ready ? "READY" : "WARN", 0L,
            detail, ready ? null : "请配置对话模型密钥并开启 Chat 开关");
    }

    private ReadinessCheckItem checkEmbeddingProvider() {
        RagEmbeddingSupport support = embeddingSupportProvider != null ? embeddingSupportProvider.getIfAvailable() : null;
        if (support == null) {
            return new ReadinessCheckItem("embedding", "向量模型（Embedding）", "WARN", 0L,
                "RAG 向量组件未启用（rag.enabled=false）", "设置 RAG_ENABLED=true 启用知识库向量检索");
        }
        if (support.isMock()) {
            return new ReadinessCheckItem("embedding", "向量模型（Embedding）", "MOCK", 0L,
                "RAG Embedding 处于 Mock 模式 · 目标维度 " + support.getEmbeddingDim(),
                "生产环境请配置向量模型密钥与服务地址");
        }
        boolean ready = support.getEmbeddingModel() != null;
        String host = safeHost(embeddingBaseUrl);
        String detail = "模型 " + support.getEmbeddingModelName() + " · 维度 " + support.getEmbeddingDim()
            + (host != null ? " · " + host : "");
        return new ReadinessCheckItem("embedding", "向量模型（Embedding）", ready ? "READY" : "WARN", 0L,
            ready ? detail : "EmbeddingModel Bean 未就绪（" + detail + "）",
            ready ? null : "请检查向量模型开关与访问凭证配置");
    }

    private ReadinessCheckItem checkRerank() {
        String detail = rerankEnabled ? "AI 重排与混合检索已启用" : "仅使用向量/关键词基础排序";
        return new ReadinessCheckItem("rerank", "检索重排（Rerank）", "READY", 0L, detail, null);
    }

    private ReadinessCheckItem checkStorageWritable() {
        long start = System.currentTimeMillis();
        if (!StringUtils.hasText(storageLocalPath)) {
            return new ReadinessCheckItem("storage", "本地文件与配图存储", "WARN", 0L,
                "未显式配置 storage.local-path，使用系统默认路径", null);
        }
        try {
            Path root = Path.of(storageLocalPath).toAbsolutePath().normalize();
            Files.createDirectories(root);
            boolean writable = Files.isWritable(root);
            return new ReadinessCheckItem("storage", "本地文件与配图存储", writable ? "READY" : "DOWN",
                System.currentTimeMillis() - start,
                writable ? ("目录可写：" + root.getFileName()) : "存储目录不可写",
                writable ? null : "请检查 STORAGE_ROOT 目录权限");
        } catch (Exception ex) {
            return new ReadinessCheckItem("storage", "本地文件与配图存储", "DOWN",
                System.currentTimeMillis() - start, "存储路径初始化失败", "请检查 STORAGE_ROOT 路径权限");
        }
    }

    private ReadinessCheckItem checkMailAndTts() {
        boolean smtpConfigured = StringUtils.hasText(mailHost) && StringUtils.hasText(mailUsername);
        String status = smtpConfigured ? "READY" : "WARN";
        String summary = String.format("SMTP：%s · TTS：%s",
            smtpConfigured ? "已配置" : "未配置发件账号",
            ttsEnabled ? "已启用" : "已关闭");
        return new ReadinessCheckItem("messaging", "邮件（SMTP）与语音合成（TTS）", status, 0L, summary,
            smtpConfigured ? null : "如需发送邮件验证码，请配置 MAIL_USERNAME 与 MAIL_PASSWORD");
    }

    private static String safeHost(String url) {
        if (!StringUtils.hasText(url)) {
            return null;
        }
        try {
            URI uri = URI.create(url.trim());
            return uri.getHost();
        } catch (Exception ex) {
            return null;
        }
    }

    public record ReadinessCheckItem(
        String key,
        String label,
        String status,
        long latencyMs,
        String summary,
        String suggestion
    ) {}

    public record ReadinessReport(
        String overallStatus,
        List<ReadinessCheckItem> checks,
        long checkedAtEpochMs
    ) {}
}
