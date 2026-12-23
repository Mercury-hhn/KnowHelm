<template>
  <div class="ui-skeleton" :class="`ui-skeleton--${type}`">
    <div v-for="i in count" :key="i" class="ui-skeleton__item">
      <div v-if="type === 'card'" class="skeleton-card">
        <div class="skeleton-card__image"></div>
        <div class="skeleton-card__content">
          <div class="skeleton-line skeleton-line--title"></div>
          <div class="skeleton-line skeleton-line--text"></div>
          <div
            class="skeleton-line skeleton-line--text skeleton-line--short"
          ></div>
        </div>
      </div>

      <div v-else-if="type === 'list'" class="skeleton-list">
        <div class="skeleton-list__avatar"></div>
        <div class="skeleton-list__content">
          <div class="skeleton-line skeleton-line--title"></div>
          <div class="skeleton-line skeleton-line--text"></div>
        </div>
      </div>

      <div v-else-if="type === 'table'" class="skeleton-table">
        <div v-for="col in columns" :key="col" class="skeleton-table__cell">
          <div class="skeleton-line"></div>
        </div>
      </div>

      <div v-else class="skeleton-default">
        <div
          v-for="line in rows"
          :key="line"
          class="skeleton-line"
          :class="{ 'skeleton-line--short': line === rows }"
        ></div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from "vue";

const props = defineProps({
  type: {
    type: String,
    default: "default",
    validator: (value) => ["card", "list", "table", "default"].includes(value),
  },
  count: {
    type: Number,
    default: 3,
  },
  rows: {
    type: Number,
    default: 3,
  },
  columns: {
    type: Number,
    default: 4,
  },
});
</script>

<style scoped>
.ui-skeleton {
  width: 100%;
}

.ui-skeleton__item {
  margin-bottom: 1.5rem;
}

.ui-skeleton__item:last-child {
  margin-bottom: 0;
}

/* Card Skeleton */
.skeleton-card {
  border-radius: var(--radius-lg, 12px);
  overflow: hidden;
  background: var(--surface-1);
  border: 1px solid rgba(148, 163, 184, 0.2);
}

.skeleton-card__image {
  width: 100%;
  height: 180px;
  background: linear-gradient(90deg, #f0f0f0 25%, #e0e0e0 50%, #f0f0f0 75%);
  background-size: 200% 100%;
  animation: shimmer 1.5s infinite;
}

.skeleton-card__content {
  padding: 1.25rem;
}

/* List Skeleton */
.skeleton-list {
  display: flex;
  gap: 1rem;
  align-items: center;
  padding: 1rem;
  background: var(--surface-1);
  border-radius: var(--radius-md, 8px);
  border: 1px solid rgba(148, 163, 184, 0.2);
}

.skeleton-list__avatar {
  width: 48px;
  height: 48px;
  border-radius: 50%;
  flex-shrink: 0;
  background: linear-gradient(90deg, #f0f0f0 25%, #e0e0e0 50%, #f0f0f0 75%);
  background-size: 200% 100%;
  animation: shimmer 1.5s infinite;
}

.skeleton-list__content {
  flex: 1;
  min-width: 0;
}

/* Table Skeleton */
.skeleton-table {
  display: flex;
  gap: 1rem;
  padding: 1rem;
  background: var(--surface-1);
  border-bottom: 1px solid rgba(148, 163, 184, 0.15);
}

.skeleton-table__cell {
  flex: 1;
}

/* Default Skeleton */
.skeleton-default {
  padding: 1rem;
}

/* Skeleton Lines */
.skeleton-line {
  height: 16px;
  background: linear-gradient(90deg, #f0f0f0 25%, #e0e0e0 50%, #f0f0f0 75%);
  background-size: 200% 100%;
  animation: shimmer 1.5s infinite;
  border-radius: 4px;
  margin-bottom: 0.75rem;
}

.skeleton-line:last-child {
  margin-bottom: 0;
}

.skeleton-line--title {
  height: 20px;
  width: 60%;
}

.skeleton-line--text {
  height: 14px;
  width: 100%;
}

.skeleton-line--short {
  width: 70%;
}

/* Shimmer Animation */
@keyframes shimmer {
  0% {
    background-position: -200% 0;
  }
  100% {
    background-position: 200% 0;
  }
}

/* Type Variants */
.ui-skeleton--card .ui-skeleton__item {
  display: inline-block;
  width: calc(33.333% - 1rem);
  margin-right: 1.5rem;
  vertical-align: top;
}

@media (max-width: 1024px) {
  .ui-skeleton--card .ui-skeleton__item {
    width: calc(50% - 0.75rem);
  }
}

@media (max-width: 640px) {
  .ui-skeleton--card .ui-skeleton__item {
    width: 100%;
    margin-right: 0;
  }
}

/* Dark Mode Support */
[data-theme="dark"] .skeleton-card,
[data-theme="dark"] .skeleton-list,
[data-theme="dark"] .skeleton-table {
  background: var(--color-bg-surface);
  border-color: var(--color-border);
}

[data-theme="dark"] .skeleton-card__image,
[data-theme="dark"] .skeleton-list__avatar,
[data-theme="dark"] .skeleton-line {
  background: linear-gradient(90deg, #334155 25%, #475569 50%, #334155 75%);
  background-size: 200% 100%;
}
</style>
