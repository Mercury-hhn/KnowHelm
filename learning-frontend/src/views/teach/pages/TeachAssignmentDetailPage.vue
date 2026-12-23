<template>
  <div class="teach-assignment-detail-page">
    <section class="hero-panel">
      <div class="hero-copy">
        <span class="hero-kicker">{{
          t("teach.assignmentDetailPage.hero.kicker")
        }}</span>
        <h1 class="hero-title">
          {{
            assignment?.title ||
            t("teach.assignmentDetailPage.toolbar.titleFallback")
          }}
        </h1>
        <p class="hero-subtitle">
          {{ assignmentCourseTitle }}
          <span v-if="assignment?.deadline">
            ·
            {{
              t("teach.assignmentDetailPage.toolbar.deadline", {
                time: formatDate(assignment.deadline),
              })
            }}
          </span>
        </p>
        <div
          v-if="
            assignmentMetaState !== 'ready' && assignmentMetaState !== 'unknown'
          "
          class="state-tip assignment-meta-status"
          :role="assignmentMetaState === 'error' ? 'alert' : 'status'"
        >
          <p v-if="assignmentMetaState === 'loading'">
            {{ t("common.loading") }}
          </p>
          <template v-else>
            <p>
              {{
                assignmentMetaState === "empty"
                  ? t("common.noData")
                  : t(
                      assignmentMetaForbidden
                        ? "teach.resourcePreparation.forbidden"
                        : "teach.assessmentWorkflow.loadFailed",
                    )
              }}
            </p>
            <button type="button" class="ghost-btn" @click="loadAssignmentMeta">
              {{ t("common.retry") }}
            </button>
          </template>
        </div>
      </div>
      <div class="hero-actions">
        <button
          type="button"
          class="ghost-btn"
          @click="router.push(`${routeBase}/assignments`)"
        >
          {{ t("teach.assignmentDetailPage.actions.back") }}
        </button>
        <button
          type="button"
          class="ghost-btn"
          :disabled="
            assignmentMetaState === 'loading' ||
            loadingSubmissions ||
            loadingAudits ||
            loadingPeerReviewReport
          "
          @click="refreshAll"
        >
          {{ t("teach.assignmentDetailPage.actions.refresh") }}
        </button>
        <button
          type="button"
          class="ghost-btn"
          :disabled="submissions.length === 0"
          @click="exportGrades"
        >
          <BarChart2 :size="15" />
          {{ t("teach.assignmentDetailPage.actions.exportGrades") }}
        </button>
        <button
          type="button"
          class="ghost-btn"
          :disabled="
            submissions.length < 2 ||
            settingUpPeerReview ||
            peerSetupUncertain ||
            peerTaskLoading ||
            !peerTaskLoaded ||
            peerTaskError ||
            (peerTask &&
              (peerTask.status === 'CLOSED' || peerTask.assignmentCount !== 0))
          "
          @click="setupPeerReview"
        >
          <Users :size="15" />
          {{ t("teach.assignmentDetailPage.actions.peerReview") }}
        </button>
        <button
          v-if="adminMode"
          type="button"
          class="danger-btn"
          :disabled="deleting"
          @click="deleteAssignment"
        >
          {{ t("teach.assignmentDetailPage.actions.delete") }}
        </button>
      </div>
    </section>

    <div
      v-if="pendingScores.size || uncertainAi.size || peerSetupUncertain"
      class="state-tip"
      role="alert"
    >
      <p>{{ t("teach.assessmentWorkflow.unknownWrite") }}</p>
      <p v-if="pendingScores.size || uncertainAi.size">
        {{
          [...new Set([...pendingScores.keys(), ...uncertainAi])]
            .map((id) => `#${id}`)
            .join(", ")
        }}
      </p>
      <button type="button" class="ghost-btn" @click="refreshAll">
        {{ t("common.retry") }}
      </button>
    </div>

    <p v-if="peerTaskNotice" class="state-tip" role="status">
      {{ peerTaskNotice }}
    </p>
    <p v-if="peerTaskError" class="state-tip" role="alert">
      {{ t("teach.peerTaskState.loadFailed") }}
      <button
        type="button"
        class="ghost-btn"
        :disabled="peerTaskLoading"
        @click="loadPeerTaskState"
      >
        {{ t("common.retry") }}
      </button>
    </p>

    <section class="stats-row">
      <article v-for="card in statsCards" :key="card.key" class="stat-card">
        <span class="stat-label">{{ card.label }}</span>
        <strong class="stat-value">{{ card.value }}</strong>
        <p class="stat-hint">{{ card.hint }}</p>
      </article>
    </section>

    <TeachAssignmentPeerReportPanel />

    <section class="content-grid">
      <TeachAssignmentSubmissionsPanel />

      <article class="panel">
        <div class="panel-head">
          <div>
            <span class="panel-kicker">{{
              t("teach.assignmentDetailPage.sections.audit.kicker")
            }}</span>
            <h2>{{ t("teach.assignmentDetailPage.sections.audit.title") }}</h2>
          </div>
          <button
            type="button"
            class="ghost-btn"
            :disabled="loadingAudits"
            @click="loadAudits()"
          >
            {{ t("teach.assignmentDetailPage.actions.refresh") }}
          </button>
        </div>

        <div class="audit-filter">
          <label>{{ t("teach.assignmentDetailPage.audit.filterLabel") }}</label>
          <el-input
            v-model="auditSubmissionId"
            :placeholder="t('teach.assignmentDetailPage.audit.placeholder')"
            clearable
          />
          <button
            type="button"
            class="ghost-btn"
            @click="loadAudits(auditSubmissionId)"
          >
            {{ t("teach.assignmentDetailPage.actions.query") }}
          </button>
        </div>

        <div v-if="loadingAudits" class="state-tip">
          {{ t("teach.assignmentDetailPage.states.loadingAudits") }}
        </div>
        <div v-else-if="auditsError" class="state-tip" role="alert">
          {{ t("teach.assessmentWorkflow.loadFailed") }}
          <button
            type="button"
            class="ghost-btn"
            @click="loadAudits(auditSubmissionId)"
          >
            {{ t("common.retry") }}
          </button>
        </div>
        <div v-else-if="audits.length === 0" class="state-tip">
          {{ t("teach.assignmentDetailPage.states.emptyAudits") }}
        </div>

        <ul v-else class="audit-list">
          <li v-for="item in audits" :key="item.id" class="audit-item">
            <div class="audit-head">
              <strong>{{ item.action }}</strong>
              <span>{{ formatDate(item.createdAt) }}</span>
            </div>
            <p class="audit-meta">
              {{
                t("teach.assignmentDetailPage.audit.metaAction", {
                  id: item.submissionId,
                  operator: item.operatorName || item.operatorId || "-",
                })
              }}
              ·
              {{
                t("teach.assignmentDetailPage.audit.metaScore", {
                  before: item.beforeScore ?? "-",
                  after: item.afterScore ?? "-",
                })
              }}
            </p>
            <p v-if="item.message" class="audit-message">{{ item.message }}</p>
          </li>
        </ul>
      </article>
    </section>

    <TeachAssignmentAiDialog />

    <TeachAssignmentAnswerDialog />

    <TeachAssignmentPeerSetupDialog />
  </div>
