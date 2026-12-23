<template>
  <AdminPageShell
    compact
    :kicker="t('admin.questionStudio.hero.kicker')"
    :title="t('admin.questionStudio.hero.title')"
    :description="t('admin.questionStudio.hero.description')"
    :badge="t('admin.questionStudio.hero.badge')"
  >
    <section class="studio-metrics-bar">
      <div
        v-for="item in summaryCards"
        :key="item.label"
        class="studio-metric-item"
      >
        <span class="summary-label">{{ item.label }}</span>
        <strong class="summary-value">{{ item.value }}</strong>
      </div>
    </section>

    <div class="studio-split">
      <section class="studio-config-card">
        <div
          class="workspace-mode-bar"
          role="tablist"
          :aria-label="t('admin.questionStudio.hero.title')"
        >
          <button
            type="button"
            class="workspace-mode"
            :class="{ 'is-active': activeTab === 'generate' }"
            role="tab"
            :aria-selected="activeTab === 'generate'"
            @click="activeTab = 'generate'"
          >
            <Wand2 :size="16" />
            <span>{{ t("admin.questionStudio.manager.tabs.generate") }}</span>
          </button>
          <button
            type="button"
            class="workspace-mode"
            :class="{ 'is-active': activeTab === 'mimic' }"
            role="tab"
            :aria-selected="activeTab === 'mimic'"
            @click="activeTab = 'mimic'"
          >
            <FileText :size="16" />
            <span>{{ t("admin.questionStudio.manager.tabs.mimic") }}</span>
          </button>
        </div>

        <div
          v-show="activeTab === 'generate'"
          class="workspace-panel"
          role="tabpanel"
        >
          <div class="form-stack">
            <el-form-item
              :label="t('admin.questionStudio.manager.fields.section')"
              required
            >
              <el-select
                v-model="sectionId"
                filterable
                :placeholder="
                  t('admin.questionStudio.manager.fields.sectionPlaceholder')
                "
                class="form-select"
              >
                <el-option
                  v-for="section in sections"
                  :key="section.id"
                  :label="section.title"
                  :value="section.id"
                />
              </el-select>
            </el-form-item>

            <div class="form-inline-pair">
              <el-form-item
                :label="t('admin.questionStudio.manager.fields.questionCount')"
              >
                <el-input-number
                  v-model="questionCount"
                  :aria-label="
                    t('admin.questionStudio.manager.fields.questionCount')
                  "
                  class="compact-number"
                  :min="1"
                  :max="20"
                />
              </el-form-item>
              <el-form-item
                :label="t('admin.questionStudio.manager.fields.difficulty')"
              >
                <el-radio-group v-model="difficulty" class="difficulty-options">
                  <el-radio-button
                    v-for="option in difficultyOptions"
                    :key="option.value"
                    :value="option.value"
                  >
                    {{ option.label }}
                  </el-radio-button>
                </el-radio-group>
              </el-form-item>
            </div>

            <div class="type-stack">
              <span class="field-label">{{
                t("admin.questionStudio.manager.fields.types")
              }}</span>
              <el-checkbox-group v-model="questionTypes" class="type-options">
                <el-checkbox-button
                  v-for="option in questionTypeOptions"
                  :key="option.value"
                  :value="option.value"
                >
                  {{ option.label }}
                </el-checkbox-button>
              </el-checkbox-group>
            </div>

            <button
              type="button"
              class="auto-validate-row"
              :class="{ 'is-on': autoValidate }"
              role="switch"
              :aria-checked="autoValidate"
              @click="autoValidate = !autoValidate"
            >
              <span>{{
                autoValidate
                  ? t("admin.questionStudio.manager.fields.autoValidate")
                  : t("admin.questionStudio.manager.fields.generateOnly")
              }}</span>
              <span class="switch-track" aria-hidden="true">
                <span class="switch-thumb" />
              </span>
            </button>

            <button
              type="button"
              class="primary-btn primary-btn--full"
              @click="generate"
              :disabled="generating"
            >
              <Wand2 :size="16" />
              <span>{{
                generating
                  ? t("admin.questionStudio.manager.actions.generating")
                  : t("admin.questionStudio.manager.actions.generate")
              }}</span>
            </button>
          </div>
        </div>

        <div
          v-show="activeTab === 'mimic'"
          class="workspace-panel"
          role="tabpanel"
        >
          <div class="form-stack">
            <el-form-item
              :label="t('admin.questionStudio.manager.fields.mimicCount')"
            >
              <el-input-number
                v-model="mimicCount"
                :aria-label="
                  t('admin.questionStudio.manager.fields.mimicCount')
                "
                class="compact-number"
                :min="1"
                :max="20"
              />
            </el-form-item>
            <el-form-item
              :label="t('admin.questionStudio.manager.fields.uploadPaper')"
            >
              <el-upload
                class="upload-box"
                :auto-upload="false"
                :show-file-list="false"
                accept=".pdf"
                :on-change="handleFileChange"
              >
                <button type="button" class="ghost-btn">
                  <Upload :size="16" />
                  <span>{{
                    selectedFile
                      ? selectedFile.name
                      : t("admin.questionStudio.manager.fields.selectPdf")
                  }}</span>
                </button>
              </el-upload>
            </el-form-item>

            <button
              type="button"
              class="primary-btn primary-btn--full"
              @click="mimicExam"
              :disabled="mimicking"
            >
              <FileText :size="16" />
              <span>{{
                mimicking
                  ? t("admin.questionStudio.manager.actions.generating")
                  : t("admin.questionStudio.manager.actions.mimic")
              }}</span>
            </button>
          </div>
        </div>
      </section>

      <section class="studio-review-card">
        <div class="review-toolbar">
          <div>
            <strong>{{
              t("admin.questionStudio.manager.reviewPanel.title")
            }}</strong>
            <span>{{ selectedSectionTitle }}</span>
          </div>
          <button
            v-if="questions.length"
            type="button"
            class="primary-btn"
            :disabled="creatingQuiz"
            @click="createQuizFromQuestions"
          >
            <ClipboardCheck :size="16" />
            <span>{{
              creatingQuiz
                ? t("admin.questionStudio.manager.actions.creatingQuiz")
                : t("admin.questionStudio.manager.actions.createQuiz")
            }}</span>
          </button>
        </div>

        <div v-if="questions.length" class="question-list">
          <article
            v-for="(question, index) in questions"
            :key="`${question.type}-${index}`"
            class="question-card"
          >
            <div class="question-head">
              <span class="question-type">{{
                getTypeLabel(question.type)
              }}</span>
              <span class="question-difficulty">{{
                getDifficultyLabel(question.difficulty || difficulty)
              }}</span>
            </div>
            <h3>{{ questionStem(question) }}</h3>
            <ul v-if="question.options?.length" class="option-list">
              <li
                v-for="(option, optionIndex) in question.options"
                :key="optionIndex"
              >
                {{ String.fromCharCode(65 + optionIndex) }}. {{ option }}
              </li>
            </ul>
            <p class="answer-row">
              {{
                t("admin.questionStudio.manager.fields.answer", {
                  value: formatAnswer(question),
                })
              }}
            </p>
            <div class="question-actions">
              <button
                type="button"
                class="ghost-btn"
                @click="validateSingle(question, index)"
                :disabled="question.validating"
              >
                {{
                  question.validating
                    ? t("admin.questionStudio.manager.actions.validating")
                    : t("admin.questionStudio.manager.actions.revalidate")
                }}
              </button>
              <span
                v-if="question.validated === true"
                class="status-pill status-pill--success"
                >{{ t("admin.questionStudio.manager.status.passed") }}</span
              >
              <span
                v-else-if="question.validated === false"
                class="status-pill status-pill--warning"
                >{{ t("admin.questionStudio.manager.status.pendingFix") }}</span
              >
            </div>
            <p v-if="question.validationNote" class="validation-note">
              {{ question.validationNote }}
            </p>
          </article>
        </div>

        <div v-else class="review-empty-workspace">
          <div class="section-pool-header">
            <h3>
              {{ t("admin.questionStudio.manager.reviewPanel.sectionPoolTitle") }}
            </h3>
            <p>
              {{ t("admin.questionStudio.manager.reviewPanel.sectionPoolHint") }}
            </p>
          </div>
          <div v-if="sections.length" class="section-pool-grid">
            <button
              v-for="sec in sections.slice(0, 8)"
              :key="sec.id"
              type="button"
              class="section-pool-item"
              :class="{ 'is-selected': sectionId === sec.id }"
              @click="
                sectionId = sec.id;
                activeTab = 'generate';
              "
            >
              <strong>{{ sec.title }}</strong>
              <span>#{{ sec.id }}</span>
            </button>
          </div>
          <div v-else class="empty-state">
            <ClipboardCheck :size="20" />
            <p>{{ t("admin.questionStudio.manager.states.empty") }}</p>
          </div>

          <ol class="studio-workflow-steps">
            <li>1. {{ t("admin.questionStudio.manager.reviewPanel.step1") }}</li>
            <li>2. {{ t("admin.questionStudio.manager.reviewPanel.step2") }}</li>
            <li>3. {{ t("admin.questionStudio.manager.reviewPanel.step3") }}</li>
          </ol>
        </div>
      </section>
    </div>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import { ElMessage } from "element-plus";
