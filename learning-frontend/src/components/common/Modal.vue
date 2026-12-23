<template>
  <Teleport to="body">
    <Transition name="modal-fade">
      <div
        v-if="modelValue"
        class="modal-overlay"
        :class="{ 'modal-overlay--center': center }"
        @click="handleOverlayClick"
      >
        <Transition name="modal-scale">
          <div
            v-if="modelValue"
            class="modal-container"
            :class="[sizeClass, { 'modal-container--fullscreen': fullscreen }]"
            role="dialog"
            aria-modal="true"
            @click.stop
          >
            <!-- Header -->
            <div v-if="!hideHeader" class="modal-header">
              <slot name="header">
                <h3 class="modal-title">{{ title }}</h3>
              </slot>
              <button
                v-if="showClose"
                class="modal-close"
                type="button"
                aria-label="Close"
                @click="handleClose"
              >
                <svg width="20" height="20" viewBox="0 0 20 20" fill="none">
                  <path
                    d="M15 5L5 15M5 5l10 10"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                  />
                </svg>
              </button>
            </div>

            <!-- Body -->
            <div class="modal-body" :class="{ 'modal-body--no-padding': noPadding }">
              <slot />
            </div>

            <!-- Footer -->
            <div v-if="!hideFooter && ($slots.footer || showDefaultFooter)" class="modal-footer">
              <slot name="footer">
                <Button variant="ghost" @click="handleCancel">
                  {{ cancelText }}
                </Button>
                <Button variant="primary" :loading="confirmLoading" @click="handleConfirm">
                  {{ confirmText }}
                </Button>
              </slot>
            </div>
          </div>
        </Transition>
      </div>
    </Transition>
  </Teleport>
</template>

<script setup>
import { computed, watch, onMounted, onBeforeUnmount } from "vue";
import Button from "./Button.vue";

const props = defineProps({
  modelValue: {
    type: Boolean,
    required: true,
  },
  title: {
    type: String,
    default: "",
  },
  size: {
    type: String,
    default: "medium",
    validator: (value) => ["small", "medium", "large", "xlarge"].includes(value),
  },
  fullscreen: {
    type: Boolean,
    default: false,
  },
  center: {
    type: Boolean,
    default: true,
  },
  showClose: {
    type: Boolean,
    default: true,
  },
  closeOnClickOverlay: {
    type: Boolean,
    default: true,
  },
  closeOnPressEscape: {
    type: Boolean,
    default: true,
  },
  lockScroll: {
    type: Boolean,
    default: true,
  },
  hideHeader: {
    type: Boolean,
    default: false,
  },
  hideFooter: {
    type: Boolean,
    default: false,
  },
  showDefaultFooter: {
    type: Boolean,
    default: false,
  },
  noPadding: {
    type: Boolean,
    default: false,
  },
  confirmText: {
    type: String,
    default: "确定",
  },
  cancelText: {
    type: String,
    default: "取消",
  },
  confirmLoading: {
    type: Boolean,
    default: false,
  },
});

const emit = defineEmits(["update:modelValue", "close", "confirm", "cancel"]);

const sizeClass = computed(() => `modal-container--${props.size}`);

const handleClose = () => {
  emit("update:modelValue", false);
  emit("close");
};

const handleConfirm = () => {
  emit("confirm");
};

const handleCancel = () => {
  emit("cancel");
  handleClose();
};

const handleOverlayClick = () => {
  if (props.closeOnClickOverlay) {
    handleClose();
  }
};

const handleEscapePress = (event) => {
  if (event.key === "Escape" && props.closeOnPressEscape && props.modelValue) {
    handleClose();
  }
};

watch(
  () => props.modelValue,
  (newValue) => {
    if (props.lockScroll) {
      if (newValue) {
        document.body.style.overflow = "hidden";
      } else {
        document.body.style.overflow = "";
      }
    }
  }
);

onMounted(() => {
  document.addEventListener("keydown", handleEscapePress);
});

