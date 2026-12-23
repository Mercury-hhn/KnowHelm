<template>
  <button
    class="btn"
    :class="[variantClass, sizeClass, shapeClass, {
      'btn--loading': loading,
      'btn--disabled': disabled,
      'btn--block': block,
      'btn--icon-only': iconOnly,
    }]"
    :disabled="disabled || loading"
    :type="nativeType"
    @click="handleClick"
  >
    <span v-if="loading" class="btn-loader">
      <span class="loader-ring"></span>
    </span>
    <span v-if="$slots.icon && !loading" class="btn-icon">
      <slot name="icon" />
    </span>
    <span v-if="!iconOnly" class="btn-content">
      <slot />
    </span>
  </button>
</template>

<script setup>
import { computed } from "vue";

const props = defineProps({
  variant: {
    type: String,
    default: "primary",
    validator: (value) =>
      ["primary", "secondary", "ghost", "danger", "gradient"].includes(value),
  },
  size: {
    type: String,
    default: "medium",
    validator: (value) => ["small", "medium", "large"].includes(value),
  },
  shape: {
    type: String,
    default: "rounded",
    validator: (value) => ["rounded", "pill", "square"].includes(value),
  },
  loading: {
    type: Boolean,
    default: false,
  },
  disabled: {
    type: Boolean,
    default: false,
  },
  block: {
    type: Boolean,
    default: false,
  },
  iconOnly: {
    type: Boolean,
    default: false,
  },
  nativeType: {
    type: String,
    default: "button",
    validator: (value) => ["button", "submit", "reset"].includes(value),
  },
});

const emit = defineEmits(["click"]);

const variantClass = computed(() => `btn--${props.variant}`);
const sizeClass = computed(() => `btn--${props.size}`);
const shapeClass = computed(() => `btn--${props.shape}`);

const handleClick = (event) => {
  if (!props.loading && !props.disabled) {
    emit("click", event);
  }
};
</script>

<style scoped>
.btn {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--spacing-2);
  padding: var(--spacing-3) var(--spacing-5);
  border: none;
  border-radius: var(--radius-2);
  font-family: var(--font-sans);
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  line-height: 1;
  text-decoration: none;
  cursor: pointer;
  user-select: none;
  white-space: nowrap;
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
  overflow: hidden;
}

/* Sizes */
.btn--small {
  padding: var(--spacing-2) var(--spacing-3);
  font-size: var(--font-size-sm);
  gap: var(--spacing-1);
}

.btn--large {
  padding: var(--spacing-4) var(--spacing-6);
  font-size: var(--font-size-lg);
}

/* Icon Only */
.btn--icon-only {
  padding: var(--spacing-3);
  aspect-ratio: 1;
}

.btn--icon-only.btn--small {
  padding: var(--spacing-2);
}

.btn--icon-only.btn--large {
  padding: var(--spacing-4);
}

/* Shapes */
.btn--rounded {
  border-radius: var(--radius-2);
}

.btn--pill {
  border-radius: var(--radius-pill);
}

.btn--square {
  border-radius: 0;
}

/* Block */
.btn--block {
  width: 100%;
}

/* Variants */
.btn--primary {
  background: var(--color-primary);
  color: white;
  box-shadow: 0 2px 8px rgba(59, 109, 255, 0.3);
}

.btn--primary:hover:not(:disabled) {
  background: var(--color-primary-hover);
  box-shadow: 0 4px 16px rgba(59, 109, 255, 0.4);
  transform: translateY(-1px);
}

.btn--primary:active:not(:disabled) {
  background: var(--color-primary-active);
  transform: translateY(0);
}

.btn--secondary {
  background: var(--color-surface-2);
  color: var(--color-text-1);
  border: 1px solid var(--color-border);
}

.btn--secondary:hover:not(:disabled) {
  background: var(--color-surface-3);
  border-color: var(--color-primary);
  transform: translateY(-1px);
}

.btn--ghost {
  background: transparent;
  color: var(--color-text-1);
}

.btn--ghost:hover:not(:disabled) {
  background: var(--color-surface-2);
}

.btn--danger {
  background: var(--color-error);
  color: white;
  box-shadow: 0 2px 8px rgba(248, 113, 113, 0.3);
}

.btn--danger:hover:not(:disabled) {
  background: #f77171;
  box-shadow: 0 4px 16px rgba(248, 113, 113, 0.4);
  transform: translateY(-1px);
}

.btn--gradient {
  background: var(--gradient-primary);
  color: white;
  box-shadow: 0 2px 12px rgba(59, 109, 255, 0.4);
}

.btn--gradient:hover:not(:disabled) {
  box-shadow: 0 4px 20px rgba(59, 109, 255, 0.5);
  transform: translateY(-1px);
}

.btn--gradient::before {
  content: "";
  position: absolute;
  inset: 0;
  background: linear-gradient(135deg, #5485ff 0%, #3b6dff 100%);
  opacity: 0;
  transition: opacity var(--duration-normal) var(--ease-out-quad);
}

.btn--gradient:hover:not(:disabled)::before {
  opacity: 1;
}

/* Loading State */
.btn--loading {
  pointer-events: none;
  opacity: 0.7;
}

.btn-loader {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
}

.loader-ring {
  width: 16px;
  height: 16px;
  border: 2px solid transparent;
  border-top-color: currentColor;
  border-radius: var(--radius-circle);
  animation: spin 0.6s linear infinite;
}

.btn--small .loader-ring {
  width: 14px;
  height: 14px;
  border-width: 2px;
}

.btn--large .loader-ring {
  width: 20px;
  height: 20px;
  border-width: 3px;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.btn--loading .btn-content,
.btn--loading .btn-icon {
  opacity: 0;
}

/* Disabled State */
.btn--disabled,
.btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
  pointer-events: none;
}

/* Icon */
.btn-icon {
  display: flex;
  align-items: center;
  font-size: 1.2em;
}

/* Focus */
.btn:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

/* Ripple Effect */
.btn::after {
  content: "";
  position: absolute;
  inset: 0;
  background: radial-gradient(circle, rgba(255, 255, 255, 0.3) 0%, transparent 70%);
  opacity: 0;
  transform: scale(0.95);
  transition: transform var(--duration-fast), opacity var(--duration-fast);
}

.btn:active:not(:disabled)::after {
  transform: scale(1);
  opacity: 1;
  transition: none;
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .btn {
    transition: none;
  }

  .btn:hover:not(:disabled) {
    transform: none;
  }

  .btn::after {
    display: none;
  }
}
</style>
