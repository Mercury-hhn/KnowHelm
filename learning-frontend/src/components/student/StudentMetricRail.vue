<template>
  <section
    class="student-metric-rail"
    :class="{ 'student-metric-rail--compact': compact }"
  >
    <article
      v-for="item in items"
      :key="item.label"
      class="student-metric-rail__item"
      :class="[`is-${item.tone || 'neutral'}`]"
    >
      <div class="student-metric-rail__head">
        <component
          v-if="item.icon"
          :is="item.icon"
          :size="14"
          class="student-metric-rail__icon"
        />
        <span class="student-metric-rail__label">{{ item.label }}</span>
      </div>
      <strong class="student-metric-rail__value">{{ item.value }}</strong>
      <small v-if="item.hint" class="student-metric-rail__hint">
        {{ item.hint }}
      </small>
    </article>
  </section>
</template>

<script setup>
defineProps({
  items: {
    type: Array,
    default: () => [],
  },
  compact: {
    type: Boolean,
    default: false,
  },
});
</script>

<style scoped>
.student-metric-rail {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(156px, 1fr));
  gap: 12px;
}

.student-metric-rail--compact {
  grid-template-columns: repeat(auto-fit, minmax(136px, 1fr));
  gap: 12px;
}

.student-metric-rail__item {
  display: grid;
  gap: 8px;
  padding: 16px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}

.student-metric-rail__head {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.student-metric-rail__icon {
  flex: none;
  color: var(--color-primary);
}

.student-metric-rail__label {
  color: var(--text-secondary);
  font-size: var(--font-size-2xs);
  font-weight: 600;
  letter-spacing: 0.02em;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.student-metric-rail__value {
  color: var(--text-primary);
  font-family: var(--font-serif);
  font-variant-numeric: tabular-nums;
  font-size: 1.35rem;
  font-weight: 600;
  line-height: 1.15;
}

.student-metric-rail__hint {
  color: var(--text-tertiary);
  font-size: var(--font-size-2xs);
  line-height: 1.45;
}

.student-metric-rail__item.is-success .student-metric-rail__icon,
.student-metric-rail__item.is-success .student-metric-rail__value {
  color: var(--color-success);
}

.student-metric-rail__item.is-warning .student-metric-rail__icon,
.student-metric-rail__item.is-warning .student-metric-rail__value {
  color: var(--color-warning);
}

.student-metric-rail__item.is-danger .student-metric-rail__icon,
.student-metric-rail__item.is-danger .student-metric-rail__value {
  color: var(--color-seal);
}

.student-metric-rail__item.is-accent .student-metric-rail__icon,
.student-metric-rail__item.is-accent .student-metric-rail__value {
  color: var(--color-primary);
}

@media (max-width: 768px) {
  .student-metric-rail,
  .student-metric-rail--compact {
    grid-template-columns: 1fr;
  }
}
</style>
