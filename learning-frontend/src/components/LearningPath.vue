<template>
  <div class="learning-path-container">
    <!-- 头部区域 -->
    <div class="path-header">
      <div class="header-content">
        <div class="header-icon" aria-hidden="true">
          <Target :size="28" />
        </div>
        <div class="header-text">
          <h2>{{ t("sharedComponents.legacyLearningPath.title") }}</h2>
          <p v-if="path?.aiReason" class="ai-reason">
            <span class="ai-badge">{{
              t("sharedComponents.legacyLearningPath.aiRecommended")
            }}</span>
            {{ path.aiReason }}
          </p>
        </div>
      </div>
      <button
        type="button"
        class="refresh-btn"
        @click="regeneratePath"
        :disabled="loading"
      >
        <RefreshCw
          class="btn-icon"
          :size="18"
          :class="{ spinning: loading }"
          aria-hidden="true"
        />
        {{ t("sharedComponents.legacyLearningPath.regenerate") }}
      </button>
    </div>

    <!-- 进度概览 -->
    <div class="progress-overview" v-if="path">
      <div class="progress-bar-wrapper">
        <div
          class="progress-bar"
          :style="{ '--path-scale': completionRate / 100 }"
        ></div>
      </div>
      <div class="progress-stats">
        <span class="stat-item">
          <span class="stat-value">{{ path.completedPoints }}</span>
          <span class="stat-label">{{
            t("sharedComponents.legacyLearningPath.completed")
          }}</span>
        </span>
        <span class="stat-divider">/</span>
        <span class="stat-item">
          <span class="stat-value">{{ path.totalPoints }}</span>
          <span class="stat-label">{{
            t("sharedComponents.legacyLearningPath.totalNodes")
          }}</span>
        </span>
        <span class="completion-badge" v-if="completionRate >= 100">
          <CheckCircle2 class="completion-icon" :size="16" aria-hidden="true" />
          {{ t("sharedComponents.legacyLearningPath.completed") }}
        </span>
      </div>
    </div>

    <!-- 加载状态 -->
    <div class="loading-skeleton" v-if="loading">
      <div class="skeleton-node" v-for="i in 5" :key="i">
        <div class="skeleton-icon"></div>
        <div class="skeleton-content">
          <div class="skeleton-title"></div>
          <div class="skeleton-meta"></div>
        </div>
      </div>
    </div>

    <!-- 路径节点列表 -->
    <div class="path-nodes" v-else-if="nodes.length > 0">
      <button
        v-for="(node, index) in nodes"
        :key="node.sectionId"
        class="path-node"
        :class="{
          completed: node.status === 'COMPLETED',
          'in-progress': node.status === 'IN_PROGRESS',
          pending: node.status === 'PENDING',
        }"
        @click="goToSection(node)"
        type="button"
      >
        <!-- 连接线 -->
        <div class="node-connector" v-if="index > 0">
          <div
            class="connector-line"
            :class="{ active: node.status !== 'PENDING' }"
          ></div>
        </div>

        <!-- 节点图标 -->
        <div class="node-icon" aria-hidden="true">
          <Check v-if="node.status === 'COMPLETED'" :size="18" />
          <BookOpen v-else-if="node.status === 'IN_PROGRESS'" :size="18" />
          <span v-else>{{ index + 1 }}</span>
        </div>

        <!-- 节点内容 -->
        <div class="node-content">
          <h4 class="node-title">{{ node.title }}</h4>
          <div class="node-meta">
            <span
              class="meta-item difficulty"
              :class="'diff-' + node.difficulty"
            >
              {{ difficultyLabel(node.difficulty) }}
            </span>
            <span class="meta-item time">
              <Clock class="meta-icon" :size="14" aria-hidden="true" />
              {{
                t("sharedComponents.legacyLearningPath.duration", {
                  minutes: node.estimatedMinutes || 30,
                })
              }}
            </span>
          </div>
        </div>

        <!-- 操作区 -->
        <div class="node-action">
          <span class="action-arrow">→</span>
        </div>
      </button>
    </div>

    <!-- 空状态 -->
    <div class="empty-state" v-else>
      <div class="empty-icon" aria-hidden="true">
        <Library :size="40" />
      </div>
      <p>{{ t("sharedComponents.legacyLearningPath.empty") }}</p>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, watch } from "vue";