import { ClipboardCheck, FileText, Upload, Wand2 } from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import http from "@/api/http";

const { t } = useI18n();

const activeTab = ref("generate");
const sections = ref([]);
const sectionId = ref(null);
const questionCount = ref(5);
const questionTypes = ref(["choice", "truefalse", "blank", "short"]);
const difficulty = ref("medium");
const autoValidate = ref(true);
const generating = ref(false);
const questions = ref([]);
const stats = ref(null);
const selectedFile = ref(null);
const mimicCount = ref(5);
const mimicking = ref(false);
const creatingQuiz = ref(false);

const heroHighlights = computed(() => [
  t("admin.questionStudio.hero.highlights.generate"),
  t("admin.questionStudio.hero.highlights.mimic"),
  t("admin.questionStudio.hero.highlights.validation"),
]);

const questionTypeOptions = computed(() => [
  { value: "choice", label: t("admin.questionStudio.manager.types.choice") },
  { value: "blank", label: t("admin.questionStudio.manager.types.blank") },
  {
    value: "truefalse",
    label: t("admin.questionStudio.manager.types.truefalse"),
  },
  { value: "short", label: t("admin.questionStudio.manager.types.short") },
]);

const selectedSection = computed(
  () =>
    sections.value.find((section) => section.id === sectionId.value) || null,
);
const selectedSectionTitle = computed(
  () =>
    selectedSection.value?.title ||
    t("admin.questionStudio.manager.quizDraft.noSection"),
);

