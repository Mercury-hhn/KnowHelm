<template>
  <div v-if="visible" class="guided-learning-panel" :aria-busy="loading">
    <div class="panel-header">
      <h3>{{ t("courseDetailPage.guidedLearning.title") }}</h3>
      <button
        type="button"
        class="panel-close"
        :aria-label="t('courseDetailPage.guidedLearning.closeAria')"
        @click="$emit('close')"
      >
        ✕
      </button>
    </div>

    <!-- 知识点列表 -->
    <div
      v-if="points.length"
      class="knowledge-points"
      role="group"
      :aria-label="t('courseDetailPage.guidedLearning.title')"
    >
      <button
        v-for="(point, idx) in points"
        :key="idx"
        type="button"
        class="kp-card"
        :class="{ active: activePoint === idx }"
        :aria-pressed="activePoint === idx"
        aria-controls="guided-learning-explanation"
        @click="selectPoint(point, idx)"
      >
        <span class="kp-idx">{{ idx + 1 }}</span>
        <span class="kp-name">{{ point.name || point }}</span>
      </button>
    </div>

    <!-- 讲解区域 -->
    <div
      v-if="explanation"
      id="guided-learning-explanation"
      class="explanation-box"
      aria-live="polite"
    >
      <h4>
        {{
          explanation.title ||
          t("courseDetailPage.guidedLearning.explanationTitle")
        }}
      </h4>
      <div
        class="explanation-content"
        v-html="sanitize(explanation.content || explanation.explanation)"
      ></div>
      <div
        v-if="explanation.examples && explanation.examples.length"
        class="examples-section"
      >
        <h5>{{ t("courseDetailPage.guidedLearning.examplesTitle") }}</h5>
        <div
          v-for="(ex, i) in explanation.examples"
          :key="i"
          class="example-card"
        >
          {{ ex }}
        </div>
      </div>
    </div>

    <!-- 加载 -->
    <el-skeleton v-if="loading" :rows="4" animated />

    <div v-if="!loading && !points.length" class="empty-hint">
      {{ t("courseDetailPage.guidedLearning.emptyHint") }}
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import http from "@/api/http";
import { sanitize } from "@/utils/sanitize";

const props = defineProps({
  sectionId: { type: [Number, String], default: null },
  visible: { type: Boolean, default: false },
});

defineEmits(["close"]);

const { t } = useI18n();
const points = ref([]);
const activePoint = ref(-1);
const explanation = ref(null);
const pointsLoading = ref(false);
const explanationLoading = ref(false);
const loading = computed(() => pointsLoading.value || explanationLoading.value);
let pointsRequestId = 0;
let explanationRequestId = 0;

const fetchKnowledgePoints = async () => {
  const requestId = ++pointsRequestId;
  const sectionId = props.sectionId;
  if (!sectionId) {
    points.value = [];
    return;
  }
  pointsLoading.value = true;
  try {
    const res = await http.get("/guided-learning/knowledge-points", {
      params: { sectionId, maxPoints: 5 },
    });
    if (
      requestId !== pointsRequestId ||
      String(props.sectionId) !== String(sectionId)
    ) {
      return;
    }
    const data = res.data?.data || res.data;
    points.value = data?.points || [];
  } catch (e) {
    if (requestId !== pointsRequestId) return;
    console.warn("[GuidedLearning] Failed to fetch points", e);
    points.value = [];
  } finally {
    if (requestId === pointsRequestId) pointsLoading.value = false;
  }
};

const selectPoint = async (point, idx) => {
  const requestId = ++explanationRequestId;
  const sectionId = props.sectionId;
  activePoint.value = idx;
  explanation.value = null;
  explanationLoading.value = true;
  try {
    const res = await http.post("/guided-learning/explanation", {
      knowledgePointName: point.name || point,
      sectionId,
    });
    if (
      requestId !== explanationRequestId ||
      String(props.sectionId) !== String(sectionId) ||
      activePoint.value !== idx
    ) {
      return;
    }
    explanation.value = res.data?.data || res.data;
  } catch (e) {
    if (requestId !== explanationRequestId) return;
    console.warn("[GuidedLearning] Failed to get explanation", e);
  } finally {
    if (requestId === explanationRequestId) {
      explanationLoading.value = false;
    }
  }
};

watch(
  () => props.sectionId,
  () => {
    explanationRequestId += 1;
    activePoint.value = -1;
    explanation.value = null;
    points.value = [];
    pointsLoading.value = false;
    explanationLoading.value = false;
    void fetchKnowledgePoints();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  pointsRequestId += 1;
  explanationRequestId += 1;
});
</script>

<style scoped>
.guided-learning-panel {
  background: var(--color-surface);
  border-radius: var(--radius-xl);
  padding: 24px;
  box-shadow: var(--shadow-card);
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.panel-header h3 {
  font-size: 1.1rem;
  font-weight: 600;
  color: var(--color-text);
}

.panel-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: 12px;
  background: rgba(247, 251, 255, 0.92);
  color: var(--color-text-secondary);
  cursor: pointer;
  font: inherit;
  font-weight: 700;
  transition:
    background var(--transition-fast),
    border-color var(--transition-fast),
    transform var(--transition-fast);
}

.panel-close:hover {
  transform: translateY(-1px);
  border-color: rgba(var(--color-primary-rgb), 0.24);
  background: rgba(var(--color-primary-rgb), 0.08);
  color: var(--color-primary);
}

.knowledge-points {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 20px;
}

.kp-card {
  appearance: none;
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  padding: 10px 16px;
  border-radius: var(--radius-lg);
  background: var(--color-bg);
  cursor: pointer;
  color: var(--color-text);
  font: inherit;
  text-align: left;
  border: 1px solid var(--color-border-light);
  transition:
    border-color var(--transition-fast),
    background var(--transition-fast),
    color var(--transition-fast);
}

.kp-card:hover {
  border-color: var(--color-primary);
  background: rgba(0, 113, 227, 0.05);
}

.kp-card:focus-visible,
.panel-close:focus-visible {
  outline: 3px solid rgba(var(--color-primary-rgb), 0.34);
  outline-offset: 2px;
}

.kp-card.active {
  border-color: var(--color-primary);
  background: rgba(0, 113, 227, 0.1);
  color: var(--color-primary);
}

.kp-idx {
  font-weight: 700;
  color: var(--color-primary);
  font-size: 0.85rem;
}

.kp-name {
  font-size: 0.9rem;
  font-weight: 500;
}

.explanation-box {
  padding: 20px;
  background: var(--color-bg);
  border-radius: var(--radius-lg);
  margin-bottom: 16px;
}

.explanation-box h4 {
  font-size: 1rem;
  font-weight: 600;
  margin-bottom: 12px;
  color: var(--color-text);
}

.explanation-content {
  font-size: 0.9rem;
  line-height: 1.7;
  color: var(--color-text-secondary);
}

.examples-section {
  margin-top: 16px;
}

.examples-section h5 {
  font-size: 0.9rem;
  font-weight: 600;
  margin-bottom: 8px;
}

.example-card {
  padding: 12px;
  background: var(--color-surface);
  border-radius: var(--radius-md);
  font-size: 0.85rem;
  margin-bottom: 8px;
  border-top: 1px solid rgba(var(--color-primary-rgb), 0.14);
}

.empty-hint {
  text-align: center;
  color: var(--color-text-muted);
  padding: 40px 0;
}

@media (prefers-reduced-motion: reduce) {
  .panel-close,
  .kp-card {
    transition: none;
  }

  .panel-close:hover {
    transform: none;
  }
}
</style>