import { useRouter } from "vue-router";
import http from "@/api/http";
import notify from "@/utils/notify";
import {
  Target,
  RefreshCw,
  CheckCircle2,
  Check,
  BookOpen,
  Clock,
  Library,
} from "lucide-vue-next";
import { useI18n } from "vue-i18n";

const props = defineProps({
  courseId: {
    type: [Number, String],
    required: true,
  },
});

const router = useRouter();
const { t } = useI18n();
const loading = ref(false);
const path = ref(null);
const nodes = ref([]);
const progressList = ref([]);

const completionRate = computed(() => {
  if (!path.value || path.value.totalPoints === 0) return 0;
  return Math.round(
    (path.value.completedPoints / path.value.totalPoints) * 100,
  );
});

const difficultyLabel = (difficulty) => {
  const labels = {
    1: "entry",
    2: "basic",
    3: "intermediate",
    4: "advanced",
    5: "expert",
  };
  return t(
    `sharedComponents.legacyLearningPath.difficulties.${labels[Number(difficulty)] || "fallback"}`,
  );
};

const fetchPath = async () => {
  loading.value = true;
  try {
    const res = await http.get(`/api/learning-paths/course/${props.courseId}`);
    if (res.data.code === 0) {
      path.value = res.data.data;
      // 解析路径节点
      if (path.value.pathData) {
        try {
          nodes.value = JSON.parse(path.value.pathData);
        } catch {
          nodes.value = [];
        }
      }
      // 获取详情含进度
      await fetchProgressDetail();
    }
  } catch (error) {
    console.error("[LearningPath] load failed", error);
    notify.error(t("sharedComponents.legacyLearningPath.loadFailed"));
  } finally {
    loading.value = false;
  }
};

const fetchProgressDetail = async () => {
  if (!path.value?.id) return;
  try {
    const res = await http.get(`/api/learning-paths/${path.value.id}`);
    if (res.data.code === 0) {
      progressList.value = res.data.data.progress || [];
      // 合并进度到节点
      const progressMap = new Map();
      progressList.value.forEach((p) => {
        progressMap.set(p.sectionId, p);
      });
      nodes.value = nodes.value.map((node) => ({
        ...node,
        status: progressMap.get(node.sectionId)?.status || "PENDING",
      }));
    }
  } catch (error) {
    console.error("[LearningPath] progress detail load failed", error);
    notify.error(t("sharedComponents.legacyLearningPath.progressLoadFailed"));
  }
};

const regeneratePath = async () => {
  loading.value = true;
  try {
    const res = await http.post(
      `/api/learning-paths/course/${props.courseId}/regenerate`,
    );
    if (res.data.code === 0) {
      path.value = res.data.data;
      if (path.value.pathData) {
        nodes.value = JSON.parse(path.value.pathData);
      }
      await fetchProgressDetail();
    }
  } catch (error) {
    console.error("[LearningPath] regenerate failed", error);
    notify.error(t("sharedComponents.legacyLearningPath.regenerateFailed"));
  } finally {
    loading.value = false;
  }
};

const goToSection = (node) => {
  router.push({
    path: `/course/${props.courseId}`,
    query: { section: node.sectionId },
  });
};

watch(
  () => props.courseId,
  () => {
    if (props.courseId) {
      fetchPath();
    }
  },
  { immediate: true },
);

onMounted(() => {
  if (props.courseId) {
    fetchPath();
  }
});
</script>

<style scoped>
.learning-path-container {
  padding: 24px;
  background: var(--color-surface);
  border-radius: 16px;
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.06);
}

/* 头部 */
.path-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 24px;
}