const difficultyOptions = computed(() => [
  { value: "easy", label: t("admin.questionStudio.manager.difficulty.easy") },
  {
    value: "medium",
    label: t("admin.questionStudio.manager.difficulty.medium"),
  },
  { value: "hard", label: t("admin.questionStudio.manager.difficulty.hard") },
]);

const summaryCards = computed(() => [
  {
    label: t("admin.questionStudio.manager.summary.sections.label"),
    value: sections.value.length,
    hint: t("admin.questionStudio.manager.summary.sections.hint"),
  },
  {
    label: t("admin.questionStudio.manager.summary.questions.label"),
    value: questions.value.length,
    hint: t("admin.questionStudio.manager.summary.questions.hint"),
  },
  {
    label: t("admin.questionStudio.manager.summary.validated.label"),
    value: questions.value.filter((item) => item.validated === true).length,
    hint: t("admin.questionStudio.manager.summary.validated.hint"),
  },
  {
    label: t("admin.questionStudio.manager.summary.latest.label"),
    value: stats.value?.generated || 0,
    hint: t("admin.questionStudio.manager.summary.latest.hint"),
  },
]);

const getTypeLabel = (type) =>
  ({
    choice: t("admin.questionStudio.manager.types.choice"),
    blank: t("admin.questionStudio.manager.types.blank"),
    truefalse: t("admin.questionStudio.manager.types.truefalse"),
    text: t("admin.questionStudio.manager.types.short"),
    short: t("admin.questionStudio.manager.types.short"),
  })[type] || type;

const getDifficultyLabel = (value) =>
  ({
    easy: t("admin.questionStudio.manager.difficulty.easy"),
    medium: t("admin.questionStudio.manager.difficulty.medium"),
    hard: t("admin.questionStudio.manager.difficulty.hard"),
  })[value] || value;

const formatAnswer = (question) => {
  if (question.answer === undefined) return "-";
  if (typeof question.answer === "number" && question.options) {
    return String.fromCharCode(65 + question.answer);
  }
  if (typeof question.answer === "boolean") {
    return question.answer
      ? t("admin.questionStudio.manager.answer.correct")
      : t("admin.questionStudio.manager.answer.incorrect");
  }
  return question.answer;
};

