<template>
  <div class="task-state-panel" :class="[`task-state-panel--${tone}`]">
    <div class="task-state-panel__icon">
      <component :is="resolvedIcon" :size="22" />
    </div>
    <div class="task-state-panel__copy">
      <strong>{{ title }}</strong>
      <p>{{ description }}</p>
    </div>
    <div
      v-if="primaryLabel || secondaryLabel"
      class="task-state-panel__actions"
    >
      <button
        v-if="primaryLabel"
        type="button"
        class="task-state-panel__btn task-state-panel__btn--primary"
        @click="$emit('primary')"
      >
        {{ primaryLabel }}
      </button>
      <button
        v-if="secondaryLabel"
        type="button"
        class="task-state-panel__btn task-state-panel__btn--secondary"
        @click="$emit('secondary')"
      >
        {{ secondaryLabel }}
      </button>
    </div>
  </div>
</template>

<script setup>
import { computed } from "vue";
import { AlertTriangle, FileSearch, ListTodo } from "lucide-vue-next";

const props = defineProps({
  title: {
    type: String,
    required: true,
  },
  description: {
    type: String,
    required: true,
  },
  tone: {
    type: String,
    default: "default",
  },
  icon: {
    type: String,
    default: "list",
  },
  primaryLabel: {
    type: String,
    default: "",
  },
  secondaryLabel: {
    type: String,
    default: "",
  },
});

defineEmits(["primary", "secondary"]);

const iconMap = {
  alert: AlertTriangle,
  search: FileSearch,
  list: ListTodo,
};

const resolvedIcon = computed(() => iconMap[props.icon] || ListTodo);
</script>

<style scoped>
.task-state-panel {
  display: grid;
  gap: 16px;
  padding: 24px;
  border-radius: var(--radius-md);
  border: 1px solid rgba(99, 125, 149, 0.14);
  background: linear-gradient(
    180deg,
    rgba(255, 255, 255, 0.98) 0%,
    rgba(247, 251, 255, 0.94) 100%
  );
  text-align: left;
}

.task-state-panel--error {
  border-color: rgba(212, 84, 80, 0.18);
  background: linear-gradient(
    180deg,
    rgba(255, 250, 250, 0.98) 0%,
    rgba(253, 245, 245, 0.94) 100%
  );
}

.task-state-panel__icon {
  width: 44px;
  height: 44px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary);
}

.task-state-panel--error .task-state-panel__icon {
  background: rgba(var(--color-danger-rgb), 0.12);
  color: var(--color-danger);
}

.task-state-panel__copy {
  display: grid;
  gap: 8px;
}

.task-state-panel__copy strong {
  color: var(--color-text);
  font-size: 1rem;
}

.task-state-panel__copy p {
  margin: 0;
  color: var(--color-text-secondary);
  line-height: 1.65;
}

.task-state-panel__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.task-state-panel__btn {
  min-height: 44px;
  padding: 0 16px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 999px;
  border: 1px solid rgba(99, 125, 149, 0.16);
  background: var(--surface-1);
  color: var(--color-text);
  font: inherit;
  font-size: 0.92rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    transform var(--transition-fast),
    border-color var(--transition-fast),
    box-shadow var(--transition-fast);
}

.task-state-panel__btn:hover {
  transform: translateY(-1px);
  border-color: rgba(var(--color-primary-rgb), 0.2);
  box-shadow: 0 10px 18px rgba(15, 23, 34, 0.06);
}

.task-state-panel__btn--primary {
  background: linear-gradient(
    180deg,
    rgba(28, 90, 143, 0.96) 0%,
    rgba(24, 70, 110, 0.96) 100%
  );
  border-color: transparent;
  color: #fff;
}

[data-theme="dark"] .task-state-panel {
  background: linear-gradient(
    180deg,
    rgba(35, 39, 47, 0.98) 0%,
    rgba(28, 31, 39, 0.96) 100%
  );
  border-color: rgba(110, 143, 186, 0.16);
}

[data-theme="dark"] .task-state-panel--error {
  background: linear-gradient(
    180deg,
    rgba(55, 34, 38, 0.96) 0%,
    rgba(42, 28, 32, 0.94) 100%
  );
  border-color: rgba(214, 111, 106, 0.18);
}

[data-theme="dark"] .task-state-panel__copy strong {
  color: rgba(242, 248, 255, 0.94);
}

[data-theme="dark"] .task-state-panel__copy p {
  color: rgba(201, 217, 235, 0.76);
}

[data-theme="dark"] .task-state-panel__btn {
  background: rgba(41, 48, 56, 0.94);
  border-color: rgba(110, 143, 186, 0.16);
  color: rgba(242, 248, 255, 0.94);
}

@media (max-width: 640px) {
  .task-state-panel {
    padding: 18px;
  }

  .task-state-panel__actions {
    flex-direction: column;
  }

  .task-state-panel__btn {
    width: 100%;
    justify-content: center;
  }
}
</style>
