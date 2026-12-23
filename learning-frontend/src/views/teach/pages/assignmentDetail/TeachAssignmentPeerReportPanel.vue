<template>
    <section class="panel peer-review-report-panel">
      <div class="panel-head peer-review-report-head">
        <div>
          <span class="panel-kicker">{{
            t("teach.assignmentDetailPage.sections.peerReview.kicker")
          }}</span>
          <h2>
            {{ t("teach.assignmentDetailPage.sections.peerReview.title") }}
          </h2>
        </div>
        <div class="peer-review-head-actions">
          <button
            v-if="peerTask?.status === 'OPEN'"
            type="button"
            class="ghost-btn"
            data-testid="peer-review-close-btn"
            :disabled="closingPeerReview || peerTaskLoading || peerTaskError"
            @click="closePeerReview"
          >
            {{ t("teach.assignmentDetailPage.actions.closePeerReview") }}
          </button>
          <button
            v-if="peerTask?.status === 'CLOSED'"
            type="button"
            class="ghost-btn"
            data-testid="peer-review-apply-btn"
            :disabled="
              applyingPeerScores ||
              peerReviewReport.length === 0 ||
              peerTaskLoading ||
              peerTaskError
            "
            @click="applyPeerReviewScores"
          >
            {{ t("teach.assignmentDetailPage.actions.applyPeerScores") }}
          </button>
          <button
            type="button"
            class="ghost-btn"
            :disabled="loadingPeerReviewReport"
            @click="loadPeerReviewReport"
          >
            {{ t("teach.assignmentDetailPage.actions.refresh") }}
          </button>
        </div>
      </div>

      <div v-if="loadingPeerReviewReport" class="state-tip">
        {{ t("teach.assignmentDetailPage.states.loadingPeerReviewReport") }}
      </div>
      <div
        v-else-if="peerReviewReportError"
        class="peer-review-state peer-review-state--error"
      >
        <p>
          {{ t("teach.assignmentDetailPage.states.peerReviewReportError") }}
        </p>
        <button type="button" class="ghost-btn" @click="loadPeerReviewReport">
          {{ t("teach.assignmentDetailPage.actions.retry") }}
        </button>
      </div>
      <div
        v-else-if="peerReviewReport.length === 0"
        class="peer-review-state"
        data-testid="peer-review-report-empty"
      >
        <p>
          {{ t("teach.assignmentDetailPage.states.emptyPeerReviewReport") }}
        </p>
      </div>
      <div v-else class="peer-review-report-grid">
        <article
          v-for="item in peerReviewReport"
          :key="item.submissionId"
          class="peer-review-card"
          data-testid="peer-review-report-card"
        >
          <div class="peer-review-card__topline">
            <span class="peer-review-card__id">
              {{
                t("teach.assignmentDetailPage.peerReview.submissionId", {
                  id: item.submissionId,
                })
              }}
            </span>
            <span class="peer-review-card__count">
              {{
                t("teach.assignmentDetailPage.peerReview.reviewCount", {
                  count: item.reviewCount ?? 0,
                })
              }}
            </span>
          </div>
          <div class="peer-review-card__score">
            <strong>{{ formatPeerScore(item.avgScore) }}</strong>
            <span>{{
              t("teach.assignmentDetailPage.peerReview.avgScore")
            }}</span>
          </div>
          <ul
            v-if="normalizedPeerComments(item).length"
            class="peer-comment-list"
          >
            <li
              v-for="(comment, index) in normalizedPeerComments(item)"
              :key="`${item.submissionId}-${index}`"
            >
              {{ comment }}
            </li>
          </ul>
          <p v-else class="peer-comment-empty">
            {{ t("teach.assignmentDetailPage.peerReview.emptyComments") }}
          </p>
        </article>
      </div>
    </section>
</template>

<script setup>
import { inject } from "vue";
import { TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY } from "./useTeachAssignmentDetail";

const ctx = inject(TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY);
const {
  t, peerReviewReport, loadingPeerReviewReport, peerReviewReportError, peerTask,
  peerTaskLoading, peerTaskError, closingPeerReview, applyingPeerScores,
  formatPeerScore, normalizedPeerComments, loadPeerReviewReport, closePeerReview,
  applyPeerReviewScores,
} = ctx;
</script>

<style scoped src="./TeachAssignmentDetailPage.part1.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part2.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part3.scoped.css"></style>