const questionStem = (question) =>
  question?.text ||
  question?.question ||
  question?.stem ||
  question?.title ||
  question?.content ||
  "";

const normalizeQuestion = (question = {}) => ({
  ...question,
  type: question.type || "choice",
  text: questionStem(question),
  options: Array.isArray(question.options) ? question.options : [],
  validationNote: question.validationNote || question.validationMessage || "",
  validated: question.validated ?? question.validationStatus,
});

const normalizeQuestions = (items = []) =>
  Array.isArray(items) ? items.map(normalizeQuestion) : [];

const toQuizQuestionType = (type) => {
  if (type === "choice" || type === "truefalse") return "SINGLE";
  return "SHORT";
};

const toQuizQuestionOptions = (question) => {
  if (question.type === "choice") return question.options || [];
  if (question.type === "truefalse")
    return question.options?.length
      ? question.options
      : [
          t("admin.questionStudio.manager.answer.correct"),
          t("admin.questionStudio.manager.answer.incorrect"),
        ];
  return null;
};

const toQuizPayloadQuestion = (question, index) => ({
  type: toQuizQuestionType(question.type),
  content: questionStem(question),
  options: toQuizQuestionOptions(question),
  answer: question.answer,
  score: question.score || 10,
  sort: index,
});

const loadSections = async () => {
  try {
    const { data } = await http.get("/api/sections", {
      params: { page: 1, size: 100 },
      silentHttpError: true,
    });
    sections.value = data.data?.records || data.data || [];
  } catch (error) {
    sections.value = [];
    console.warn("[AdminQuestionStudio] sections load failed", error);
  }
};

const generate = async () => {
  if (!sectionId.value) {
    ElMessage.warning(t("admin.questionStudio.manager.messages.selectSection"));
    return;
  }
  if (!questionTypes.value.length) {
    ElMessage.warning(t("admin.questionStudio.manager.messages.selectType"));
    return;
  }
  generating.value = true;
  try {
    const { data } = await http.post("/api/ai/quiz/generate", {
      sectionId: sectionId.value,
      types: questionTypes.value,
      count: questionCount.value,
      difficulty: difficulty.value,
      autoValidate: autoValidate.value,
    });
    const result = data.data || {};
    questions.value = normalizeQuestions(result.questions);
    stats.value = {
      requested: result.requested,
      generated: result.generated,
      validated: result.validated,
      passRate: result.passRate ? (result.passRate * 100).toFixed(1) : null,
      durationMs: result.durationMs,
    };
    activeTab.value = "validate";
    ElMessage.success(
      t("admin.questionStudio.manager.messages.generateSuccess", {
        count: result.generated || 0,
      }),
    );
  } catch (error) {
    ElMessage.error(
      error?.response?.data?.msg ||
        t("admin.questionStudio.manager.messages.generateFailed"),
    );
  } finally {
    generating.value = false;
  }
};

const handleFileChange = (file) => {
  selectedFile.value = file.raw;
};

const mimicExam = async () => {
  if (!selectedFile.value) {
    ElMessage.warning(t("admin.questionStudio.manager.messages.uploadPdf"));
    return;
  }
  mimicking.value = true;
  try {
    const formData = new FormData();
    formData.append("file", selectedFile.value);
    formData.append("count", mimicCount.value);
    const { data } = await http.post("/api/ai/quiz/mimic", formData, {
      headers: { "Content-Type": "multipart/form-data" },
    });
    const result = data.data || {};
    questions.value = normalizeQuestions(result.questions);
    stats.value = {
      requested: result.requested,
      generated: result.generated,
      validated: result.validated,
      passRate: result.passRate ? (result.passRate * 100).toFixed(1) : null,
      durationMs: result.durationMs,
    };
    activeTab.value = "validate";
    ElMessage.success(
      t("admin.questionStudio.manager.messages.mimicSuccess", {
        count: result.generated || 0,
      }),
    );
  } catch (error) {
    ElMessage.error(
      error?.response?.data?.msg ||
        t("admin.questionStudio.manager.messages.mimicFailed"),
    );
  } finally {
    mimicking.value = false;
  }
};

