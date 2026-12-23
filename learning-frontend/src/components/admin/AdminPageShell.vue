<template>
  <section class="admin-page-shell" :class="{ 'is-compact': props.compact }">
    <header class="shell-hero">
      <div class="shell-copy">
        <h1 class="shell-title">{{ props.title }}</h1>
        <p v-if="props.description" class="shell-description">
          {{ props.description }}
        </p>
      </div>
      <div
        v-if="slots.actions || hasBadge || hasHighlights || props.note"
        class="shell-meta"
      >
        <div v-if="hasBadge && !props.compact" class="shell-badge">
          {{ props.badge }}
        </div>
        <div v-if="hasHighlights" class="shell-highlights">
          <span v-for="item in props.highlights" :key="item" class="shell-chip">
            {{ item }}
          </span>
        </div>
        <p v-if="props.note" class="shell-note">
          {{ props.note }}
        </p>
        <div class="shell-actions">
          <slot name="actions" />
        </div>
      </div>
    </header>
    <div class="shell-body">
      <slot />
    </div>
  </section>
</template>

<script setup>
import { computed, useSlots } from "vue";

const slots = useSlots();
const props = defineProps({
  kicker: {
    type: String,
    default: "",
  },
  title: {
    type: String,
    required: true,
  },
  description: {
    type: String,
    default: "",
  },
  badge: {
    type: String,
    default: "",
  },
  compact: {
    type: Boolean,
    default: false,
  },
  highlights: {
    type: Array,
    default: () => [],
  },
  note: {
    type: String,
    default: "",
  },
});

const hasBadge = computed(() => Boolean(props.badge));
const hasHighlights = computed(
  () => Array.isArray(props.highlights) && props.highlights.length > 0,
);
</script>

<style scoped>
.admin-page-shell {
  display: flex;
  flex-direction: column;
  gap: 16px;
  --admin-panel-border: var(--border-default);
  --admin-panel-border-strong: var(--border-strong);
  --admin-panel-bg: var(--surface-1);
  --admin-panel-bg-soft: var(--surface-2);
  --admin-panel-bg-strong: var(--surface-3);
  --admin-panel-shadow: var(--shadow-1);
  --admin-chip-bg: var(--color-primary-soft);
  --admin-chip-text: var(--color-primary);
  --admin-muted-text: var(--text-tertiary);
  --admin-code-bg: rgba(12, 20, 31, 0.96);
  --admin-control-height: 44px;
  --admin-control-radius: var(--radius-md);
}

.shell-hero {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  justify-content: space-between;
  align-items: end;
  gap: 16px;
  padding: 16px 4px;
  border-radius: 0;
  border: 0;
  border-bottom: 1px solid var(--border-default);
  background: transparent;
  box-shadow: none;
}

.shell-copy {
  max-width: 680px;
}

.shell-kicker {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--font-size-2xs);
  font-weight: 600;
  letter-spacing: 0.02em;
  text-transform: none;
  color: var(--color-seal);
}

.shell-title {
  margin: 4px 0 4px;
  font-family: var(--font-serif);
  font-size: 1.625rem;
  font-weight: 600;
  letter-spacing: -0.015em;
  line-height: 1.25;
  text-wrap: balance;
  color: var(--text-primary);
}

.shell-description {
  margin: 0;
  max-width: 56ch;
  color: var(--text-secondary);
  line-height: 1.55;
  font-size: 0.875rem;
}

.shell-meta {
  display: flex;
  flex-direction: row;
  gap: 8px;
  align-items: flex-end;
  justify-content: flex-end;
  flex-wrap: wrap;
  min-width: min(280px, 30vw);
}

.shell-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}

.shell-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 36px;
  padding: 0 12px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.08);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary);
  font-size: 0.75rem;
  font-weight: 600;
}

.shell-highlights {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: flex-end;
}

.shell-note {
  margin: 0;
  max-width: min(34vw, 330px);
  color: var(--color-text-secondary);
  font-size: 0.75rem;
  line-height: 1.4;
  text-align: right;
}

.shell-chip {
  display: inline-flex;
  align-items: center;
  min-height: 34px;
  padding: 0 12px;
  border-radius: 999px;
  background: rgba(var(--color-accent-rgb), 0.1);
  color: var(--color-accent-dark);
  font-size: 0.75rem;
  font-weight: 600;
}

.shell-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.is-compact .shell-hero {
  grid-template-columns: minmax(0, 1fr) auto;
  padding: 20px 4px;
  gap: 16px;
}

.is-compact .shell-title {
  font-size: 1.5rem;
  line-height: 1.35;
  text-wrap: balance;
}

.is-compact .shell-description {
  font-size: 0.875rem;
  line-height: 1.6;
}

.is-compact .shell-meta {
  min-width: min(240px, 28vw);
  gap: 4px;
}

.is-compact .shell-actions {
  gap: 8px;
}

.is-compact .shell-highlights {
  gap: 8px;
}

.is-compact .shell-badge {
  padding: 4px 12px;
  font-size: 0.75rem;
}

.is-compact .shell-chip {
  padding: 4px 12px;
  font-size: 0.75rem;
}

