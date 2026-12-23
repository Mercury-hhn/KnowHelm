<template>
  <div class="teach-quiz-page">
    <section class="hero-panel">
      <div class="hero-copy">
        <span class="hero-kicker">{{ t("teachQuizPage.hero.kicker") }}</span>
        <h1 class="hero-title">{{ t("teachQuizPage.hero.title") }}</h1>
        <p class="hero-subtitle">{{ t("teachQuizPage.hero.subtitle") }}</p>
      </div>
      <div class="hero-actions">
        <button
          type="button"
          class="ghost-btn"
          :disabled="!selectedCourseId || createUncertain"
          @click="showCreateDialog = true"
        >
          {{ t("teachQuizPage.actions.create") }}
        </button>
      </div>
    </section>

    <div v-if="createUncertain" class="state-tip" role="alert">
      <p>{{ t("teach.assessmentWorkflow.unknownWrite") }}</p>
      <button type="button" class="row-action" @click="retryList">
        {{ t("common.retry") }}
      </button>
      <button type="button" class="row-action" @click="discardCreateDraft">
        {{ t("common.cancel") }}
      </button>
    </div>

    <section class="filter-bar">
      <div class="filter-copy">
        <span class="filter-kicker">{{
          t("teachQuizPage.filters.kicker")
        }}</span>
        <strong>{{ t("teachQuizPage.filters.course") }}</strong>
      </div>
      <div class="filter-control">
        <el-select
          v-model="selectedCourseId"
          class="filter-select"
          fit-input-width
          popper-class="quiz-scope-popper"
          :aria-label="t('teachQuizPage.filters.course')"
          :placeholder="t('teachQuizPage.filters.coursePlaceholder')"
          clearable
          @change="handleCourseChange"
        >
          <el-option
            v-for="c in courses"
            :key="c.id"
            :label="c.title"
            :value="c.id"
          />
        </el-select>
      </div>
    </section>

    <div v-if="coursesLoading" class="state-tip" aria-live="polite">
      {{ t("teachQuizPage.states.loading") }}
    </div>
    <div v-else-if="coursesError" class="state-tip" role="alert">
      <p>{{ coursesError }}</p>
      <button type="button" class="row-action" @click="loadTeachingCourses">
        {{ t("common.retry") }}
      </button>
    </div>
    <section v-if="selectedCourseId" class="quiz-list">
      <div v-if="loading" class="state-tip">
        {{ t("teachQuizPage.states.loading") }}
      </div>
      <div
        v-else-if="listLoadError"
        class="state-tip state-tip--empty"
        role="alert"
      >
        <strong>{{ t("teachQuizPage.states.listLoadFailedTitle") }}</strong>
        <span>{{ listLoadError }}</span>
        <button type="button" class="row-action" @click="retryList">
          {{ t("teachQuizPage.actions.retry") }}
        </button>
      </div>
      <div v-else-if="quizzes.length === 0" class="state-tip state-tip--empty">
        <strong>{{ t("teachQuizPage.empty.noQuizTitle") }}</strong>
        <span>{{ t("teachQuizPage.empty.noQuizDescription") }}</span>
        <button
          type="button"
          class="primary-btn"
          :disabled="createUncertain"
          @click="showCreateDialog = true"
        >
          {{ t("teachQuizPage.actions.create") }}
        </button>
      </div>
      <article v-for="q in quizzes" v-else :key="q.id" class="quiz-card">
        <div class="quiz-card-main">
          <div>
            <h3 class="quiz-title">{{ q.title }}</h3>
            <p class="quiz-meta">
              <span class="badge" :class="statusClass(q.status)">{{
                statusLabel(q.status)
              }}</span>
              ·
              {{
                t("teachQuizPage.card.meta", {
                  count: q.questionCount,
                  duration: q.durationMinutes,
                })
              }}
            </p>
          </div>
          <div class="quiz-card-actions">
            <button type="button" class="row-action" @click="openDetail(q)">
              {{ t("teachQuizPage.actions.manageQuestions") }}
            </button>
            <button
              type="button"
              class="row-action"
              :disabled="q.status === 'DRAFT'"
              @click="viewResults(q)"
            >
              {{ t("teachQuizPage.actions.viewResults") }}
            </button>
            <button
              v-if="q.status === 'DRAFT'"
              type="button"
              class="primary-btn"
              :disabled="isPublishing(q.id)"
              @click="publishQuiz(q)"
            >
              {{ t("teachQuizPage.actions.publish") }}
            </button>
          </div>
        </div>
      </article>
    </section>
    <section
      v-else-if="!coursesLoading && !coursesError"
      class="course-empty-state"
    >
      <div class="empty-orbit">01</div>
      <strong>{{ t("teachQuizPage.empty.selectCourseTitle") }}</strong>
      <span>{{ t("teachQuizPage.empty.selectCourseDescription") }}</span>
    </section>

    <el-dialog
      v-model="showCreateDialog"
      :title="t('teachQuizPage.dialogs.createTitle')"
      width="min(520px, 92vw)"
      class="teach-dialog quiz-editor-dialog"
      :before-close="beforeCloseCreate"
      :close-on-click-modal="!creating"
      :close-on-press-escape="!creating"
    >
      <el-form
        label-position="top"
        class="dialog-form"
        :disabled="creating || createUncertain"
      >
        <el-form-item :label="t('teachQuizPage.form.title')">
          <el-input
            v-model="createForm.title"
            :placeholder="t('teachQuizPage.form.titlePlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('teachQuizPage.form.description')">
          <el-input
            v-model="createForm.description"
            type="textarea"
            :rows="2"
            :placeholder="t('teachQuizPage.form.optional')"
          />
        </el-form-item>
        <el-form-item :label="t('teachQuizPage.form.duration')">
          <el-input-number
            v-model="createForm.durationMinutes"
            :aria-label="t('teachQuizPage.aria.duration')"
            class="compact-number"
            :min="5"
            :max="240"
          />
        </el-form-item>
        <el-form-item :label="t('teachQuizPage.form.shuffle')">
          <div class="switch-row">
            <el-switch v-model="createForm.shuffleQuestions" />
            <span>{{ t("teachQuizPage.form.shuffleHint") }}</span>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="creating" @click="closeCreateDialog">{{
          t("teachQuizPage.actions.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="creating"
          :disabled="createUncertain"
          @click="createQuiz"
          >{{ t("teachQuizPage.actions.createSubmit") }}</el-button
        >
      </template>
    </el-dialog>

    <el-dialog
      v-model="showDetailDialog"
      :title="
        t('teachQuizPage.dialogs.detailTitle', {
          title: detailQuiz?.title || '',
        })
      "
      width="min(760px, 92vw)"
      class="teach-dialog quiz-editor-dialog"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :before-close="handleDetailBeforeClose"
    >
      <div v-if="detailLoading" class="state-tip">
        {{ t("teachQuizPage.states.loading") }}
      </div>
      <div
        v-else-if="detailLoadError"
        class="state-tip state-tip--empty"
        role="alert"
      >
        <strong>{{ t("teachQuizPage.states.detailLoadFailedTitle") }}</strong>
        <span>{{ detailLoadError }}</span>
        <button type="button" class="row-action" @click="retryDetail">
          {{ t("teachQuizPage.actions.retry") }}
        </button>
      </div>
      <div v-if="questionsUncertain" class="state-tip" role="alert">
        <p>{{ t("teach.assessmentWorkflow.unknownWrite") }}</p>
        <button
          type="button"
          class="row-action"
          @click="refreshQuestionOutcome"
        >
          {{ t("common.retry") }}
        </button>
      </div>
      <div v-if="!detailLoading && !detailLoadError" class="question-editor">
        <div
          v-for="(q, idx) in editQuestions"
          :key="`q-${q.id ?? idx}`"
          class="question-item"
        >
          <div class="question-header">
            <span class="question-num">{{
              t("teachQuizPage.editor.questionNo", { index: idx + 1 })
            }}</span>
            <div class="question-controls">
              <el-select
                v-model="q.type"
                class="type-select"
                size="small"
                :placeholder="t('teachQuizPage.editor.typePlaceholder')"
                :disabled="saving || questionsUncertain"
                @change="normalizeQuestionAnswer(q)"
              >
                <el-option
                  :label="t('teachQuizPage.types.single')"
                  value="SINGLE"
                />
                <el-option
                  :label="t('teachQuizPage.types.multi')"
                  value="MULTI"
                />
                <el-option
                  :label="t('teachQuizPage.types.short')"
                  value="SHORT"
                />
              </el-select>
              <div class="score-field">
                <el-input-number
                  v-model="q.score"
                  :aria-label="t('teachQuizPage.aria.score')"
                  class="score-input"
                  :min="1"
                  :max="50"
                  size="small"
                  :disabled="saving || questionsUncertain"
                />
                <span>{{ t("teachQuizPage.editor.points") }}</span>
              </div>
            </div>
            <button
              type="button"
              class="del-btn"
              :aria-label="t('teachQuizPage.aria.deleteQuestion')"
              :disabled="saving || questionsUncertain"
              @click="editQuestions.splice(idx, 1)"
            >
              ✕
            </button>
          </div>
          <el-input
            v-model="q.content"
            type="textarea"
            :rows="2"
            :placeholder="t('teachQuizPage.editor.contentPlaceholder')"
            class="question-content-input"
            :disabled="saving || questionsUncertain"
          />
          <template v-if="q.type !== 'SHORT'">
            <div
              v-for="(opt, oi) in q.options"
              :key="`opt-${idx}-${oi}`"
              class="option-row"
            >
              <span class="opt-label">{{ String.fromCharCode(65 + oi) }}.</span>
              <el-input
                v-model="q.options[oi]"
                :placeholder="t('teachQuizPage.editor.optionPlaceholder')"
                class="option-input"
                :disabled="saving || questionsUncertain"
              />
              <button
                type="button"
                class="del-btn"
                :aria-label="t('teachQuizPage.aria.deleteOption')"
                :disabled="saving || questionsUncertain"
                @click="q.options.splice(oi, 1)"
              >
                ✕
              </button>
            </div>
            <button
              type="button"
              class="add-opt-btn"
              :disabled="saving || questionsUncertain"
              @click="q.options.push('')"
            >
              {{ t("teachQuizPage.actions.addOption") }}
            </button>
            <div class="answer-row">
              <span class="answer-label">{{
                t("teachQuizPage.editor.correctAnswer")
              }}</span>
              <template v-if="q.type === 'SINGLE'">
                <el-select
                  v-model="q.answer"
                  class="answer-select"
                  size="small"
                  :placeholder="t('teachQuizPage.editor.answerPlaceholder')"
                  :disabled="saving || questionsUncertain"
                >
                  <el-option
                    v-for="(opt, oi) in q.options"
                    :key="oi"
                    :label="String.fromCharCode(65 + oi)"
                    :value="String.fromCharCode(65 + oi)"
                  />
                </el-select>
              </template>
              <template v-else>
                <el-checkbox-group
                  v-model="q.answer"
                  class="multi-answer-group"
                  :disabled="saving || questionsUncertain"
                >
                  <el-checkbox-button
                    v-for="(opt, oi) in q.options"
                    :key="oi"
                    :value="String.fromCharCode(65 + oi)"
                  >
                    {{ String.fromCharCode(65 + oi) }}
                  </el-checkbox-button>
                </el-checkbox-group>
              </template>
            </div>
          </template>
        </div>
        <button
          type="button"
          class="add-question-btn"
          :disabled="saving || questionsUncertain"
          @click="addQuestion"
        >
          {{ t("teachQuizPage.actions.addQuestion") }}
        </button>
      </div>
      <template #footer>
        <el-button
          :disabled="saving || questionsUncertain"
          @click="closeDetailDialog"
          >{{ t("teachQuizPage.actions.cancel") }}</el-button
        >
        <el-button
          type="primary"
          :loading="saving"
          :disabled="!canSaveDetail"
          @click="saveQuestions"
        >
          {{ t("teachQuizPage.actions.saveQuestions") }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="showResultsDialog"
      :title="
        t('teachQuizPage.dialogs.resultsTitle', {
          title: resultsQuiz?.title || '',
        })
      "
      width="min(600px, 92vw)"
      class="teach-dialog quiz-editor-dialog"
    >
      <div v-if="loadingResults" class="state-tip">
        {{ t("teachQuizPage.states.loading") }}
      </div>
      <div
        v-else-if="resultsLoadError"
        class="state-tip state-tip--empty"
        role="alert"
      >
        <strong>{{ t("teachQuizPage.states.resultsLoadFailedTitle") }}</strong>
        <span>{{ resultsLoadError }}</span>
        <button type="button" class="row-action" @click="retryResults">
          {{ t("teachQuizPage.actions.retry") }}
        </button>
      </div>
      <div v-else-if="results.length === 0" class="state-tip state-tip--empty">
        <strong>{{ t("teachQuizPage.results.emptyTitle") }}</strong>
        <span>{{ t("teachQuizPage.results.emptyDescription") }}</span>
      </div>
      <el-table v-else :data="results" class="results-table">
        <el-table-column
          prop="userId"
          :label="t('teachQuizPage.results.studentId')"
          min-width="140"
        />
        <el-table-column
          :label="t('teachQuizPage.results.score')"
          min-width="120"
        >
          <template #default="{ row }">
            {{ row.score ?? "-" }}
          </template>
        </el-table-column>
        <el-table-column
          :label="t('teachQuizPage.results.submittedAt')"
          min-width="180"
        >
          <template #default="{ row }">
            {{ formatDate(row.submittedAt) }}
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="showResultsDialog = false">{{
          t("teachQuizPage.actions.close")
        }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { useTeachQuiz } from "./teachQuiz/useTeachQuiz";

const {
  t, auth, courses, coursesLoading, coursesError, selectedCourseId, acceptedCourseId,
  quizzes, loading, listLoadError, showCreateDialog, creating, createUncertain,
  createForm, emptyCreateForm, mayDiscardCreate, closeCreateDialog, beforeCloseCreate,
  showDetailDialog, detailQuiz, detailCourseId, editQuestions, questionsBaseline,
  saving, questionsUncertain, pendingQuestionPayload, detailLoading, detailLoadError,
  showResultsDialog, resultsQuiz, results, loadingResults, resultsLoadError,
  publishingTokens, disposed, teachingRequestId, courseRequestId, courseEpoch,
  detailRequestId, resultsRequestId, createToken, publishToken, courseSelectionId,
  formatDate, statusLabel, statusClass, loadTeachingCourses, isSameCourse,
  isCurrentCourse, isSameDetailTarget, isSameResultsTarget, isPublishing,
  beginPublishing, finishPublishing, canSaveDetail, resetDetailState,
  resetResultsState, hasCreateDraft, hasQuestionDraft, mayLeaveDrafts,
  handleCourseChange, loadQuizzes, retryList, createQuiz, discardCreateDraft,
  publishQuiz, openDetail, retryDetail, closeDetailDialog, handleDetailBeforeClose,
  addQuestion, normalizeQuestionAnswer, canonicalQuestion, refreshQuestionOutcome,
  saveQuestions, viewResults, retryResults, parseJson, parseAnswer,
} = useTeachQuiz();
</script>

<style scoped src="./teachQuiz/TeachQuizPage.part1.scoped.css"></style>

<style scoped src="./teachQuiz/TeachQuizPage.part2.scoped.css"></style>

<style src="./teachQuiz/TeachQuizPage.global.css"></style>
