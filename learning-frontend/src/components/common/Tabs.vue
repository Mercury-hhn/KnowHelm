<template>
  <div class="tabs" :class="`tabs--${variant}`">
    <div class="tabs-header" role="tablist">
      <button
        v-for="tab in tabs"
        :key="tab.value"
        class="tab-button"
        :class="{ 'tab-button--active': modelValue === tab.value }"
        :aria-selected="modelValue === tab.value"
        :aria-controls="`panel-${tab.value}`"
        role="tab"
        @click="handleTabClick(tab.value)"
      >
        <component v-if="tab.icon" :is="tab.icon" class="tab-icon" />
        <span class="tab-label">{{ tab.label }}</span>
        <span v-if="tab.badge" class="tab-badge">{{ tab.badge }}</span>
      </button>
      <div
        v-if="variant === 'line'"
        class="tab-indicator"
        :style="indicatorStyle"
      ></div>
    </div>

    <div class="tabs-content">
      <slot></slot>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch, nextTick, onMounted } from "vue";

const props = defineProps({
  modelValue: {
    type: [String, Number],
    required: true,
  },
  tabs: {
    type: Array,
    required: true,
  },
  variant: {
    type: String,
    default: "line",
    validator: (value) => ["line", "pills", "underline"].includes(value),
  },
});

const emit = defineEmits(["update:modelValue", "change"]);

const indicatorStyle = ref({});
const tabsHeaderRef = ref(null);

const handleTabClick = (value) => {
  emit("update:modelValue", value);
  emit("change", value);
};

const updateIndicator = () => {
  if (props.variant !== "line") return;

  nextTick(() => {
    const activeButton = document.querySelector(".tab-button--active");
    if (!activeButton) return;

    const rect = activeButton.getBoundingClientRect();
    const parentRect = activeButton.parentElement?.getBoundingClientRect();

    if (parentRect) {
      indicatorStyle.value = {
        width: `${rect.width}px`,
        transform: `translateX(${rect.left - parentRect.left}px)`,
      };
    }
  });
};

watch(() => props.modelValue, updateIndicator);

onMounted(() => {
  updateIndicator();
  window.addEventListener("resize", updateIndicator);
});
</script>

<style scoped>
.tabs {
  display: flex;
  flex-direction: column;
  gap: var(--spacing-4);
}

.tabs-header {
  position: relative;
  display: flex;
  gap: var(--spacing-1);
  border-bottom: 1px solid var(--color-border);
  overflow-x: auto;
  scrollbar-width: none;
}

.tabs-header::-webkit-scrollbar {
  display: none;
}

.tabs--pills .tabs-header {
  border-bottom: none;
  background: var(--color-surface-2);
  padding: var(--spacing-1);
  border-radius: var(--radius-2);
}

.tab-button {
  position: relative;
  display: flex;
  align-items: center;
  gap: var(--spacing-2);
  padding: var(--spacing-3) var(--spacing-4);
  background: transparent;
  border: none;
  color: var(--color-text-3);
  font-size: var(--font-size-sm);
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color var(--duration-fast) var(--ease-out-quad), border-color var(--duration-fast) var(--ease-out-quad), color var(--duration-fast) var(--ease-out-quad), opacity var(--duration-fast) var(--ease-out-quad), transform var(--duration-fast) var(--ease-out-quad), box-shadow var(--duration-fast) var(--ease-out-quad);
  border-radius: var(--radius-2);
}

.tab-button:hover {
  color: var(--color-text-1);
  background: var(--color-surface-2);
}

.tab-button:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: -2px;
}

/* Line variant */
.tabs--line .tab-button {
  border-radius: 0;
  margin-bottom: -1px;
}

.tabs--line .tab-button--active {
  color: var(--color-primary);
}

.tab-indicator {
  position: absolute;
  bottom: 0;
  left: 0;
  height: 2px;
  background: var(--color-primary);
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
  border-radius: 2px 2px 0 0;
}

/* Pills variant */
.tabs--pills .tab-button--active {
  background: var(--color-primary);
  color: white;
}

/* Underline variant */
.tabs--underline .tab-button {
  border-bottom: 2px solid transparent;
  border-radius: 0;
}

.tabs--underline .tab-button--active {
  color: var(--color-primary);
  border-bottom-color: var(--color-primary);
}

.tab-icon {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
}

.tab-label {
  flex-shrink: 0;
}

.tab-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  background: var(--color-surface-4);
  color: var(--color-text-3);
  font-size: 11px;
  font-weight: 600;
  border-radius: var(--radius-pill);
  transition: background-color var(--duration-fast) var(--ease-out-quad), border-color var(--duration-fast) var(--ease-out-quad), color var(--duration-fast) var(--ease-out-quad), opacity var(--duration-fast) var(--ease-out-quad), transform var(--duration-fast) var(--ease-out-quad), box-shadow var(--duration-fast) var(--ease-out-quad);
}

.tab-button--active .tab-badge {
  background: rgba(255, 255, 255, 0.2);
  color: white;
}

.tabs--line .tab-button--active .tab-badge,
.tabs--underline .tab-button--active .tab-badge {
  background: var(--color-primary-light);
  color: var(--color-primary);
}

.tabs-content {
  animation: fadeIn var(--duration-fast) var(--ease-out-quad);
}

@keyframes fadeIn {
  from {
    opacity: 0;
    transform: translateY(4px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

/* Responsive */
@media (max-width: 640px) {
  .tabs-header {
    gap: 0;
  }

  .tab-button {
    padding: var(--spacing-2) var(--spacing-3);
    font-size: var(--font-size-xs);
  }
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .tab-button,
  .tab-indicator,
  .tabs-content {
    animation: none;
    transition: none;
  }
}
</style>