.is-compact .shell-note {
  font-size: 0.75rem;
}

[data-theme="dark"] .shell-title,
html.dark .shell-title {
  color: #ede9e0;
}

[data-theme="dark"] .shell-hero {
  border-color: rgba(132, 169, 224, 0.14);
  background: transparent;
}

[data-theme="dark"] .shell-kicker,
[data-theme="dark"] .shell-description,
[data-theme="dark"] .shell-badge {
  color: rgba(219, 232, 247, 0.8);
}

[data-theme="dark"] .shell-chip {
  background: rgba(var(--color-accent-rgb), 0.18);
  color: rgba(218, 240, 243, 0.94);
}

@media (max-width: 768px) {
  .shell-hero {
    padding: 12px;
    border-radius: var(--radius-md);
    flex-direction: column;
    display: flex;
    align-items: stretch;
  }

  .shell-meta {
    align-items: flex-start;
    min-width: 0;
  }

  .shell-actions {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    width: 100%;
    justify-content: flex-start;
    gap: 8px;
  }

  .shell-actions :deep(button) {
    width: 100%;
    min-width: 0;
  }

  .shell-highlights {
    justify-content: flex-start;
  }

  .shell-note {
    max-width: none;
    text-align: left;
  }
}

:deep(.admin-control-shell) {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px 16px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: none;
}

:deep(.admin-table-shell) {
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
  scrollbar-gutter: stable both-edges;
}

:deep(.admin-table-shell .el-table) {
  min-width: 760px;
}

:deep(.admin-table-shell .el-pagination button),
:deep(.admin-table-shell .el-pager li),
:deep(.admin-table-shell .ep-pagination button),
:deep(.admin-table-shell .ep-pager li) {
  width: 44px !important;
  min-width: 44px !important;
  height: 44px !important;
  min-height: 44px !important;
}

:deep(.admin-filter-control .el-input__wrapper),
:deep(.admin-filter-control .el-select__wrapper),
:deep(.admin-filter-control .el-input-number .el-input__wrapper),
:deep(.admin-filter-control.el-date-editor),
:deep(.admin-filter-control.el-date-editor--daterange),
:deep(.admin-filter-control .el-date-editor),
:deep(.admin-filter-control .el-date-editor--daterange) {
  min-height: var(--admin-control-height);
  border-radius: var(--admin-control-radius);
  background: var(--surface-1);
  box-shadow: 0 0 0 1px var(--border-default) inset;
}

:deep(.admin-filter-control .el-input__wrapper.is-focus),
:deep(.admin-filter-control .el-select__wrapper.is-focused),
:deep(.admin-filter-control .el-input-number.is-focus .el-input__wrapper),
:deep(.admin-filter-control .el-date-editor.is-focused),
:deep(.admin-filter-control .el-date-editor:focus-within) {
  box-shadow:
    0 0 0 1px rgba(var(--color-primary-rgb), 0.3) inset,
    0 0 0 3px rgba(var(--color-primary-rgb), 0.08);
}

:deep(button:focus-visible),
:deep(a:focus-visible),
:deep([role="tab"]:focus-visible),
:deep(.el-input__wrapper:focus-within) {
  outline: 2px solid rgba(var(--color-primary-rgb), 0.42);
  outline-offset: 2px;
}

@media (prefers-reduced-motion: reduce) {
  .admin-page-shell {
    scroll-behavior: auto !important;
  }

  .shell-hero,
  :deep(.admin-control-shell),
  :deep(button),
  :deep(a),
  :deep([role="tab"]),
  :deep(.el-input__wrapper),
  :deep(.ep-input__wrapper),
  :deep(.el-select__wrapper),
  :deep(.ep-select__wrapper) {
    transition-property:
      background-color, border-color, box-shadow, color, opacity !important;
    transition-duration: var(--motion-duration-quick) !important;
    transition-timing-function: var(--ease-out-quart, ease-out) !important;
  }

  .admin-page-shell :deep(.el-skeleton__item),
  .admin-page-shell :deep(.ep-skeleton__item),
  .admin-page-shell :deep([class*="skeleton"]),
  .admin-page-shell :deep([class*="shimmer"]),
  .admin-page-shell :deep([class*="spinner"]),
  .admin-page-shell :deep([class*="loading"]) {
    animation: none !important;
    transform: none !important;
  }

  .admin-page-shell :deep(button:hover),
  .admin-page-shell :deep(a:hover),
  .admin-page-shell :deep([role="tab"]:hover) {
    transform: none !important;
  }
}

@media (forced-colors: active) {
  .shell-hero,
  :deep(.admin-control-shell),
  :deep(.admin-table-shell),
  :deep(.admin-filter-control .el-input__wrapper),
  :deep(.admin-filter-control .el-select__wrapper) {
    forced-color-adjust: auto;
    border-color: CanvasText !important;
    background: Canvas !important;
    color: CanvasText !important;
  }

  :deep(button:focus-visible),
  :deep(a:focus-visible),
  :deep([role="tab"]:focus-visible) {
    outline: 2px solid Highlight;
    outline-offset: 2px;
  }
}
</style>
