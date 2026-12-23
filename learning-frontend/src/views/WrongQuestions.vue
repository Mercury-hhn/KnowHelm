<template>
  <div class="wrong-questions-page">
    <section class="workspace-header">
      <div class="workspace-copy">
        <StudentCourseContext
          :eyebrow="t('studentCourseContext.eyebrow')"
          :title="t('wrongQuestionsPage.hero.title')"
          :description="t('wrongQuestionsPage.hero.subtitle')"
          :course-label="t('common.currentCourse')"
          :course-name="currentCourseName"
          :course-hint="currentCourseHint"
          :primary-label="t('common.returnCourse')"
          :primary-to="currentCourseDetailTo"
          :secondary-label="t('common.viewPath')"
          :secondary-to="currentCoursePathTo"
          compact
        />
        <div class="workspace-actions">
          <button
            type="button"
            class="btn btn-outline"
            :disabled="exportingAnki"
            @click="exportAnkiCards"
          >
            <Download :size="18" />
            {{ t("wrongQuestionsPage.actions.exportAnki") }}
          </button>
          <button
            type="button"
            class="btn btn-outline"
            @click="showCreateDialog = true"
          >
            <FileQuestion :size="18" />
            {{ t("wrongQuestionsPage.actions.manualAdd") }}
          </button>
          <button
            v-if="stats.unmastered > 0"
            type="button"
            class="btn btn-primary"
            @click="startReview"
          >
            <RefreshCw :size="18" />
            {{
              t("wrongQuestionsPage.actions.startReview", {
                count: stats.unmastered,
              })
            }}
          </button>
        </div>
      </div>

      <div class="workspace-side">
        <StudentMetricRail :items="summaryRailItems" compact />
      </div>
    </section>

    <section class="filter-panel">
      <div
        class="filter-tabs"
        role="group"
        :aria-label="t('wrongQuestionsPage.filters.ariaLabel')"
      >
        <button
          type="button"
          :aria-pressed="filter === 'all'"
          :class="{ active: filter === 'all' }"
          @click="filter = 'all'"
        >
          {{ t("wrongQuestionsPage.filters.all") }}
        </button>
        <button
          type="button"
          :aria-pressed="filter === 'unmastered'"
          :class="{ active: filter === 'unmastered' }"
          @click="filter = 'unmastered'"
        >
          {{ t("wrongQuestionsPage.filters.unmastered") }}
        </button>
        <button
          type="button"
          :aria-pressed="filter === 'mastered'"
          :class="{ active: filter === 'mastered' }"
          @click="filter = 'mastered'"
        >
          {{ t("wrongQuestionsPage.filters.mastered") }}
        </button>
      </div>
    </section>

    <section class="content-panel">
      <div v-if="loading" class="empty-state" role="status">
        {{ t("common.loading") }}
      </div>
      <div
        v-else-if="loadError || uncertainWrites.size || createUncertain"
        class="empty-state"
        role="alert"
      >
        <p>
          {{
            loadError ||
            t(
              "wrongQuestionsPage.messages.saveUnknown",
              "保存结果未知，请核对列表后再操作",
            )
          }}
        </p>
        <button type="button" class="btn btn-outline" @click="loadQuestions">
          {{ t("common.retry") }}
        </button>
      </div>
      <div v-else-if="filteredQuestions.length > 0" class="questions-list">
        <article
          v-for="question in filteredQuestions"
          :key="question.id"
          class="question-card"
          :class="{ mastered: question.mastered }"
        >
          <div class="question-card__layout">
            <aside class="question-card__aside">
              <span
                class="question-status"
                :class="question.mastered ? 'mastered' : 'unmastered'"
              >
                {{
                  question.mastered == null
                    ? "--"
                    : question.mastered
                      ? t("wrongQuestionsPage.status.mastered")
                      : t("wrongQuestionsPage.status.unmastered")
                }}
              </span>
              <div class="mastery-signal">
                <span>{{ t("wrongQuestionsPage.card.feedbackLabel") }}</span>
                <strong>{{
                  question.mastered == null
                    ? "--"
                    : question.mastered
                      ? t("wrongQuestionsPage.card.readyState")
                      : t("wrongQuestionsPage.card.needReviewState")
                }}</strong>
              </div>
              <button
                class="btn btn-mastery"
                :class="{ 'is-mastered': question.mastered }"
                type="button"
                :disabled="!canWrite(question) || question.mastered == null"
                @click="toggleMastered(question)"
              >
                <CheckCircle :size="16" />
                {{
                  question.mastered == null
                    ? "--"
                    : question.mastered
                      ? t("wrongQuestionsPage.actions.markUnmastered")
                      : t("wrongQuestionsPage.actions.markMastered")
                }}
              </button>
            </aside>

            <div class="question-card__main">
              <div class="question-header">
                <span v-if="question.courseId" class="question-source">
                  {{
                    t("wrongQuestionsPage.card.courseId", {
                      id: question.courseId,
                    })
                  }}
                </span>
                <span class="question-source is-muted">
                  <Clock :size="14" />
                  {{ formatDate(question.createdAt) }}
                </span>
              </div>

              <button
                v-if="positiveId(question.assignmentId)"
                type="button"
                class="btn btn-outline"
                @click="
                  router.push({
                    path: '/assignments',
                    query: { assignmentId: String(question.assignmentId) },
                  })
                "
              >
                {{ t("wrongQuestionsPage.actions.openOriginal", "查看原作业") }}
              </button>
              <div class="question-content">
                <h3>{{ t("wrongQuestionsPage.card.questionTitle") }}</h3>
                <p>{{ getQuestionContent(question) }}</p>
              </div>

              <div class="answers-row">
                <div class="answer-box wrong">
                  <span class="label">{{
                    t("wrongQuestionsPage.card.userAnswer")
                  }}</span>
                  <span class="value">{{
                    getAnswerText(question.userAnswer, "unanswered")
                  }}</span>
                </div>
                <div class="answer-box correct">
                  <span class="label">{{
                    t("wrongQuestionsPage.card.correctAnswer")
                  }}</span>
                  <span class="value">{{
                    getAnswerText(question.correctAnswer, "notProvided")
                  }}</span>
                </div>
              </div>

              <div v-if="question.explanation" class="explanation-section">
                <h4>
                  <Sparkles :size="16" />
                  {{ t("wrongQuestionsPage.card.aiExplanation") }}
                </h4>
                <div
                  class="explanation-content"
                  v-html="formatExplanation(question.explanation)"
                ></div>
                <div
                  v-if="questionEvidence(question).length"
                  class="wrong-evidence"
                >
                  <span class="wrong-evidence__label">{{
                    t("wrongQuestionsPage.card.evidenceTitle")
                  }}</span>
                  <div class="wrong-evidence__list">
                    <button
                      v-for="item in questionEvidence(question)"
                      :key="`${item.type || 'evidence'}-${item.sourceId || item.title}`"
                      type="button"
                      class="wrong-evidence__item"
                      @click="openEvidence(item, question)"
                    >
                      <strong>{{
                        item.title ||
                        item.source ||
                        t("wrongQuestionsPage.card.evidenceFallbackTitle")
                      }}</strong>
                      <small>{{
                        item.snippet ||
                        item.content ||
                        t("wrongQuestionsPage.card.evidenceFallbackSnippet")
                      }}</small>
                      <em v-if="item.valid === false">{{
                        t("wrongQuestionsPage.card.evidenceInvalid")
                      }}</em>
                    </button>
                  </div>
                </div>
                <div v-else class="wrong-evidence wrong-evidence--empty">
                  {{ t("wrongQuestionsPage.card.evidenceEmpty") }}
                </div>
              </div>

              <div
                class="question-toolbox"
                :aria-label="t('wrongQuestionsPage.card.secondaryTools')"
              >
                <span class="toolbox-label">{{
                  t("wrongQuestionsPage.card.secondaryTools")
                }}</span>
                <button
                  class="tool-button"
                  type="button"
                  :disabled="!canWrite(question) || explaining != null"
                  @click="explainQuestion(question)"
                >
                  <Loader2
                    v-if="explaining === question.id"
                    :size="15"
                    class="spin"
                  />
                  <Sparkles v-else :size="15" />
                  {{
                    explaining === question.id
                      ? t("wrongQuestionsPage.actions.aiLoading")
                      : question.explanation
                        ? t("wrongQuestionsPage.actions.refreshEvidence")
                        : t("wrongQuestionsPage.actions.aiExplain")
                  }}
                </button>
                <button
                  class="tool-button"
                  type="button"
                  :disabled="!canWrite(question) || generatingSimilar != null"
                  @click="generateSimilar(question)"
                >
                  <Loader2
                    v-if="generatingSimilar === question.id"
                    :size="15"
                    class="spin"
                  />
                  <TrendingUp v-else :size="15" />
                  {{
                    generatingSimilar === question.id
                      ? t("wrongQuestionsPage.actions.aiSimilarLoading")
                      : t("wrongQuestionsPage.actions.aiSimilar")
                  }}
                </button>
                <button
                  class="tool-button is-danger"
                  type="button"
                  :disabled="!canWrite(question)"
                  @click="deleteQuestion(question)"
                >
                  <Trash2 :size="15" />
                  {{ t("wrongQuestionsPage.actions.delete") }}
                </button>
              </div>
            </div>
          </div>

          <div
            v-if="similarQuestions[question.id]"
            class="similar-question-section"
          >
            <h4>
              <TrendingUp :size="16" />
              {{ t("wrongQuestionsPage.similar.title") }}
            </h4>
            <p class="similar-question-text">
              {{ similarQuestions[question.id].question }}
            </p>
            <details class="similar-answer-details">
              <summary>
                {{ t("wrongQuestionsPage.similar.showAnswer") }}
              </summary>
              <div class="similar-answer-body">
                <div class="answer-box correct similar-answer-reference">
                  <span class="label">{{
                    t("wrongQuestionsPage.similar.referenceAnswer")
                  }}</span>
                  <span class="value">{{
                    similarQuestions[question.id].answer
                  }}</span>
                </div>
                <div class="similar-explanation">
                  {{ similarQuestions[question.id].explanation }}
                </div>
              </div>
            </details>
          </div>

          <div class="question-footer">
            <span>
              <Clock :size="14" />
              {{ formatDate(question.createdAt) }}
            </span>
            <span v-if="question.reviewCount > 0">
              {{
                t("wrongQuestionsPage.card.reviewCount", {
                  count: question.reviewCount,
                })
              }}
            </span>
          </div>
        </article>
      </div>

      <div v-else class="empty-state">
        <div class="empty-state__icon">
          <BookX :size="42" />
        </div>
        <div>
          <h3>{{ emptyTitle }}</h3>
          <p>{{ emptyDescription }}</p>
        </div>
        <button
          type="button"
          class="btn btn-primary"
          @click="showCreateDialog = true"
        >
          <FileQuestion :size="18" />
          {{ t("wrongQuestionsPage.actions.manualAdd") }}
        </button>
      </div>
    </section>

    <WrongQuestionReviewModal />

    <WrongQuestionCreateDialog />
  </div>
