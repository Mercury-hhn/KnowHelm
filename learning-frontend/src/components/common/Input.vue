<template>
  <div class="input-wrapper" :class="{ 'input-wrapper--focused': isFocused, 'input-wrapper--error': error }">
    <label v-if="label" class="input-label" :for="inputId">
      {{ label }}
      <span v-if="required" class="input-required">*</span>
    </label>

    <div class="input-container" :class="[sizeClass, { 'input-container--disabled': disabled }]">
      <span v-if="$slots.prefix" class="input-prefix">
        <slot name="prefix" />
      </span>

      <input
        :id="inputId"
        ref="inputRef"
        class="input-field"
        :type="type"
        :value="modelValue"
        :placeholder="placeholder"
        :disabled="disabled"
        :readonly="readonly"
        :maxlength="maxlength"
        :autocomplete="autocomplete"
        @input="handleInput"
        @focus="handleFocus"
        @blur="handleBlur"
        @change="handleChange"
      />

      <span v-if="$slots.suffix || clearable || showPasswordToggle" class="input-suffix">
        <button
          v-if="clearable && modelValue"
          type="button"
          class="input-clear"
          @click="handleClear"
        >
          <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
            <path d="M12 4L4 12M4 4l8 8" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
          </svg>
        </button>
        <button
          v-if="showPasswordToggle"
          type="button"
          class="input-password-toggle"
          @click="togglePasswordVisibility"
        >
          <svg v-if="isPasswordVisible" width="16" height="16" viewBox="0 0 16 16" fill="none">
            <path d="M8 3C4.5 3 1.73 5.11 1 8c.73 2.89 3.5 5 7 5s6.27-2.11 7-5c-.73-2.89-3.5-5-7-5z" stroke="currentColor" stroke-width="1.5"/>
            <circle cx="8" cy="8" r="2" stroke="currentColor" stroke-width="1.5"/>
          </svg>
          <svg v-else width="16" height="16" viewBox="0 0 16 16" fill="none">
            <path d="M6.5 6.5l3 3M2 2l12 12M4 8c0-2 2-4 4-4" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/>
          </svg>
        </button>
        <slot name="suffix" />
      </span>
    </div>

    <div v-if="error || hint || showCount" class="input-footer">
      <p v-if="error" class="input-error">{{ error }}</p>
      <p v-else-if="hint" class="input-hint">{{ hint }}</p>
      <span v-if="showCount && maxlength" class="input-count">
        {{ (modelValue?.length || 0) }} / {{ maxlength }}
      </span>
    </div>
  </div>
</template>

<script setup>
import { ref, computed } from "vue";

const props = defineProps({
  modelValue: {
    type: [String, Number],
    default: "",
  },
  type: {
    type: String,
    default: "text",
  },
  label: {
    type: String,
    default: "",
  },
  placeholder: {
    type: String,
    default: "",
  },
  size: {
    type: String,
    default: "medium",
    validator: (value) => ["small", "medium", "large"].includes(value),
  },
  disabled: {
    type: Boolean,
    default: false,
  },
  readonly: {
    type: Boolean,
    default: false,
  },
  required: {
    type: Boolean,
    default: false,
  },
  clearable: {
    type: Boolean,
    default: false,
  },
  maxlength: {
    type: Number,
    default: undefined,
  },
  showCount: {
    type: Boolean,
    default: false,
  },
  error: {
    type: String,
    default: "",
  },
  hint: {
    type: String,
    default: "",
  },
  autocomplete: {
    type: String,
    default: "off",
  },
});

const emit = defineEmits(["update:modelValue", "focus", "blur", "change", "clear"]);

const inputRef = ref(null);
const isFocused = ref(false);
const isPasswordVisible = ref(false);

const inputId = computed(() => `input-${Math.random().toString(36).substr(2, 9)}`);
const sizeClass = computed(() => `input-container--${props.size}`);
const showPasswordToggle = computed(() => props.type === "password");

