package com.example.learning.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 根据当前环境自动切换 Spring AI 的自动配置，避免 mock 模式或缺失密钥时在启动阶段直接失败。
 */
public class AiFeatureEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    private static final String PROPERTY_SOURCE_NAME = "aiFeatureAutoToggle";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> overrides = new LinkedHashMap<>();

        if (!hasExplicitProperty(environment,
            "spring.ai.openai.chat.enabled",
            "SPRING_AI_OPENAI_CHAT_ENABLED",
            "SPRING_AI_OPENAI_ENABLED")) {
            boolean mockEnabled = environment.getProperty("ai.mock-enabled", Boolean.class, false);
            boolean chatEnabled = !mockEnabled && hasText(environment, "AI_API_KEY", "spring.ai.openai.api-key");
            if (chatEnabled) {
                overrides.put("spring.ai.openai.chat.enabled", true);
            } else {
                overrides.put("spring.ai.openai.chat.enabled", false);
            }
        }

        if (!hasExplicitProperty(environment,
            "spring.ai.openai.embedding.enabled",
            "SPRING_AI_OPENAI_EMBEDDING_ENABLED")) {
            boolean ragEnabled = environment.getProperty("rag.enabled", Boolean.class, true);
            boolean embeddingEnabled = ragEnabled && canEnableEmbedding(environment);
            if (embeddingEnabled) {
                overrides.put("spring.ai.openai.embedding.enabled", true);
            } else {
                overrides.put("spring.ai.openai.embedding.enabled", false);
            }
        }

        if (!overrides.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource(PROPERTY_SOURCE_NAME, overrides));
        }
    }

    private boolean hasText(ConfigurableEnvironment environment, String... keys) {
        for (String key : keys) {
            if (hasConfiguredValue(environment.getProperty(key))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasExplicitProperty(ConfigurableEnvironment environment, String... keys) {
        for (String key : keys) {
            if (environment.containsProperty(key)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasConfiguredValue(String value) {
        return StringUtils.hasText(value) && !isPlaceholderValue(value);
    }

    private boolean canEnableEmbedding(ConfigurableEnvironment environment) {
        if (hasText(environment, "EMBEDDING_API_KEY", "spring.ai.openai.embedding.api-key")) {
            return true;
        }
        String aiKey = environment.getProperty("AI_API_KEY", environment.getProperty("spring.ai.openai.api-key"));
        if (!hasConfiguredValue(aiKey)) {
            return false;
        }
        String aiBaseUrl = firstNonBlank(
            environment.getProperty("AI_BASE_URL"),
            environment.getProperty("spring.ai.openai.base-url")
        );
        String embeddingBaseUrl = firstNonBlank(
            environment.getProperty("EMBEDDING_BASE_URL"),
            environment.getProperty("spring.ai.openai.embedding.base-url")
        );
        return StringUtils.hasText(aiBaseUrl)
            && StringUtils.hasText(embeddingBaseUrl)
            && aiBaseUrl.trim().equalsIgnoreCase(embeddingBaseUrl.trim());
    }

    private boolean isPlaceholderValue(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase();
        if (!StringUtils.hasText(normalized)) {
            return true;
        }
        if (normalized.contains("placeholder")) {
            return true;
        }
        return normalized.equals("changeme")
            || normalized.equals("change-me")
            || normalized.equals("change_me")
            || normalized.equals("example")
            || normalized.equals("example-key")
            || normalized.equals("test-key")
            || normalized.equals("demo-key")
            || normalized.startsWith("your_")
            || normalized.startsWith("test-")
            || normalized.startsWith("demo-")
            || normalized.startsWith("sk-test");
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return null;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
