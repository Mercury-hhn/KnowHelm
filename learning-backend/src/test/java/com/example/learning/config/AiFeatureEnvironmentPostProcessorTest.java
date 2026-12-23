package com.example.learning.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AiFeatureEnvironmentPostProcessorTest {

    private final AiFeatureEnvironmentPostProcessor processor = new AiFeatureEnvironmentPostProcessor();

    @Test
    void enablesChatWhenMockDisabledAndAiKeyPresent() {
        ConfigurableEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
            "ai.mock-enabled", "false",
            "AI_API_KEY", "chat-key"
        )));

        processor.postProcessEnvironment(environment, new SpringApplication(Object.class));

        assertThat(environment.getProperty("spring.ai.openai.chat.enabled")).isEqualTo("true");
    }

    @Test
    void disablesChatWhenAiKeyLooksLikePlaceholder() {
        ConfigurableEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
            "ai.mock-enabled", "false",
            "AI_API_KEY", "sk-placeholder"
        )));

        processor.postProcessEnvironment(environment, new SpringApplication(Object.class));

        assertThat(environment.getProperty("spring.ai.openai.chat.enabled")).isEqualTo("false");
    }

    @Test
    void keepsEmbeddingDisabledWhenOnlyChatKeyIsConfiguredWithDifferentProvider() {
        ConfigurableEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
            "rag.enabled", "true",
            "AI_API_KEY", "chat-key",
            "AI_BASE_URL", "https://api.deepseek.com",
            "EMBEDDING_BASE_URL", "https://dashscope.aliyuncs.com/compatible-mode"
        )));

        processor.postProcessEnvironment(environment, new SpringApplication(Object.class));

        assertThat(environment.getProperty("spring.ai.openai.embedding.enabled")).isEqualTo("false");
    }

    @Test
    void enablesEmbeddingWhenDedicatedEmbeddingKeyExists() {
        ConfigurableEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
            "rag.enabled", "true",
            "AI_API_KEY", "chat-key",
            "EMBEDDING_API_KEY", "embedding-key"
        )));

        processor.postProcessEnvironment(environment, new SpringApplication(Object.class));

        assertThat(environment.getProperty("spring.ai.openai.embedding.enabled")).isEqualTo("true");
    }

    @Test
    void disablesEmbeddingWhenEmbeddingKeyLooksLikePlaceholder() {
        ConfigurableEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
            "rag.enabled", "true",
            "EMBEDDING_API_KEY", "placeholder-key"
        )));

        processor.postProcessEnvironment(environment, new SpringApplication(Object.class));

        assertThat(environment.getProperty("spring.ai.openai.embedding.enabled")).isEqualTo("false");
    }
}