const handleInput = (event) => {
  emit("update:modelValue", event.target.value);
};

const handleFocus = (event) => {
  isFocused.value = true;
  emit("focus", event);
};

const handleBlur = (event) => {
  isFocused.value = false;
  emit("blur", event);
};

const handleChange = (event) => {
  emit("change", event.target.value);
};

const handleClear = () => {
  emit("update:modelValue", "");
  emit("clear");
  inputRef.value?.focus();
};

const togglePasswordVisibility = () => {
  isPasswordVisible.value = !isPasswordVisible.value;
  inputRef.value.type = isPasswordVisible.value ? "text" : "password";
};

defineExpose({
  focus: () => inputRef.value?.focus(),
  blur: () => inputRef.value?.blur(),
});
</script>

<style scoped>
.input-wrapper {
  width: 100%;
}

.input-label {
  display: block;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  color: var(--color-text-2);
  margin-bottom: var(--spacing-2);
}

.input-required {
  color: var(--color-error);
  margin-left: 2px;
}

.input-container {
  position: relative;
  display: flex;
  align-items: center;
  background: var(--color-surface-2);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2);
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
  overflow: hidden;
}

.input-container--small {
  padding: var(--spacing-2) var(--spacing-3);
}

.input-container--medium {
  padding: var(--spacing-3) var(--spacing-4);
}

.input-container--large {
  padding: var(--spacing-4) var(--spacing-5);
}

.input-wrapper--focused .input-container {
  background: var(--color-surface-1);
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px rgba(59, 109, 255, 0.1);
}

.input-wrapper--error .input-container {
  border-color: var(--color-error);
}

.input-wrapper--error.input-wrapper--focused .input-container {
  box-shadow: 0 0 0 3px rgba(248, 113, 113, 0.1);
}

.input-container--disabled {
  opacity: 0.5;
  cursor: not-allowed;
  background: var(--color-surface-3);
}

.input-field {
  flex: 1;
  width: 100%;
  border: none;
  background: transparent;
  font-family: var(--font-sans);
  font-size: var(--font-size-base);
  color: var(--color-text-1);
  outline: none;
}

.input-container--small .input-field {
  font-size: var(--font-size-sm);
}

.input-container--large .input-field {
  font-size: var(--font-size-lg);
}

.input-field::placeholder {
  color: var(--color-text-4);
}

.input-field:disabled {
  cursor: not-allowed;
}

.input-prefix,
.input-suffix {
  display: flex;
  align-items: center;
  gap: var(--spacing-2);
  color: var(--color-text-3);
  flex-shrink: 0;
}

.input-prefix {
  margin-right: var(--spacing-2);
}

.input-suffix {
  margin-left: var(--spacing-2);
}

.input-clear,
.input-password-toggle {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 2px;
  border: none;
  background: transparent;
  color: var(--color-text-3);
  cursor: pointer;
  border-radius: var(--radius-1);
  transition: background-color var(--duration-fast) var(--ease-out-quad), border-color var(--duration-fast) var(--ease-out-quad), color var(--duration-fast) var(--ease-out-quad), opacity var(--duration-fast) var(--ease-out-quad), transform var(--duration-fast) var(--ease-out-quad), box-shadow var(--duration-fast) var(--ease-out-quad);
}

.input-clear:hover,
.input-password-toggle:hover {
  color: var(--color-text-1);
  background: var(--color-surface-3);
}

.input-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: var(--spacing-2);
  gap: var(--spacing-2);
}

.input-error,
.input-hint {
  flex: 1;
  margin: 0;
  font-size: var(--font-size-xs);
  line-height: 1.4;
}

.input-error {
  color: var(--color-error);
}

.input-hint {
  color: var(--color-text-3);
}

.input-count {
  flex-shrink: 0;
  font-size: var(--font-size-xs);
  color: var(--color-text-4);
  font-variant-numeric: tabular-nums;
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .input-container {
    transition: none;
  }
}
</style>