const validateSingle = async (question, index) => {
  question.validating = true;
  try {
    const { data } = await http.post("/api/ai/quiz/validate", {
      type: question.type,
      text: questionStem(question),
      options: question.options,
      answer: question.answer,
    });
    questions.value[index].validated = data.data?.valid ?? false;
    questions.value[index].validationNote = data.data?.note;
  } catch (error) {
    ElMessage.error(
      error?.response?.data?.msg ||
        t("admin.questionStudio.manager.messages.validateFailed"),
    );
  } finally {
    question.validating = false;
  }
};

const createQuizFromQuestions = async () => {
  if (!questions.value.length) {
    return;
  }
  if (!selectedSection.value?.courseId) {
    ElMessage.warning(t("admin.questionStudio.manager.messages.selectSection"));
    return;
  }
  creatingQuiz.value = true;
  try {
    const { data } = await http.post("/api/quizzes", {
      courseId: selectedSection.value.courseId,
      sectionId: sectionId.value,
      title: t("admin.questionStudio.manager.quizDraft.defaultTitle", {
        section: selectedSectionTitle.value,
      }),
      description: t("admin.questionStudio.manager.quizDraft.description"),
      durationMinutes: 30,
      shuffleQuestions: false,
    });
    const quiz = data.data;
    await http.post(
      `/api/quizzes/${quiz.id}/questions`,
      questions.value.map(toQuizPayloadQuestion),
    );
    ElMessage.success(
      t("admin.questionStudio.manager.messages.quizCreated", { id: quiz.id }),
    );
  } catch (error) {
    ElMessage.error(
      error?.response?.data?.msg ||
        t("admin.questionStudio.manager.messages.quizCreateFailed"),
    );
  } finally {
    creatingQuiz.value = false;
  }
};

onMounted(loadSections);
</script>

<style scoped>
.studio-metrics-bar {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-card);
  background: var(--surface-1);
  overflow: hidden;
}

.studio-metric-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 56px;
  padding: 12px 20px;
}

.studio-metric-item + .studio-metric-item {
  border-left: 1px solid var(--border-subtle);
}

.summary-label {
  font-size: 13px;
  color: var(--text-secondary);
  white-space: nowrap;
}

.summary-value {
  font-size: 20px;
  font-weight: 600;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.studio-split {
  display: grid;
  grid-template-columns: minmax(340px, 420px) minmax(0, 1fr);
  gap: 20px;
  align-items: start;
}

.studio-config-card,
.studio-review-card {
  border: 1px solid var(--border-default);
  border-radius: var(--radius-card);
  background: var(--surface-1);
  padding: 20px;
  min-width: 0;
}

.workspace-mode-bar {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px;
  margin-bottom: 20px;
  padding: 4px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-2);
}

.workspace-mode {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 40px;
  padding: 0 12px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 0.16s ease, color 0.16s ease;
}

.workspace-mode:hover:not(.is-active) {
  color: var(--text-primary);
}

.workspace-mode:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: -2px;
}

.workspace-mode.is-active {
  background: var(--surface-1);
  color: var(--color-primary);
  font-weight: 600;
  box-shadow: var(--shadow-xs);
}