onBeforeUnmount(() => {
  document.removeEventListener("keydown", handleEscapePress);
  if (props.lockScroll) {
    document.body.style.overflow = "";
  }
});
</script>

<style scoped>
.modal-overlay {
  position: fixed;
  inset: 0;
  background: rgba(5, 7, 12, 0.75);
  backdrop-filter: blur(4px);
  z-index: var(--z-modal-backdrop);
  overflow-y: auto;
  padding: var(--spacing-6);
  display: flex;
  align-items: flex-start;
  justify-content: center;
}

.modal-overlay--center {
  align-items: center;
}

.modal-container {
  position: relative;
  background: var(--color-surface-1);
  border-radius: var(--radius-3);
  box-shadow: var(--shadow-4);
  border: 1px solid var(--color-border);
  width: 100%;
  max-width: 600px;
  max-height: calc(100vh - var(--spacing-6) * 2);
  display: flex;
  flex-direction: column;
  z-index: var(--z-modal);
  animation: modalSlideUp 0.3s var(--ease-out-quad);
}

@keyframes modalSlideUp {
  from {
    opacity: 0;
    transform: translateY(20px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

/* Sizes */
.modal-container--small {
  max-width: 400px;
}

.modal-container--medium {
  max-width: 600px;
}

.modal-container--large {
  max-width: 800px;
}

.modal-container--xlarge {
  max-width: 1000px;
}

.modal-container--fullscreen {
  max-width: 100%;
  max-height: 100%;
  border-radius: 0;
  height: 100vh;
  margin: 0;
}

/* Header */
.modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--spacing-6);
  border-bottom: 1px solid var(--color-border);
  flex-shrink: 0;
}

.modal-title {
  margin: 0;
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-bold);
  color: var(--color-text-1);
  line-height: var(--line-height-tight);
}

.modal-close {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--color-text-3);
  border-radius: var(--radius-2);
  cursor: pointer;
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
  flex-shrink: 0;
  margin-left: var(--spacing-4);
}

.modal-close:hover {
  background: var(--color-surface-3);
  color: var(--color-text-1);
}

/* Body */
.modal-body {
  flex: 1;
  padding: var(--spacing-6);
  overflow-y: auto;
  color: var(--color-text-2);
  line-height: var(--line-height-relaxed);
}

.modal-body--no-padding {
  padding: 0;
}

/* Footer */
.modal-footer {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--spacing-3);
  padding: var(--spacing-5) var(--spacing-6);
  border-top: 1px solid var(--color-border);
  flex-shrink: 0;
}

/* Transitions */
.modal-fade-enter-active,
.modal-fade-leave-active {
  transition: opacity var(--duration-normal) var(--ease-out-quad);
}

.modal-fade-enter-from,
.modal-fade-leave-to {
  opacity: 0;
}

.modal-scale-enter-active,
.modal-scale-leave-active {
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
}

.modal-scale-enter-from,
.modal-scale-leave-to {
  opacity: 0;
  transform: scale(0.95);
}

/* Responsive */
@media (max-width: 768px) {
  .modal-overlay {
    padding: var(--spacing-4);
  }

  .modal-container {
    max-height: calc(100vh - var(--spacing-4) * 2);
  }

  .modal-header,
  .modal-body,
  .modal-footer {
    padding: var(--spacing-5);
  }

  .modal-title {
    font-size: var(--font-size-lg);
  }
}

@media (max-width: 640px) {
  .modal-overlay {
    padding: 0;
  }

  .modal-container {
    max-width: 100%;
    max-height: 100%;
    height: 100vh;
    border-radius: 0;
  }

  .modal-footer {
    flex-direction: column-reverse;
  }

  .modal-footer :deep(.btn) {
    width: 100%;
  }
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .modal-container {
    animation: none;
  }

  .modal-fade-enter-active,
  .modal-fade-leave-active,
  .modal-scale-enter-active,
  .modal-scale-leave-active {
    transition: none;
  }
}
</style>