.header-content {
  display: flex;
  align-items: flex-start;
  gap: 16px;
}

.header-icon {
  width: 56px;
  height: 56px;
  display: grid;
  place-items: center;
  background: var(--gradient-hero);
  border-radius: 12px;
  filter: drop-shadow(0 4px 8px rgba(var(--color-primary-rgb), 0.3));
  color: #fff;
}

.header-text h2 {
  margin: 0 0 8px;
  font-size: 20px;
  font-weight: 600;
  color: var(--color-text);
}

.ai-reason {
  margin: 0;
  font-size: 14px;
  color: var(--color-text-secondary);
  display: flex;
  align-items: center;
  gap: 8px;
}

.ai-badge {
  background: var(--gradient-hero);
  color: white;
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 12px;
  font-weight: 500;
}

.refresh-btn {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 18px;
  background: var(--color-bg-alt);
  border: none;
  border-radius: 10px;
  font-size: 14px;
  color: var(--color-text-secondary);
  cursor: pointer;
  min-height: 44px;
  transition:
    background 0.2s,
    color 0.2s;
}

.refresh-btn:focus-visible {
  outline: 3px solid rgba(var(--color-primary-rgb), 0.35);
  outline-offset: 2px;
}

.btn-icon {
  flex-shrink: 0;
}

.spinning {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  from {
    transform: rotate(0deg);
  }
  to {
    transform: rotate(360deg);
  }
}

.refresh-btn:hover {
  background: var(--color-bg-muted);
  color: var(--color-text);
}

.refresh-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

/* 进度概览 */
.progress-overview {
  margin-bottom: 28px;
}

.progress-bar-wrapper {
  height: 10px;
  background: var(--color-bg-alt);
  border-radius: 5px;
  overflow: hidden;
  margin-bottom: 12px;
}

.progress-bar {
  width: 100%;
  height: 100%;
  background: linear-gradient(
    90deg,
    var(--color-primary) 0%,
    var(--color-secondary) 100%
  );
  border-radius: 5px;
  transform-origin: left center;
  transform: scaleX(var(--path-scale, 0));
  transition: transform 0.5s ease;
}

.progress-stats {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--color-text-muted);
}