.form-stack {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.form-stack :deep(.el-form-item) {
  margin-bottom: 0;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
}

.form-stack :deep(.el-form-item__label) {
  height: auto;
  line-height: 1.4;
  text-align: left;
  justify-content: flex-start;
  padding: 0;
  color: var(--text-primary);
  font-size: 13px;
  font-weight: 500;
}

.form-inline-pair {
  display: grid;
  grid-template-columns: 128px minmax(0, 1fr);
  gap: 12px;
  align-items: end;
}

.type-stack {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.auto-validate-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  min-height: 44px;
  padding: 8px 0;
  border: 0;
  border-top: 1px solid var(--border-subtle);
  border-bottom: 1px solid var(--border-subtle);
  background: transparent;
  color: var(--text-primary);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.switch-track {
  position: relative;
  width: 36px;
  height: 20px;
  border-radius: 999px;
  background: var(--border-strong, #475569);
  flex-shrink: 0;
  transition: background-color 0.16s ease;
}

.switch-thumb {
  position: absolute;
  top: 2px;
  left: 2px;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: var(--surface-1);
  transition: transform 0.16s ease;
}

.auto-validate-row.is-on .switch-track {
  background: var(--color-primary);
}

.auto-validate-row.is-on .switch-thumb {
  transform: translateX(16px);
}

.primary-btn--full {
  width: 100%;
}

.review-empty-workspace {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.section-pool-header h3 {
  margin: 0 0 4px;
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
}

.section-pool-header p {
  margin: 0;
  font-size: 13px;
  color: var(--text-secondary);
}

.section-pool-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.section-pool-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding: 12px 16px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-2);
  color: var(--text-primary);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.16s ease, background-color 0.16s ease;
}

.section-pool-item:hover {
  border-color: var(--border-default);
}

.section-pool-item.is-selected {
  border-color: rgba(var(--color-primary-rgb), 0.45);
  background: var(--color-primary-soft);
}

.section-pool-item strong {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.section-pool-item span {
  font-size: 12px;
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
  flex-shrink: 0;
}

.studio-workflow-steps {
  margin: 0;
  padding: 16px 20px;
  list-style: none;
  display: grid;
  gap: 8px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.5;
}

.workspace-panel {
  min-height: 190px;
}

.workspace-card :deep(.el-input__wrapper),
.workspace-card :deep(.el-select__wrapper),
.workspace-card :deep(.el-input-number .el-input__wrapper) {
  min-height: 44px;
  border-radius: var(--radius-md);
  background: var(--surface-1);
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.12) inset;
}

.workspace-card :deep(.el-input__wrapper.is-focus),
.workspace-card :deep(.el-select__wrapper.is-focused) {
  box-shadow:
    0 0 0 1px rgba(var(--color-primary-rgb), 0.3) inset,
    0 0 0 3px rgba(var(--color-primary-rgb), 0.08);
}

.compact-number {
  width: 100%;
}

.form-select {
  width: 100%;
}

.form-grid {
  display: grid;
  grid-template-columns: minmax(280px, 1fr) minmax(160px, 190px) minmax(
      220px,
      0.65fr
    );
  gap: 16px;
  align-items: end;
}

.type-row,
.action-row,
.question-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.type-row {
  justify-content: flex-start;
  margin: 10px 0 20px;
  flex-wrap: wrap;
}

.field-label {
  font-weight: 600;
  color: var(--color-text);
}

.type-options {
  display: grid !important;
  grid-template-columns: repeat(2, minmax(0, 1fr)) !important;
  gap: 8px;
  width: 100%;
}

.difficulty-options {
  display: grid !important;
  grid-template-columns: repeat(3, minmax(0, 1fr)) !important;
  gap: 4px;
  width: 100%;
  padding: 4px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-2);
}

.type-options :deep(.el-checkbox-button),
.difficulty-options :deep(.el-radio-button) {
  display: flex !important;
  width: 100%;
  min-width: 0;
  margin: 0;
}

.auto-validate-pill {
  min-height: 38px;
  padding: 0 16px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.16);
  border-radius: 999px;
  background: var(--surface-1);
  color: var(--color-text-secondary);
  font-size: 14px;
  font-weight: 700;
  cursor: pointer;
  box-shadow: 0 10px 20px rgba(17, 32, 51, 0.06);
  transition:
    background var(--transition-fast),
    border-color var(--transition-fast),
    color var(--transition-fast),
    transform var(--transition-fast),
    box-shadow var(--transition-fast);
}

.auto-validate-pill.is-on {
  border-color: rgba(var(--color-primary-rgb), 0.38);
  background: rgba(var(--color-primary-rgb), 0.1);
  color: var(--color-primary-dark);
  box-shadow: 0 12px 22px rgba(var(--color-primary-rgb), 0.1);
}

.auto-validate-pill:hover {
  transform: translateY(-1px);
}

.type-options :deep(.el-checkbox-button__inner),
.type-options :deep(.ep-checkbox-button__inner),
.difficulty-options :deep(.el-radio-button__inner),
.difficulty-options :deep(.ep-radio-button__inner) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  min-height: 36px;
  padding: 8px 12px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-2);
  color: var(--text-secondary);
  font-weight: 500;
  white-space: nowrap;
  box-shadow: none;
}

.difficulty-options :deep(.el-radio-button__inner),
.difficulty-options :deep(.ep-radio-button__inner) {
  border-color: transparent;
  background: transparent;
}

