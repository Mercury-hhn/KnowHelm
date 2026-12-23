<template>
  <div class="interactive-learning">
    <div class="learning-header">
      <div class="header-info">
        <h2>{{ currentPoint?.name || t("interactiveLearning.title") }}</h2>
        <el-tag
          v-if="currentPoint?.type"
          :type="getTypeColor(currentPoint.type)"
        >
          {{ getTypeLabel(currentPoint.type) }}
        </el-tag>
      </div>
      <div class="header-actions">
        <el-button
          v-if="currentIndex > 0"
          @click="prevPoint"
          :icon="ChevronLeft"
        >
          {{ t("interactiveLearning.actions.previous") }}
        </el-button>
        <el-button
          v-if="currentIndex < knowledgePoints.length - 1"
          type="primary"
          @click="nextPoint"
        >
          {{ t("interactiveLearning.actions.next") }}
          <ChevronRight class="el-icon--right" :size="20" />
        </el-button>
        <el-button v-else type="success" @click="completeLearning">
          {{ t("interactiveLearning.actions.complete") }}
        </el-button>
      </div>
    </div>

    <div class="progress-section">
      <LearningProgress
        :total="knowledgePoints.length"
        :current="currentIndex"
        :completed="completedPoints"
      />
    </div>

    <div v-if="loading" class="loading-state">
      <el-skeleton :rows="8" animated />
    </div>

    <div v-else-if="explanation" class="content-section">
      <el-card class="content-card intro-card" shadow="hover">
        <template #header>
          <span class="card-title">
            <BookOpen :size="18" aria-hidden="true" />
            {{ t("interactiveLearning.sections.introduction") }}
          </span>
        </template>
        <p>{{ explanation.introduction }}</p>
      </el-card>

      <el-card class="content-card core-card" shadow="hover">
        <template #header>
          <span class="card-title">
            <Lightbulb :size="18" aria-hidden="true" />
            {{ t("interactiveLearning.sections.coreContent") }}
          </span>
        </template>
        <div
          class="core-content"
          v-html="formatContent(explanation.coreContent)"
        ></div>

        <div v-if="explanation.keyPoints?.length" class="key-points">
          <h4>{{ t("interactiveLearning.sections.keyPoints") }}</h4>
          <ul>
            <li v-for="(point, idx) in explanation.keyPoints" :key="idx">
              {{ point }}
            </li>
          </ul>
        </div>
      </el-card>

      <!-- 可视化区域 -->
      <el-card
        v-if="explanation.visualizationType !== 'none'"
        class="content-card visual-card"
        shadow="hover"
      >
        <template #header>
          <span class="card-title">
            <Palette :size="18" aria-hidden="true" />
            {{ t("interactiveLearning.sections.visualization") }}
          </span>
        </template>
        <div class="visualization-container">
          <KnowledgeGraph
            v-if="explanation.visualizationType === 'diagram'"
            :data="explanation.visualizationData"
          />
          <div v-else class="visual-placeholder">
            <ImageIcon :size="20" />
            <p>
              {{
                t("interactiveLearning.visualization.label", {
                  type: explanation.visualizationType,
                })
              }}
            </p>
          </div>
        </div>
      </el-card>

      <el-card
        v-if="explanation.examples?.length"
        class="content-card example-card"
        shadow="hover"
      >
        <template #header>
          <span class="card-title">
            <FileText :size="18" aria-hidden="true" />
            {{ t("interactiveLearning.sections.examples") }}
          </span>
        </template>
        <el-collapse accordion>
          <el-collapse-item
            v-for="(example, idx) in explanation.examples"
            :key="idx"
            :title="
              example.title ||
              t('interactiveLearning.examples.fallbackTitle', {
                index: idx + 1,
              })
            "
          >
            <div class="example-content">{{ example.content }}</div>
            <el-divider />
            <div class="example-solution">
              <strong>{{
                t("interactiveLearning.examples.solutionLabel")
              }}</strong
              >{{ example.solution }}
            </div>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <el-card
        v-if="explanation.practiceQuestions?.length"
        class="content-card practice-card"
        shadow="hover"
      >
        <template #header>
          <span class="card-title">
            <PencilLine :size="18" aria-hidden="true" />
            {{ t("interactiveLearning.sections.practice") }}
          </span>
        </template>
        <div
          v-for="(q, idx) in explanation.practiceQuestions"
          :key="idx"
          class="practice-item"
        >
          <div class="question">{{ idx + 1 }}. {{ q.question }}</div>
          <div class="hint" v-if="q.hint">
            <Info :size="20" />
            {{ t("interactiveLearning.practice.hint", { hint: q.hint }) }}
          </div>
          <el-collapse>
            <el-collapse-item
              :title="t('interactiveLearning.practice.answerTitle')"
            >
              <div class="answer">{{ q.answer }}</div>
            </el-collapse-item>
          </el-collapse>
        </div>
      </el-card>

      <el-card class="content-card summary-card" shadow="hover">
        <template #header>
          <span class="card-title">
            <ClipboardList :size="18" aria-hidden="true" />
            {{ t("interactiveLearning.sections.summary") }}
          </span>
        </template>
        <p>{{ explanation.summary }}</p>

        <div class="action-buttons">
          <el-button @click="markAsLearned" type="success" :loading="marking">
            {{ t("interactiveLearning.actions.mastered") }}
          </el-button>
          <el-button @click="needsReview">{{
            t("interactiveLearning.actions.review")
          }}</el-button>
        </div>
      </el-card>
    </div>

    <el-empty v-else :description="t('interactiveLearning.empty')" />
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted } from "vue";
import { useI18n } from "vue-i18n";
import {
  ChevronLeft,
  ChevronRight,
  ImageIcon,
  Info,
  BookOpen,
  Lightbulb,
  Palette,
  FileText,
  PencilLine,
  ClipboardList,
} from "lucide-vue-next";
import { ElMessage } from "element-plus";
import http from "@/api/http";
import { formatSimpleRichText } from "@/utils/safeHtml";
import LearningProgress from "./LearningProgress.vue";
import KnowledgeGraph from "@/components/KnowledgeGraph.vue";