</template>

<script setup>
import { provide } from "vue";
import {
  BarChart2,
  History,
  PencilLine,
  Sparkles,
  Users,
} from "lucide-vue-next";
import TeachAssignmentPeerReportPanel from "./assignmentDetail/TeachAssignmentPeerReportPanel.vue";
import TeachAssignmentSubmissionsPanel from "./assignmentDetail/TeachAssignmentSubmissionsPanel.vue";
import TeachAssignmentAiDialog from "./assignmentDetail/TeachAssignmentAiDialog.vue";
import TeachAssignmentAnswerDialog from "./assignmentDetail/TeachAssignmentAnswerDialog.vue";
import TeachAssignmentPeerSetupDialog from "./assignmentDetail/TeachAssignmentPeerSetupDialog.vue";
import { useTeachAssignmentDetail, TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY } from "./assignmentDetail/useTeachAssignmentDetail";

const ctx = useTeachAssignmentDetail();
provide(TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY, ctx);
const {
  t, auth, route, router, adminMode, routeBase, assignmentId, assignment,
  assignmentMetaState, assignmentMetaForbidden, assignmentCourseTitle,
  assignmentMetaController, submissions, submissionMedia, compactSubmissions,
  updateSubmissionLayout, audits, peerReviewReport, loadingSubmissions,
  submissionsError, auditsError, loadingAudits, loadingPeerReviewReport,
  peerReviewReportError, scoring, pendingScores, uncertainAi, peerSetupUncertain,
  peerTask, peerTaskLoading, peerTaskLoaded, peerTaskError, peerTaskNotice,
  pendingPeerSetup, peerTaskRequest, writeUnknown, confirmedScore,
  reconcilePendingScores, deleting, settingUpPeerReview, closingPeerReview,
  applyingPeerScores, operationEpoch, disposed, captureOperation, aiGradingId,
  aiResult, aiResultDialogVisible, auditSubmissionId, answerDialogVisible,
  answerTarget, scoreDialogVisible, scoreTarget, scoreWriteLocked, scoreForm,
  scoreBaseline, scoreInputId, scoreInputLabelId, scoreInputNumberRef, scoreInputLabel,
  assignmentMetaRequestId, submissionsRequestId, auditsRequestId,
  peerReviewReportRequestId, gradedCount, ungradedCount, statsCards, formatDate,
  normalizeText, submissionAnswerFull, submissionAttachment,
  isCurrentAssignmentRequest, formatPeerScore, normalizedPeerComments,
  openSubmissionAttachment, hasSubmissionAnswer, submissionAnswerPreview,
  openAnswerDialog, syncScoreInputAccessibility, refreshAll, loadAssignmentMeta,
  loadSubmissions, loadAudits, loadPeerReviewReport, openScoreDialog, closeScoreDialog,
  mayDiscardScore, discardScoreDialog, beforeCloseScore, submitScore, runAiGrade,
  modifyAiScore, exportGrades, loadPeerTaskState, setupPeerReview, closePeerReview,
  applyPeerReviewScores, deleteAssignment,
} = ctx;
</script>

<style scoped src="./assignmentDetail/TeachAssignmentDetailPage.part1.scoped.css"></style>

<style scoped src="./assignmentDetail/TeachAssignmentDetailPage.part2.scoped.css"></style>

<style scoped src="./assignmentDetail/TeachAssignmentDetailPage.part3.scoped.css"></style>

<style src="./assignmentDetail/TeachAssignmentDetailPage.global.css"></style>
