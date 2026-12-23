package com.example.learning.ai;

import com.example.learning.alert.AlertService;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * AI 模型调用基础设施：封装超时保护、Mock 判定、线程池管理及指标/告警集成，
 * 供各子服务复用，避免重复实现底层调用逻辑。
 */
@Slf4j
@Component
public class AiModelInvoker {

    private final ChatModel chatModel;
    private final boolean mock;
    private final boolean modelMissing;
    private final long timeoutMillis;
    private final ExecutorService executorService;
    private AiMetricsService aiMetricsService;
    private AlertService alertService;
    private final AdminSettingsService adminSettingsService;

    public AiModelInvoker(ObjectProvider<ChatModel> chatModelProvider,
                          @Value("${ai.mock-enabled:true}") boolean mock,
                          @Value("${ai.timeout-millis:5000}") long timeoutMillis,
                          AdminSettingsService adminSettingsService) {
        this.chatModel = chatModelProvider.getIfAvailable();
        this.modelMissing = this.chatModel == null;
        this.mock = mock;
        this.timeoutMillis = timeoutMillis;
        this.adminSettingsService = java.util.Objects.requireNonNull(adminSettingsService);
        this.executorService = Executors.newFixedThreadPool(4);
        if (!this.mock && this.modelMissing) {
            log.warn("[AI] ChatModel bean missing while mock mode disabled; AI features will return unavailable errors.");
        }
    }

    @Autowired(required = false)
    public void setAiMetricsService(AiMetricsService aiMetricsService) {
        this.aiMetricsService = aiMetricsService;
        if (aiMetricsService != null) {
            log.info("[AI] Metrics service injected");
        }
    }

    @Autowired(required = false)
    public void setAlertService(AlertService alertService) {
        this.alertService = alertService;
        if (alertService != null) {
            log.info("[AI] Alert service injected");
        }
    }

    /**
     * 应用关闭时释放后台线程池，避免 AI 调用线程阻塞容器退出。
     */
    @PreDestroy
    public void shutdown() {
        executorService.shutdownNow();
    }

    /**
     * 判断当前是否处于 Mock 模式。
     */
    public boolean isMock() {
        return mock;
    }

    /**
     * 判断当前是否注入了真实 ChatModel。
     */
    public boolean hasChatModel() {
        return chatModel != null;
    }

    /**
     * 获取 ChatModel 实例（可能为 null）。
     */
    public ChatModel getChatModel() {
        return chatModel;
    }

    /**
     * 获取超时阈值（毫秒）。
     */
    public long getTimeoutMillis() {
        return timeoutMillis;
    }

    /**
     * 校验模型 Bean 是否已注入，避免在未配置 Spring AI 时继续执行下游逻辑。
     */
    public void ensureModel() {
        adminSettingsService.requireAiEnabled();
        if (chatModel == null) {
            throw new BizException(503, "未配置 AI 模型或 API Key，请先配置后重试");
        }
    }

    /**
     * 校验某项 AI 能力是否处于可用状态。
     * 显式 Mock 模式下由各子服务自行返回稳定的假数据；真实模式下则要求模型已注入。
     */
    public void ensureCapability(String capabilityName) {
        adminSettingsService.requireAiEnabled();
        if (mock) {
            return;
        }
        if (chatModel == null) {
            throw new BizException(503, capabilityName + " 当前未接入真实模型服务");
        }
    }

    /**
     * 通用的超时保护包装：在独立线程池执行模型调用，超过阈值抛出 504 友好异常，并统一拦截底层错误。
     */
    public String callWithTimeout(Callable<String> supplier) {
        return callWithTimeout("general", supplier);
    }

    /**
     * 带场景标识的超时保护包装，用于记录调用指标。
     */
    public String callWithTimeout(String scene, Callable<String> supplier) {
        adminSettingsService.requireAiEnabled();
        long startTime = System.currentTimeMillis();
        boolean success = false;
        String result = null;

        try {
            result = CompletableFuture.supplyAsync(() -> {
                try {
                    adminSettingsService.requireAiEnabled();
                    return supplier.call();
                } catch (Exception e) {
                    throw new java.util.concurrent.CompletionException(e);
                }
            }, executorService).get(timeoutMillis, TimeUnit.MILLISECONDS);
            success = true;
            return result;
        } catch (TimeoutException ex) {
            log.warn("AI 调用超时 {} ms", timeoutMillis);
            throw new BizException(504, "AI 服务响应超时，请稍后再试");
        } catch (Exception ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            log.error("AI 调用失败", cause);

            if (alertService != null) {
                alertService.recordAiError(scene, cause.getMessage());
            }

            if (cause instanceof BizException biz) {
                throw biz;
            }
            if (isAuthFailure(cause)) {
                throw new BizException(503, "AI 提供方鉴权失败，请检查 AI_API_KEY 或 AI_BASE_URL 配置");
            }
            if (isProviderUnavailable(cause)) {
                throw new BizException(503, "AI 提供方当前不可用，请检查网络连通性或 AI_BASE_URL 配置");
            }
            throw new BizException(500, "AI 服务出现错误，请联系管理员");
        } finally {
            long latencyMs = System.currentTimeMillis() - startTime;

            if (aiMetricsService != null) {
                int inputTokens = 0;
                int outputTokens = result != null ? aiMetricsService.estimateTokens(result) : 0;
                aiMetricsService.recordCall(scene, inputTokens, outputTokens, latencyMs, success);
            }

            if (alertService != null && latencyMs > timeoutMillis * 0.8) {
                alertService.recordAiLatency(scene, latencyMs);
            }
        }
    }

    /**
     * 截取文本预览，用于日志输出，最长 120 字符。
     */
    public String preview(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        int maxLength = 120;
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...";
    }

    private boolean isAuthFailure(Throwable throwable) {
        return containsMessage(throwable,
            "authentication",
            "unauthorized",
            "401",
            "invalid api key",
            "invalid_api_key",
            "forbidden",
            "403");
    }

    private boolean isProviderUnavailable(Throwable throwable) {
        return containsMessage(throwable,
            "connection refused",
            "connect timed out",
            "read timed out",
            "timeout",
            "temporarily unavailable",
            "service unavailable",
            "unknownhostexception");
    }

    private boolean containsMessage(Throwable throwable, String... tokens) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String lowered = message.toLowerCase();
                for (String token : tokens) {
                    if (lowered.contains(token)) {
                        return true;
                    }
                }
            }
            current = current.getCause();
        }
        return false;
    }
}