const props = defineProps({
  sectionId: {
    type: Number,
    required: true,
  },
});

const emit = defineEmits(["complete", "progress"]);
const { t } = useI18n();

const loading = ref(false);
const marking = ref(false);
const knowledgePoints = ref([]);
const currentIndex = ref(0);
const completedPoints = ref([]);
const explanation = ref(null);
const studyStartTime = ref(null);

const currentPoint = computed(() => knowledgePoints.value[currentIndex.value]);

const loadKnowledgePoints = async () => {
  loading.value = true;
  try {
    const res = await http.get("/api/guided-learning/knowledge-points", {
      params: { sectionId: props.sectionId, maxPoints: 5 },
    });
    if (res.data?.data) {
      knowledgePoints.value = res.data.data.knowledgePoints || [];
      if (knowledgePoints.value.length > 0) {
        loadExplanation(knowledgePoints.value[0].name);
      }
    }
  } catch (error) {
    ElMessage.error(t("interactiveLearning.messages.loadPointsFailed"));
  } finally {
    loading.value = false;
  }
};

const loadExplanation = async (pointName) => {
  loading.value = true;
  studyStartTime.value = Date.now();
  try {
    const res = await http.post("/api/guided-learning/explanation", {
      knowledgePointName: pointName,
      sectionId: props.sectionId,
    });
    if (res.data?.data) {
      explanation.value = res.data.data;
    }
  } catch (error) {
    ElMessage.error(t("interactiveLearning.messages.loadExplanationFailed"));
  } finally {
    loading.value = false;
  }
};

const prevPoint = () => {
  if (currentIndex.value > 0) {
    currentIndex.value--;
    loadExplanation(currentPoint.value.name);
  }
};

const nextPoint = () => {
  if (currentIndex.value < knowledgePoints.value.length - 1) {
    currentIndex.value++;
    loadExplanation(currentPoint.value.name);
  }
};

