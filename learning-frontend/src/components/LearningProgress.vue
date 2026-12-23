<template>
  <div class="learning-progress">
    <div class="progress-header">
      <span class="progress-text">{{
        t("sharedComponents.learningProgress.title")
      }}</span>
      <span class="progress-stats">{{ completed.length }} / {{ total }}</span>
    </div>

    <div class="progress-row">
      <div class="progress-bar-container">
        <div
          class="progress-bar"
          :style="{ '--progress-scale': progressPercent / 100 }"
        ></div>
      </div>
      <span class="progress-percent">{{ progressPercent }}%</span>
    </div>

    <div class="progress-steps">
      <div
        v-for="(step, index) in total"
        :key="index"
        class="step"
        :class="{
          completed: completed.includes(index) || index < current,
          current: index === current,
          upcoming: index > current && !completed.includes(index),
        }"
        @click="$emit('goto', index)"
      >
        <div class="step-dot">
          <Check
            v-if="completed.includes(index) || index < current"
            :size="20"
          />
          <span v-else>{{ index + 1 }}</span>
        </div>
        <div class="step-line" v-if="index < total - 1"></div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import { Check } from "lucide-vue-next";

const props = defineProps({
  total: {
    type: Number,
    default: 0,
  },
  current: {
    type: Number,
    default: 0,
  },
  completed: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["goto"]);
const { t } = useI18n();

const progressPercent = computed(() => {
  if (props.total === 0) return 0;
  return Math.round((props.completed.length / props.total) * 100);
});
</script>

<style scoped>
.learning-progress {
  background: var(--el-bg-color);
  border-radius: 12px;
  padding: 16px 20px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.progress-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.progress-text {
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.progress-stats {
  color: var(--el-color-primary);
  font-weight: 500;
}

.progress-bar-container {
  flex: 1;
  height: 8px;
  background: var(--el-fill-color);
  border-radius: 4px;
  overflow: hidden;
}

.progress-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.progress-percent {
  font-size: 13px;
  font-weight: 700;
  color: var(--el-color-primary);
  min-width: 44px;
  text-align: right;
}

.progress-bar {
  width: 100%;
  height: 100%;
  background: linear-gradient(
    90deg,
    var(--el-color-primary),
    var(--el-color-success)
  );
  border-radius: 4px;
  transform-origin: left center;
  transform: scaleX(var(--progress-scale, 0));
  transition: transform 0.3s ease;
}

.progress-steps {
  display: flex;
  justify-content: space-between;
  position: relative;
}

.step {
  display: flex;
  align-items: center;
  flex: 1;
  cursor: pointer;
}

.step:last-child {
  flex: 0;
}

.step-dot {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  font-weight: 600;
  background: var(--el-fill-color);
  color: var(--el-text-color-secondary);
  border: 2px solid var(--el-border-color);
  z-index: 1;
  transition:
    background 0.2s,
    border-color 0.2s,
    color 0.2s,
    transform 0.2s;
}

.step.completed .step-dot {
  background: var(--el-color-success);
  border-color: var(--el-color-success);
  color: white;
}

.step.current .step-dot {
  background: var(--el-color-primary);
  border-color: var(--el-color-primary);
  color: white;
  transform: scale(1.1);
  box-shadow: 0 0 0 4px var(--el-color-primary-light-8);
}

.step.upcoming .step-dot {
  background: var(--el-fill-color-light);
}

.step-line {
  flex: 1;
  height: 2px;
  background: var(--el-border-color);
  margin: 0 -4px;
}

.step.completed .step-line {
  background: var(--el-color-success);
}

/* 深色模式 */
[data-theme="dark"] .learning-progress {
  background: var(--el-bg-color-overlay);
}

/* 响应式 */
@media (max-width: 640px) {
  .step-dot {
    width: 28px;
    height: 28px;
    font-size: 12px;
  }
}
</style>
