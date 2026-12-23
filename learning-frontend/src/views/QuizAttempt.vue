<template>
  <div class="quiz-attempt-page">
    <div v-if="loading" class="fullscreen-center">
      <div class="spinner" />
      <p>{{ t("quizAttempt.states.loading") }}</p>
    </div>

    <div v-else-if="loadError" class="fullscreen-center quiz-state-wrap">
      <section
        class="quiz-state-card quiz-state-card--error"
        role="alert"
        aria-live="polite"
      >
        <div class="quiz-state-mark" aria-hidden="true">!</div>
        <p class="quiz-state-kicker">
          {{ t("quizAttempt.states.loadFailedKicker") }}
        </p>
        <h1>{{ t("quizAttempt.states.loadFailedTitle") }}</h1>
        <p class="quiz-state-description">
          {{ t("quizAttempt.states.loadFailedDescription") }}
        </p>
        <p class="quiz-state-detail">{{ loadError }}</p>
        <div class="quiz-state-actions">
          <button class="primary-btn" type="button" @click="retryLoad">
            {{ t("quizAttempt.actions.retry") }}
          </button>
          <button class="ghost-btn" type="button" @click="goAssignments">
            {{ t("quizAttempt.actions.backToAssignments") }}
          </button>
        </div>
      </section>
    </div>

    <div v-else-if="submitted" class="fullscreen-center result-panel">
      <div class="result-icon" aria-hidden="true">
        <CheckCircle2 :size="48" />
      </div>
      <h1>
        {{
          t(
            pendingReview
              ? "quizAttempt.result.pendingTitle"
              : "quizAttempt.result.title",
          )
        }}
      </h1>
      <p class="result-score">
        {{ t("quizAttempt.result.scoreLabel")
        }}<strong>{{
          pendingReview
            ? t("quizAttempt.result.pendingScore")
            : (attempt?.score ?? t("quizAttempt.result.pendingScore"))
        }}</strong>
      </p>
      <p class="result-hint">
        {{
          t(
            pendingReview
              ? "quizAttempt.result.pendingHint"
              : "quizAttempt.result.hint",
          )
        }}
      </p>
      <section
        v-if="!pendingReview && attempt?.feedback"
        class="result-feedback"
        aria-labelledby="quiz-feedback-title"
      >
        <h2 id="quiz-feedback-title">
          {{ t("quizAttempt.result.feedbackTitle") }}
        </h2>
        <p>{{ attempt.feedback }}</p>
      </section>
      <button type="button" class="primary-btn" @click="leaveQuizPage">
        {{ t("quizAttempt.actions.back") }}
      </button>
    </div>

    <template v-else-if="quiz && hasQuestions">
      <header class="quiz-header">
        <div class="quiz-header-left">
          <h2 class="quiz-title-bar">{{ quiz.title }}</h2>
          <span
            id="quiz-question-progress"
            class="progress-label"
            aria-live="polite"
            aria-atomic="true"
            >{{ currentIndex + 1 }} / {{ questions.length }}</span
          >
        </div>
        <div class="quiz-header-right">
          <div class="timer" :class="{ warning: timeLeft < 120 }">
            <Clock3 :size="16" aria-hidden="true" />
            <span>{{ formatTime(timeLeft) }}</span>
          </div>
          <button
            type="button"
            class="submit-btn"
            :disabled="submitting || submitUncertain || timeLeft === 0"
            :aria-busy="submitting ? 'true' : 'false'"
            @click="confirmSubmit"
          >
            {{
              submitting
                ? t("quizAttempt.actions.submitPaper") + "..."
                : t("quizAttempt.actions.submitPaper")
            }}
          </button>
        </div>
      </header>

      <div v-if="submitUncertain" class="quiz-state-detail" role="alert">
        <p>{{ t("quizAttempt.messages.submitUnknown") }}</p>
        <button type="button" class="ghost-btn" @click="checkAttemptResult">
          {{ t("quizAttempt.actions.retry") }}
        </button>
      </div>
      <div class="progress-bar-outer">
        <div
          class="progress-bar-inner"
          :style="{ '--progress-scale': (currentIndex + 1) / questions.length }"
        />
      </div>

      <div v-if="tabSwitchWarning" class="warning-banner">
        {{ t("quizAttempt.warning.tabSwitch", { count: tabSwitchCount }) }}
      </div>

      <div v-if="timeLeft === 0" class="warning-banner" role="status">
        {{ t("quizAttempt.messages.timeExpired") }}
      </div>

      <main v-if="currentQuestion" class="question-panel">
        <div class="question-type-badge">
          {{ typeLabel(currentQuestion.type) }}
        </div>
        <h3
          id="quiz-question-heading"
          ref="questionHeadingRef"
          class="question-content"
          tabindex="-1"
          aria-describedby="quiz-question-progress"
        >
          {{ currentQuestion.content }}
        </h3>

        <div
          v-if="currentQuestion.type === 'SINGLE'"
          class="options-list"
          role="radiogroup"
          aria-labelledby="quiz-question-heading"
        >
          <button
            v-for="(opt, oi) in parsedOptions"
            :key="oi"
            type="button"
            class="option-item"
            :disabled="timeLeft === 0 || submitting || submitUncertain"
            :class="{
              selected:
                answers[currentQuestion.id] === String.fromCharCode(65 + oi),
            }"
            role="radio"
            :tabindex="
              answers[currentQuestion.id] === String.fromCharCode(65 + oi) ||
              (!answers[currentQuestion.id] && oi === 0)
                ? 0
                : -1
            "
            :aria-checked="
              answers[currentQuestion.id] === String.fromCharCode(65 + oi)
            "
            @click="selectSingleOption(currentQuestion.id, oi)"
            @keydown="handleSingleOptionKeydown($event, oi)"
          >
            <span class="opt-key">{{ String.fromCharCode(65 + oi) }}</span>
            <span class="opt-text">{{ opt }}</span>
            <span
              v-if="
                answers[currentQuestion.id] === String.fromCharCode(65 + oi)
              "
              class="opt-selection-mark"
              aria-hidden="true"
              >✓</span
            >
          </button>
        </div>

        <div
          v-else-if="currentQuestion.type === 'MULTI'"
          class="options-list"
          role="group"
          aria-labelledby="quiz-question-heading"
        >
          <button
            v-for="(opt, oi) in parsedOptions"
            :key="oi"
            type="button"
            class="option-item"
            :disabled="timeLeft === 0 || submitting || submitUncertain"
            :class="{
              selected: (answers[currentQuestion.id] || []).includes(
                String.fromCharCode(65 + oi),
              ),
            }"
            role="checkbox"
            :aria-checked="
              (answers[currentQuestion.id] || []).includes(
                String.fromCharCode(65 + oi),
              )
            "
            @click="
              toggleMulti(currentQuestion.id, String.fromCharCode(65 + oi))
            "
          >
            <span class="opt-key">{{ String.fromCharCode(65 + oi) }}</span>
            <span class="opt-text">{{ opt }}</span>
            <span
              v-if="
                (answers[currentQuestion.id] || []).includes(
                  String.fromCharCode(65 + oi),
                )
              "
              class="opt-selection-mark"
              aria-hidden="true"
              >✓</span
            >
          </button>
        </div>

        <div v-else-if="currentQuestion.type === 'SHORT'" class="short-answer">
          <el-input
            v-model="answers[currentQuestion.id]"
            :disabled="timeLeft === 0 || submitting || submitUncertain"
            type="textarea"
            :placeholder="t('quizAttempt.form.answerPlaceholder')"
            :rows="6"
          />
        </div>
      </main>

      <footer class="nav-footer">
        <button
          type="button"
          class="nav-btn"
          :disabled="currentIndex === 0"
          @click="selectQuestion(currentIndex - 1)"
        >
          {{ t("quizAttempt.actions.prevQuestion") }}
        </button>
        <div class="dot-nav">
          <button
            v-for="(q, idx) in questions"
            :key="q.id"
            class="nav-dot"
            type="button"
            :class="{
              current: idx === currentIndex,
              answered: isAnswered(q),
            }"
            :aria-label="
              t('quizAttempt.states.questionNumber', { index: idx + 1 })
            "
            :aria-current="idx === currentIndex ? 'step' : undefined"
            @click="selectQuestion(idx)"
          ></button>
        </div>
        <button
          v-if="currentIndex < questions.length - 1"
          type="button"
          class="nav-btn"
          @click="selectQuestion(currentIndex + 1)"
        >
          {{ t("quizAttempt.actions.nextQuestion") }}
        </button>
        <button
          v-else
          type="button"
          class="nav-btn primary"
          :disabled="submitting || submitUncertain || timeLeft === 0"
          :aria-busy="submitting ? 'true' : 'false'"
          @click="confirmSubmit"
        >
          {{
            submitting
              ? t("quizAttempt.actions.submitPaper") + "..."
              : t("quizAttempt.actions.submitFinal")
          }}
        </button>
      </footer>
    </template>

    <div
      v-else-if="quiz && !hasQuestions"
      class="fullscreen-center quiz-state-wrap"
    >
      <section class="quiz-state-card" role="status" aria-live="polite">
        <div class="quiz-state-mark quiz-state-mark--quiet" aria-hidden="true">
          0
        </div>
        <p class="quiz-state-kicker">
          {{ t("quizAttempt.states.emptyKicker") }}
        </p>
        <h1>{{ t("quizAttempt.states.emptyTitle") }}</h1>
        <p class="quiz-state-description">
          {{ t("quizAttempt.states.emptyDescription") }}
        </p>
        <div class="quiz-state-actions">
          <button class="primary-btn" type="button" @click="retryLoad">
            {{ t("quizAttempt.actions.retry") }}
          </button>
          <button class="ghost-btn" type="button" @click="goAssignments">
            {{ t("quizAttempt.actions.backToAssignments") }}
          </button>
        </div>
      </section>
    </div>

    <div v-else class="fullscreen-center quiz-state-wrap">
      <section class="quiz-state-card" role="status" aria-live="polite">
        <div class="quiz-state-mark quiz-state-mark--quiet" aria-hidden="true">
          ?
        </div>
        <p class="quiz-state-kicker">
          {{ t("quizAttempt.states.unavailableKicker") }}
        </p>
        <h1>{{ t("quizAttempt.states.unavailableTitle") }}</h1>
        <p class="quiz-state-description">
          {{ t("quizAttempt.states.unavailableDescription") }}
        </p>
        <div class="quiz-state-actions">
          <button class="primary-btn" type="button" @click="retryLoad">
            {{ t("quizAttempt.actions.retry") }}
          </button>
          <button class="ghost-btn" type="button" @click="goAssignments">
            {{ t("quizAttempt.actions.backToAssignments") }}
          </button>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { CheckCircle2, Clock3 } from "lucide-vue-next";
import { useQuizAttempt } from "./quiz/useQuizAttempt";

const {
  quiz,
  questions,
  attempt,
  loading,
  submitted,
  submitUncertain,
  submitting,
  loadError,
  pendingReview,
  currentIndex,
  questionHeadingRef,
  answers,
  hasQuestions,
  currentQuestion,
  parsedOptions,
  timeLeft,
  tabSwitchWarning,
  tabSwitchCount,
  typeLabel,
  formatTime,
  isAnswered,
  toggleMulti,
  selectSingleOption,
  handleSingleOptionKeydown,
  selectQuestion,
  confirmSubmit,
  checkAttemptResult,
  retryLoad,
  goAssignments,
  leaveQuizPage,
  t,
} = useQuizAttempt();
</script>

<style scoped src="./quiz/QuizAttempt.part1.scoped.css"></style>

<style scoped src="./quiz/QuizAttempt.part2.scoped.css"></style>

<style src="./quiz/QuizAttempt.global.css"></style>