const markAsLearned = () => {
  marking.value = true;
  setTimeout(() => {
    if (!completedPoints.value.includes(currentPoint.value?.id)) {
      completedPoints.value.push(currentPoint.value?.id);
    }
    emit("progress", {
      completed: completedPoints.value.length,
      total: knowledgePoints.value.length,
    });
    ElMessage.success(t("interactiveLearning.messages.markedLearned"));
    marking.value = false;

    if (currentIndex.value < knowledgePoints.value.length - 1) {
      nextPoint();
    }
  }, 500);
};

const needsReview = () => {
  ElMessage.info(t("interactiveLearning.messages.markedReview"));
};

const completeLearning = async () => {
  const studyMinutes = Math.round((Date.now() - studyStartTime.value) / 60000);
  const learnedNames = completedPoints.value
    .map((id) => knowledgePoints.value.find((p) => p.id === id)?.name)
    .filter(Boolean);

  try {
    const res = await http.post("/api/guided-learning/summary", {
      sectionId: props.sectionId,
      learnedPoints: learnedNames,
      studyMinutes,
    });
    emit("complete", res.data?.data);
  } catch (error) {
    emit("complete", null);
  }
};

const formatContent = (content) => {
  return formatSimpleRichText(content);
};

const getTypeColor = (type) => {
  const colors = {
    concept: "",
    theorem: "success",
    formula: "warning",
    example: "info",
  };
  return colors[type] || "info";
};

const getTypeLabel = (type) => {
  const labels = {
    concept: t("interactiveLearning.types.concept"),
    theorem: t("interactiveLearning.types.theorem"),
    formula: t("interactiveLearning.types.formula"),
    example: t("interactiveLearning.types.example"),
  };
  return labels[type] || type;
};

onMounted(() => {
  loadKnowledgePoints();
});
</script>

<style scoped>
.interactive-learning {
  max-width: 900px;
  margin: 0 auto;
  padding: 20px;
}

.learning-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
  flex-wrap: wrap;
  gap: 12px;
}

.header-info {
  display: flex;
  align-items: center;
  gap: 12px;
}

.header-info h2 {
  margin: 0;
  font-size: 20px;
}

.progress-section {
  margin-bottom: 24px;
}

.loading-state {
  padding: 40px;
}

.content-section {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.content-card {
  border-radius: 12px;
}

.card-title {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  font-size: 16px;
}

.core-content {
  line-height: 1.8;
  color: var(--el-text-color-primary);
}

.key-points {
  margin-top: 20px;
  padding: 16px;
  background: var(--el-fill-color-light);
  border-radius: 8px;
}

.key-points h4 {
  margin: 0 0 12px 0;
  color: var(--el-color-primary);
}

.key-points ul {
  margin: 0;
  padding-left: 20px;
}

.key-points li {
  margin-bottom: 8px;
  line-height: 1.6;
}

.visualization-container {
  min-height: 300px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.visual-placeholder {
  text-align: center;
  color: var(--el-text-color-secondary);
}

.example-content {
  padding: 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  margin-bottom: 12px;
}

.example-solution {
  color: var(--el-text-color-secondary);
}

.practice-item {
  padding: 16px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.practice-item:last-child {
  border-bottom: none;
}

.question {
  font-weight: 500;
  margin-bottom: 8px;
}

.hint {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--el-color-warning);
  font-size: 13px;
  margin-bottom: 8px;
}

.answer {
  padding: 12px;
  background: var(--el-color-success-light-9);
  border-radius: 6px;
  color: var(--el-color-success-dark-2);
}

.summary-card p {
  line-height: 1.8;
  margin-bottom: 20px;
}

.action-buttons {
  display: flex;
  gap: 12px;
  justify-content: center;
}

/* 深色模式 */
[data-theme="dark"] .key-points {
  background: var(--el-fill-color-darker);
}

[data-theme="dark"] .example-content {
  background: var(--el-fill-color-darker);
}

/* 响应式 */
@media (max-width: 640px) {
  .learning-header {
    flex-direction: column;
    align-items: flex-start;
  }

  .header-actions {
    width: 100%;
    display: flex;
    justify-content: space-between;
  }
}
</style>
