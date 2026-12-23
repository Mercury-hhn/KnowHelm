<template>
  <section
    class="dashboard-block"
    :aria-label="label"
    :aria-busy="state.loading"
  >
    <div
      v-if="state.loading && !state.loaded"
      class="block-skeleton"
      role="status"
      :aria-label="t('dashboardStatus.refreshing')"
    >
      <div class="block-skeleton__header">
        <span class="block-skeleton__bar block-skeleton__bar--title"></span>
        <span class="block-skeleton__bar block-skeleton__bar--action"></span>
      </div>
      <div v-if="variant === 'stats'" class="block-skeleton__stats">
        <div v-for="i in 4" :key="i" class="block-skeleton__stat">
          <span class="block-skeleton__bar block-skeleton__bar--sm"></span>
          <span class="block-skeleton__bar block-skeleton__bar--num"></span>
          <span class="block-skeleton__bar block-skeleton__bar--xs"></span>
        </div>
      </div>
      <div v-else class="block-skeleton__rows">
        <div v-for="i in 3" :key="i" class="block-skeleton__row">
          <span class="block-skeleton__bar block-skeleton__bar--md"></span>
          <span class="block-skeleton__bar block-skeleton__bar--sm"></span>
        </div>
      </div>
      <span class="sr-only">{{ t("dashboardStatus.refreshing") }}</span>
    </div>

    <p v-else-if="state.loading" class="block-refreshing" role="status">
      {{ t("dashboardStatus.refreshing") }}
    </p>

    <div v-if="state.error" class="block-error" role="alert">
      <div class="block-error__copy">
        <p class="block-error__title">{{ label }}：{{ state.error }}</p>
        <p v-if="state.loaded" class="block-error__hint">
          {{ t("dashboardStatus.refreshFailedHint") }}
        </p>
      </div>
      <el-button size="default" :loading="state.loading" @click="$emit('retry')">
        {{ t("common.retry") }}
      </el-button>
    </div>

    <slot v-if="state.loaded" />
  </section>
</template>

<script setup>
import { ElButton } from "element-plus";
import { useI18n } from "vue-i18n";

defineProps({
  state: { type: Object, required: true },
  label: { type: String, required: true },
  variant: { type: String, default: "list" },
});

defineEmits(["retry"]);
const { t } = useI18n();
</script>

<style scoped>
.dashboard-block {
  min-width: 0;
}

.block-refreshing {
  margin: 0 0 var(--space-3);
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.block-skeleton {
  padding: var(--space-4) 0;
  border-top: 1px solid var(--border-subtle);
}

.block-skeleton__header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: var(--space-4);
}

.block-skeleton__stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-5);
  padding: var(--space-3) 0;
}

.block-skeleton__stat {
  display: grid;
  gap: 10px;
}

.block-skeleton__rows {
  display: grid;
  gap: var(--space-3);
}

.block-skeleton__row {
  display: grid;
  gap: 8px;
  padding: var(--space-3) 0;
  border-bottom: 1px solid var(--border-subtle);
}

.block-skeleton__bar {
  display: block;
  height: 12px;
  border-radius: var(--radius-xs);
  background: var(--surface-3);
  animation: editorialPulse 1.6s ease-in-out infinite;
}

.block-skeleton__bar--title {
  width: 112px;
  height: 16px;
}

.block-skeleton__bar--action {
  width: 64px;
}

.block-skeleton__bar--num {
  width: 72px;
  height: 28px;
}

.block-skeleton__bar--md {
  width: 58%;
  height: 14px;
}

.block-skeleton__bar--sm {
  width: 38%;
}

.block-skeleton__bar--xs {
  width: 52%;
  height: 10px;
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}

.block-error {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  width: fit-content;
  min-width: min(100%, 320px);
  max-width: min(100%, 520px);
  border: 1px solid rgba(var(--color-warning-rgb), 0.34);
  border-radius: var(--radius-md);
  padding: 10px 14px;
  margin-bottom: var(--space-4);
  background: var(--color-warning-soft);
}

.block-error__copy {
  display: grid;
  gap: 2px;
  min-width: 0;
}

.block-error__title {
  margin: 0;
  font-size: var(--font-size-xs);
  font-weight: 500;
  color: var(--text-primary);
}

.block-error__hint {
  margin: 0;
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
}

.block-error :deep(.el-button) {
  min-height: 36px;
  padding: 0 12px;
}

@keyframes editorialPulse {
  0%,
  100% {
    opacity: 0.55;
  }
  50% {
    opacity: 0.9;
  }
}

@media (max-width: 768px) {
  .block-skeleton__stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .block-error {
    display: flex;
    width: 100%;
    min-width: 0;
  }

  .block-error :deep(.el-button) {
    min-height: 44px;
  }
}

@media (pointer: coarse) {
  .block-error :deep(.el-button) {
    min-height: 44px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .block-skeleton__bar {
    animation: none;
  }
}
</style>