</template>

<script setup>
import { provide, ref } from "vue";
import { ElMessage } from "element-plus";
import http from "@/api/http";
import StudentCourseContext from "@/components/student/StudentCourseContext.vue";
import StudentMetricRail from "@/components/student/StudentMetricRail.vue";
import {
  BookX,
  RefreshCw,
  FileQuestion,
  CheckCircle,
  TrendingUp,
  Sparkles,
  Trash2,
  Clock,
  X,
  Loader2,
  Download,
} from "lucide-vue-next";
import WrongQuestionReviewModal from "./wrongQuestions/WrongQuestionReviewModal.vue";
import WrongQuestionCreateDialog from "./wrongQuestions/WrongQuestionCreateDialog.vue";
import { useWrongQuestions, WRONGQUESTIONS_CONTEXT_KEY } from "./wrongQuestions/useWrongQuestions";

const ctx = useWrongQuestions();
provide(WRONGQUESTIONS_CONTEXT_KEY, ctx);
const {
  t, locale, router, route, auth, positiveId, requestedCourseId, loading, loadError,
  pending, uncertainWrites, createUncertain, createAttempt, epoch, loadVersion,
  disposed, active, validQuestion, isPending, unknownWrite, canWrite, courses,
  questions, stats, filter, explaining, generatingSimilar, similarQuestions,
  showCreateDialog, creating, createForm, reviewMode, reviewQuestions,
  currentReviewIndex, showAnswer, reviewDialogRef, reviewCloseRef, reviewQuestionRef,
  reviewOpenerRef, reviewBodyOverflow, filteredQuestions, currentReviewQuestion,
  currentCourseId, currentCourse, currentCourseName, currentCourseDetailTo,
  currentCoursePathTo, currentCourseHint, emptyTitle, emptyDescription, summaryHints,
  summaryRailItems, toSafeNumber, firstText, extractList, normalizeWrongQuestion,
  getQuestionContent, getAnswerText, loadQuestions, loadCourseOptions, explainQuestion,
  questionEvidence, openEvidence, toggleMastered, deleteQuestion,
  getReviewFocusableElements, lockReviewScroll, unlockReviewScroll, closeReview,
  handleReviewKeydown, revealReviewAnswer, startReview, resetCreateForm,
  createQuestion, generateSimilar, markMasteredInReview, nextReviewQuestion,
  formatDate, formatExplanation, hasDraft, allowLeave, beforeUnload,
} = ctx;

const exportingAnki = ref(false);
const exportAnkiCards = async () => {
  if (exportingAnki.value) return;
  exportingAnki.value = true;
  try {
    const params = {};
    if (currentCourseId.value) params.courseId = currentCourseId.value;
    const res = await http.get("/learn/wrong-questions/export/anki", {
      params,
      responseType: "blob",
    });
    const url = URL.createObjectURL(res.data);
    const a = document.createElement("a");
    a.href = url;
    a.download = "wrong-questions-anki.csv";
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  } catch {
    ElMessage.error(t("wrongQuestionsPage.actions.exportFailed"));
  } finally {
    exportingAnki.value = false;
  }
};
</script>

<style scoped src="./wrongQuestions/WrongQuestions.part1.scoped.css"></style>

<style scoped src="./wrongQuestions/WrongQuestions.part2.scoped.css"></style>

<style scoped src="./wrongQuestions/WrongQuestions.part3.scoped.css"></style>