.type-options :deep(.el-checkbox-button__original),
.type-options :deep(.ep-checkbox-button__original),
.difficulty-options :deep(.el-radio-button__original-radio),
.difficulty-options :deep(.ep-radio-button__original-radio),
.type-row :deep(.el-switch__input),
.type-row :deep(.ep-switch__input) {
  position: absolute;
  width: 0;
  height: 0;
  margin: 0;
  opacity: 0;
  pointer-events: none;
}

.type-options :deep(.el-checkbox-button.is-checked .el-checkbox-button__inner),
.type-options :deep(.ep-checkbox-button.is-checked .ep-checkbox-button__inner),
.difficulty-options
  :deep(.el-radio-button__original-radio:checked + .el-radio-button__inner),
.difficulty-options
  :deep(.ep-radio-button__original-radio:checked + .ep-radio-button__inner) {
  border-color: rgba(var(--color-primary-rgb), 0.38);
  background: rgba(var(--color-primary-rgb), 0.1);
  color: var(--color-primary-dark);
}

.type-options :deep(.el-checkbox-button:first-child .el-checkbox-button__inner),
.type-options :deep(.el-checkbox-button:last-child .el-checkbox-button__inner),
.type-options :deep(.ep-checkbox-button:first-child .ep-checkbox-button__inner),
.type-options :deep(.ep-checkbox-button:last-child .ep-checkbox-button__inner),
.difficulty-options :deep(.el-radio-button:first-child .el-radio-button__inner),
.difficulty-options :deep(.el-radio-button:last-child .el-radio-button__inner),
.difficulty-options :deep(.ep-radio-button:first-child .ep-radio-button__inner),
.difficulty-options :deep(.ep-radio-button:last-child .ep-radio-button__inner) {
  border-radius: var(--radius-sm);
}

.primary-btn,
.ghost-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 44px;
  padding: 0 18px;
  border-radius: var(--radius-card);
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.primary-btn {
  border: 1px solid transparent;
  background: var(--color-primary);
  color: var(--text-inverse);
  text-shadow: none;
  box-shadow: 0 16px 30px rgba(var(--color-primary-rgb), 0.18);
}

.primary-btn span,
.primary-btn svg {
  color: var(--text-inverse);
  stroke: currentColor;
}

.primary-btn:hover:not(:disabled) {
  background: var(--color-primary-dark);
  transform: translateY(-1px);
}

.primary-btn:disabled {
  cursor: not-allowed;
  opacity: 0.68;
}

.ghost-btn {
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--surface-2);
  color: var(--color-text);
}

.question-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.review-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
  padding: 16px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-card);
  background: var(--surface-1);
}

.review-toolbar > div {
  display: grid;
  gap: 4px;
}

.review-toolbar strong {
  color: var(--color-text);
  font-size: 15px;
}

.review-toolbar span {
  color: var(--color-text-secondary);
  font-size: 13px;
}

.question-card {
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  border-radius: var(--radius-card);
  padding: 16px;
  background: var(--surface-2);
}

.question-head {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}

.question-type,
.question-difficulty,
.status-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 28px;
  padding: 0 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}

.question-type,
.question-difficulty {
  background: rgba(var(--color-primary-rgb), 0.1);
  color: var(--color-primary-dark);
}

.status-pill--success {
  background: rgba(16, 185, 129, 0.12);
  color: #047857;
}

.status-pill--warning {
  background: rgba(245, 158, 11, 0.12);
  color: #b45309;
}

.question-card h3,
.answer-row,
.validation-note,
.empty-state p {
  margin: 0;
}

.question-card h3 {
  color: var(--color-text);
  font-size: 18px;
  font-weight: 600;
  line-height: 1.55;
  letter-spacing: -0.01em;
}

.option-list {
  margin: 10px 0;
  padding-left: 18px;
  color: var(--color-text-secondary);
}

.answer-row,
.validation-note {
  margin-top: 10px;
  color: var(--color-text-secondary);
  line-height: 1.6;
}

.empty-state {
  display: flex;
  align-items: center;
  gap: 12px;
  color: var(--color-text-secondary);
}

@media (max-width: 1100px) {
  .studio-metrics-bar {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .studio-split {
    grid-template-columns: 1fr;
  }

  .form-inline-pair,
  .section-pool-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .studio-metrics-bar {
    grid-template-columns: 1fr;
  }

  .studio-metric-item + .studio-metric-item {
    border-left: 0;
    border-top: 1px solid var(--border-subtle);
  }

  .review-toolbar {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
