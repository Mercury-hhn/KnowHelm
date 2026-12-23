<template>
    <Teleport to="body">
      <div v-if="reviewMode" class="review-modal" @click.self="closeReview">
        <div
          ref="reviewDialogRef"
          class="review-content"
          role="dialog"
          aria-modal="true"
          aria-labelledby="wrong-question-review-title"
          tabindex="-1"
          @keydown="handleReviewKeydown"
        >
          <div class="review-header">
            <h2 id="wrong-question-review-title">
              {{ t("wrongQuestionsPage.review.title") }}
            </h2>
            <span class="review-progress">
              {{ currentReviewIndex + 1 }} / {{ reviewQuestions.length }}
            </span>
            <button
              ref="reviewCloseRef"
              type="button"
              class="close-btn"
              :aria-label="t('wrongQuestionsPage.review.closeAria')"
              @click="closeReview"
            >
              <X :size="24" />
            </button>
          </div>

          <div v-if="currentReviewQuestion" class="review-question">
            <div ref="reviewQuestionRef" class="question-text" tabindex="-1">
              {{ getQuestionContent(currentReviewQuestion) }}
            </div>

            <div v-if="showAnswer" class="review-answers">
              <div class="answer-box wrong">
                <span class="label">{{
                  t("wrongQuestionsPage.card.userAnswer")
                }}</span>
                <span class="value">{{
                  getAnswerText(currentReviewQuestion.userAnswer, "unanswered")
                }}</span>
              </div>
              <div class="answer-box correct">
                <span class="label">{{
                  t("wrongQuestionsPage.card.correctAnswer")
                }}</span>
                <span class="value">{{
                  getAnswerText(
                    currentReviewQuestion.correctAnswer,
                    "notProvided",
                  )
                }}</span>
              </div>
            </div>

            <div class="review-actions">
              <button
                v-if="!showAnswer"
                type="button"
                class="btn btn-primary"
                @click="revealReviewAnswer"
              >
                {{ t("wrongQuestionsPage.review.showAnswer") }}
              </button>
              <template v-else>
                <button
                  type="button"
                  class="btn btn-success"
                  :disabled="isPending(currentReviewQuestion)"
                  @click="markMasteredInReview"
                >
                  <CheckCircle :size="18" />
                  {{ t("wrongQuestionsPage.review.mastered") }}
                </button>
                <button
                  type="button"
                  class="btn btn-outline"
                  @click="nextReviewQuestion"
                >
                  {{ t("wrongQuestionsPage.review.needMore") }}
                </button>
              </template>
            </div>
          </div>
        </div>
      </div>
    </Teleport>
</template>

<script setup>
import { inject } from "vue";
import { computed, nextTick, onBeforeUnmount, watch, reactive, ref } from "vue";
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
} from "lucide-vue-next";
import { WRONGQUESTIONS_CONTEXT_KEY } from "./useWrongQuestions";

const ctx = inject(WRONGQUESTIONS_CONTEXT_KEY);
const {
  t, isPending, reviewMode, reviewQuestions, currentReviewIndex, showAnswer,
  reviewDialogRef, reviewCloseRef, reviewQuestionRef, currentReviewQuestion,
  getQuestionContent, getAnswerText, closeReview, handleReviewKeydown,
  revealReviewAnswer, markMasteredInReview, nextReviewQuestion,
} = ctx;
</script>

<style scoped src="./WrongQuestions.part1.scoped.css"></style>
<style scoped src="./WrongQuestions.part2.scoped.css"></style>
<style scoped src="./WrongQuestions.part3.scoped.css"></style>