.stat-item {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.stat-value {
  font-size: 20px;
  font-weight: 600;
  color: var(--color-text);
}

.stat-label {
  font-size: 12px;
}

.stat-divider {
  color: var(--color-border);
  margin: 0 4px;
}

.completion-badge {
  margin-left: auto;
  background: var(--gradient-citrus);
  padding: 4px 12px;
  border-radius: 16px;
  font-size: 13px;
  color: white;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.completion-icon {
  flex-shrink: 0;
}

/* 骨架屏 */
.loading-skeleton {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.skeleton-node {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px;
  background: var(--surface-2);
  border-radius: 12px;
}

.skeleton-icon {
  width: 48px;
  height: 48px;
  border-radius: 50%;
  background: linear-gradient(90deg, #f0f2f5 25%, #e8eaed 50%, #f0f2f5 75%);
  background-size: 200% 100%;
  animation: shimmer 1.5s infinite;
}

.skeleton-content {
  flex: 1;
}

.skeleton-title {
  width: 60%;
  height: 18px;
  border-radius: 4px;
  background: linear-gradient(90deg, #f0f2f5 25%, #e8eaed 50%, #f0f2f5 75%);
  background-size: 200% 100%;
  animation: shimmer 1.5s infinite;
  margin-bottom: 8px;
}

.skeleton-meta {
  width: 30%;
  height: 14px;
  border-radius: 4px;
  background: linear-gradient(90deg, #f0f2f5 25%, #e8eaed 50%, #f0f2f5 75%);
  background-size: 200% 100%;
  animation: shimmer 1.5s infinite;
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}

/* 路径节点 */
.path-nodes {
  display: flex;
  flex-direction: column;
}

.path-node {
  position: relative;
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 18px 20px;
  background: var(--color-surface-hover);
  border-radius: 14px;
  margin-bottom: 12px;
  cursor: pointer;
  border: 2px solid transparent;
  width: 100%;
  text-align: left;
  font-family: inherit;
  appearance: none;
  transition:
    background 0.25s ease,
    border-color 0.25s ease,
    transform 0.25s ease;
}

.path-node:focus-visible {
  outline: 3px solid rgba(var(--color-primary-rgb), 0.35);
  outline-offset: 2px;
}

.path-node:hover {
  background: rgba(var(--color-primary-rgb), 0.06);
  border-color: var(--color-primary);
  transform: translateX(6px);
}

.path-node.completed {
  background: rgba(var(--color-success-rgb), 0.08);
  border-color: var(--color-success);
}

.path-node.in-progress {
  background: rgba(var(--color-warning-rgb), 0.12);
  border-color: var(--color-warning);
}

/* 连接线 */
.node-connector {
  position: absolute;
  left: 32px;
  top: -12px;
  width: 2px;
  height: 12px;
}

.connector-line {
  width: 100%;
  height: 100%;
  background: var(--color-border);
}

.connector-line.active {
  background: linear-gradient(
    180deg,
    var(--color-primary),
    var(--color-secondary)
  );
}

/* 节点图标 */
.node-icon {
  width: 48px;
  height: 48px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: var(--color-surface);
  border: 2px solid var(--color-border);
  font-size: 18px;
  font-weight: 600;
  color: var(--color-text-muted);
  flex-shrink: 0;
}

.path-node.completed .node-icon {
  border-color: var(--color-success);
  background: rgba(var(--color-success-rgb), 0.18);
  color: var(--color-success);
}

.path-node.in-progress .node-icon {
  border-color: var(--color-warning);
  background: rgba(var(--color-warning-rgb), 0.2);
  animation: pulse 2s infinite;
  color: var(--color-warning);
}

@keyframes pulse {
  0%,
  100% {
    transform: scale(1);
  }
  50% {
    transform: scale(1.05);
  }
}

/* 节点内容 */
.node-content {
  flex: 1;
  min-width: 0;
}

.node-title {
  margin: 0 0 6px;
  font-size: 16px;
  font-weight: 500;
  color: var(--color-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.node-meta {
  display: flex;
  gap: 12px;
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  color: var(--color-text-secondary);
}

.meta-item.difficulty {
  padding: 2px 8px;
  border-radius: 10px;
  font-weight: 500;
  font-size: 12px;
}

.diff-1 {
  background: #dcfce7;
  color: #16a34a;
}
.diff-2 {
  background: #dbeafe;
  color: #2563eb;
}
.diff-3 {
  background: rgba(var(--color-warning-rgb), 0.14);
  color: #d97706;
}
.diff-4 {
  background: rgba(var(--color-danger-rgb), 0.12);
  color: #dc2626;
}
.diff-5 {
  background: var(--color-primary-soft);
  color: #7c3aed;
}

.meta-icon {
  flex-shrink: 0;
}

/* 操作区 */
.node-action {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: var(--color-bg-alt);
  transition: background 0.2s;
}

.action-arrow {
  font-size: 18px;
  color: var(--color-text-muted);
  transition: transform 0.2s;
}

.path-node:hover .node-action {
  background: var(--color-primary);
}

.path-node:hover .action-arrow {
  color: white;
  transform: translateX(2px);
}

/* 空状态 */
.empty-state {
  text-align: center;
  padding: 48px 24px;
}

.empty-icon {
  margin-bottom: 16px;
  display: flex;
  justify-content: center;
  color: var(--color-text-muted);
}

.empty-state p {
  color: var(--color-text-muted);
  font-size: 15px;
}

/* 响应式 */
@media (max-width: 640px) {
  .learning-path-container {
    padding: 16px;
  }

  .path-header {
    flex-direction: column;
    gap: 16px;
  }

  .refresh-btn {
    width: 100%;
    justify-content: center;
  }

  .node-content {
    max-width: 60%;
  }
}
</style>
