package com.example.learning.ai;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssistantFeatureRegistryTest {

    @Test
    void defaultsAllAssistantSurfacesOn() {
        AssistantFeatureRegistry registry = new AssistantFeatureRegistry();

        AssistantFeatureRegistry.AssistantFeatureSnapshot snapshot = registry.snapshot();

        assertThat(snapshot.workspace()).isTrue();
        assertThat(snapshot.context()).isTrue();
        assertThat(snapshot.activity()).isTrue();
        assertThat(snapshot.save()).isTrue();
        assertThat(snapshot.memory().enabled()).isTrue();
        assertThat(snapshot.memory().suggestions()).isTrue();
        assertThat(snapshot.memory().application()).isTrue();
    }

    @Test
    void bindsWorkspaceContextSaveActivityAndMemorySwitches() {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("assistant.features.workspace", "false")
            .withProperty("assistant.features.context", "false")
            .withProperty("assistant.features.activity", "false")
            .withProperty("assistant.features.save", "false")
            .withProperty("assistant.features.memory.enabled", "false")
            .withProperty("assistant.features.memory.suggestions", "false")
            .withProperty("assistant.features.memory.application", "false");
        AssistantFeatureRegistry registry = Binder.get(environment)
            .bind("assistant.features", Bindable.of(AssistantFeatureRegistry.class))
            .orElseThrow(IllegalStateException::new);

        AssistantFeatureRegistry.AssistantFeatureSnapshot snapshot = registry.snapshot();

        assertThat(snapshot.workspace()).isFalse();
        assertThat(snapshot.context()).isFalse();
        assertThat(snapshot.activity()).isFalse();
        assertThat(snapshot.save()).isFalse();
        assertThat(snapshot.memory().enabled()).isFalse();
        assertThat(snapshot.memory().suggestions()).isFalse();
        assertThat(snapshot.memory().application()).isFalse();
        assertThatThrownBy(registry::requireWorkspaceWrite)
            .hasMessage("AI_ASSISTANT_FEATURE_DISABLED:workspace");
    }
}
