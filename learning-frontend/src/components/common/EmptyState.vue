<template>
  <div class="empty-state" :class="sizeClass">
    <div class="empty-icon">
      <component :is="iconComponent" :size="iconSize" :stroke-width="1.5" />
    </div>
    <h3 class="empty-title">{{ title }}</h3>
    <p v-if="description" class="empty-description">{{ description }}</p>
    <div v-if="$slots.action || action" class="empty-action">
      <slot name="action">
        <button
          v-if="action"
          class="empty-button"
          @click="$emit('action')"
        >
          {{ actionText }}
        </button>
      </slot>
    </div>
  </div>
</template>

<script setup>
import { computed } from "vue";
import {
  Inbox,
  FileX,
  SearchX,
  FolderOpen,
  AlertCircle,
  PackageOpen,
  BookX,
  CalendarX,
  MessageSquareOff,
  ClipboardX,
} from "lucide-vue-next";

const props = defineProps({
  type: {
    type: String,
    default: "default",
    validator: (value) =>
      [
        "default",
        "search",
        "folder",
        "error",
        "package",
        "course",
        "calendar",
        "discussion",
        "assignment",
      ].includes(value),
  },
  title: {
    type: String,
    default: "暂无数据",
  },
  description: {
    type: String,
    default: "",
  },
  action: {
    type: Boolean,
    default: false,
  },
  actionText: {
    type: String,
    default: "刷新",
  },
  size: {
    type: String,
    default: "medium",
    validator: (value) => ["small", "medium", "large"].includes(value),
  },
});

defineEmits(["action"]);

const iconMap = {
  default: Inbox,
  search: SearchX,
  folder: FolderOpen,
  error: AlertCircle,
  package: PackageOpen,
  course: BookX,
  calendar: CalendarX,
  discussion: MessageSquareOff,
  assignment: ClipboardX,
};

const iconComponent = computed(() => iconMap[props.type] || Inbox);

const iconSize = computed(() => {
  const sizeMap = {
    small: 48,
    medium: 64,
    large: 80,
  };
  return sizeMap[props.size];
});

const sizeClass = computed(() => `empty-state--${props.size}`);
</script>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: var(--spacing-8) var(--spacing-6);
  color: var(--color-text-3);
}

.empty-state--small {
  padding: var(--spacing-6) var(--spacing-4);
}

.empty-state--large {
  padding: var(--spacing-10) var(--spacing-8);
}

.empty-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 120px;
  height: 120px;
  border-radius: var(--radius-circle);
  background: var(--color-surface-2);
  border: 2px dashed var(--color-border);
  margin-bottom: var(--spacing-5);
  color: var(--color-text-4);
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
}

.empty-state--small .empty-icon {
  width: 80px;
  height: 80px;
  margin-bottom: var(--spacing-4);
}

.empty-state--large .empty-icon {
  width: 160px;
  height: 160px;
  margin-bottom: var(--spacing-6);
}

.empty-state:hover .empty-icon {
  background: var(--color-surface-3);
  border-color: var(--color-primary);
  color: var(--color-primary);
  transform: scale(1.05);
}

.empty-title {
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  color: var(--color-text-2);
  margin: 0 0 var(--spacing-3) 0;
  line-height: var(--line-height-tight);
}

.empty-state--small .empty-title {
  font-size: var(--font-size-base);
}

.empty-state--large .empty-title {
  font-size: var(--font-size-xl);
}

.empty-description {
  font-size: var(--font-size-sm);
  color: var(--color-text-3);
  margin: 0 0 var(--spacing-5) 0;
  max-width: 400px;
  line-height: var(--line-height-relaxed);
}

.empty-state--small .empty-description {
  font-size: var(--font-size-xs);
  margin-bottom: var(--spacing-4);
}

.empty-state--large .empty-description {
  font-size: var(--font-size-base);
  margin-bottom: var(--spacing-6);
  max-width: 500px;
}

.empty-action {
  margin-top: var(--spacing-2);
}

.empty-button {
  padding: var(--spacing-3) var(--spacing-6);
  border-radius: var(--radius-pill);
  border: 1px solid var(--color-border);
  background: var(--color-surface-2);
  color: var(--color-text-1);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  cursor: pointer;
  transition: background-color var(--duration-fast) var(--ease-out-quad), border-color var(--duration-fast) var(--ease-out-quad), color var(--duration-fast) var(--ease-out-quad), opacity var(--duration-fast) var(--ease-out-quad), transform var(--duration-fast) var(--ease-out-quad), box-shadow var(--duration-fast) var(--ease-out-quad);
}

.empty-button:hover {
  background: var(--color-surface-3);
  border-color: var(--color-primary);
  color: var(--color-primary);
  transform: translateY(-2px);
  box-shadow: var(--shadow-2);
}

.empty-button:active {
  transform: translateY(0);
}

/* Responsive */
@media (max-width: 640px) {
  .empty-state {
    padding: var(--spacing-6) var(--spacing-4);
  }

  .empty-icon {
    width: 100px;
    height: 100px;
  }

  .empty-title {
    font-size: var(--font-size-base);
  }

  .empty-description {
    font-size: var(--font-size-xs);
  }
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .empty-icon,
  .empty-button {
    transition: none;
  }

  .empty-state:hover .empty-icon,
  .empty-button:hover {
    transform: none;
  }
}
</style>
