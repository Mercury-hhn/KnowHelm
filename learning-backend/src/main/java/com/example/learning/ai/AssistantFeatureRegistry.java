package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "assistant.features")
public class AssistantFeatureRegistry {

    public static final int FEATURE_DISABLED_CODE = 403;

    private boolean workspace = true;
    private boolean context = true;
    private boolean activity = true;
    private boolean save = true;
    private Memory memory = new Memory();

    public AssistantFeatureSnapshot snapshot() {
        return new AssistantFeatureSnapshot(
            workspace,
            context,
            activity,
            save,
            new MemoryFeatureSnapshot(memory.enabled, memory.suggestions, memory.application)
        );
    }

    public void requireWorkspaceWrite() {
        require(workspace, "workspace");
    }

    public void requireContextWrite() {
        require(context, "context");
    }

    public void requireSaveWrite() {
        require(save, "save");
    }

    public void requireMemoryWrite() {
        require(memory.enabled, "memory");
    }

    public void requireMemorySuggestions() {
        require(memory.enabled && memory.suggestions, "memory.suggestions");
    }

    public boolean isMemoryApplicationEnabled() {
        return memory.enabled && memory.application;
    }

    private void require(boolean enabled, String feature) {
        if (!enabled) {
            throw new BizException(FEATURE_DISABLED_CODE, "AI_ASSISTANT_FEATURE_DISABLED:" + feature);
        }
    }

    public boolean isWorkspace() {
        return workspace;
    }

    public void setWorkspace(boolean workspace) {
        this.workspace = workspace;
    }

    public boolean isContext() {
        return context;
    }

    public void setContext(boolean context) {
        this.context = context;
    }

    public boolean isActivity() {
        return activity;
    }

    public void setActivity(boolean activity) {
        this.activity = activity;
    }

    public boolean isSave() {
        return save;
    }

    public void setSave(boolean save) {
        this.save = save;
    }

    public Memory getMemory() {
        return memory;
    }

    public void setMemory(Memory memory) {
        this.memory = memory == null ? new Memory() : memory;
    }

    public static class Memory {
        private boolean enabled = true;
        private boolean suggestions = true;
        private boolean application = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isSuggestions() {
            return suggestions;
        }

        public void setSuggestions(boolean suggestions) {
            this.suggestions = suggestions;
        }

        public boolean isApplication() {
            return application;
        }

        public void setApplication(boolean application) {
            this.application = application;
        }
    }

    public record AssistantFeatureSnapshot(
        boolean workspace,
        boolean context,
        boolean activity,
        boolean save,
        MemoryFeatureSnapshot memory
    ) {}

    public record MemoryFeatureSnapshot(
        boolean enabled,
        boolean suggestions,
        boolean application
    ) {}
}
