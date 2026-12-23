<template>
  <div class="assignments-page system-page">
    <StudentCourseContext
      :eyebrow="t('studentCourseContext.eyebrow')"
      :title="t('assignmentsPage.hero.title')"
      :description="t('assignmentsPage.hero.subtitle')"
      :course-label="t('common.currentCourse')"
      :course-name="focusCourseName"
      :course-hint="focusCourseHint"
      :primary-label="t('homePage.hero.continueCourse')"
      :primary-to="continueLearningTo"
      :secondary-label="t('assignmentsPage.hero.refresh')"
      :secondary-to="refreshAssignmentsTo"
      compact
    />

    <div class="snapshot-strip">
      <article class="snapshot-chip">
        <div class="snapshot-chip__icon">
          <FolderKanban :size="16" />
        </div>
        <div>
          <small>{{ t("assignmentsPage.summary.total") }}</small>
          <strong>{{ summaryTotal }}</strong>
        </div>
      </article>
      <article class="snapshot-chip">
        <div class="snapshot-chip__icon snapshot-chip__icon--warning">
          <Clock3 :size="16" />
        </div>
        <div>
          <small>{{ t("assignmentsPage.summary.pending") }}</small>
          <strong>{{ summaryPending }}</strong>
        </div>
      </article>
      <article class="snapshot-chip">
        <div class="snapshot-chip__icon snapshot-chip__icon--success">
          <BadgeCheck :size="16" />
        </div>
        <div>
          <small>{{ t("assignmentsPage.summary.graded") }}</small>
          <strong>{{ summaryGraded }}</strong>
        </div>
      </article>
      <article class="snapshot-chip">
        <div class="snapshot-chip__icon snapshot-chip__icon--accent">
          <Gauge :size="16" />
        </div>
        <div>
          <small>{{ t("assignmentsPage.workspace.completionLabel") }}</small>
          <strong>{{ summaryCompletion }}</strong>
        </div>
      </article>
    </div>

    <div class="assignments-layout">
      <section class="assignments-main">
        <article
          id="assignment-board"
          class="system-card assignment-board-card"
        >
          <header
            class="assignment-section-head assignment-section-head--queue"
          >
            <div>
              <span class="assignment-eyebrow">{{
                t("assignmentsPage.workspace.boardEyebrow")
              }}</span>
              <h2>{{ t("assignmentsPage.workspace.boardTitle") }}</h2>
            </div>
            <div class="assignment-section-head__meta">
              <router-link class="peer-review-entry" to="/peer-reviews">
                {{ t("studentPeerReview.actions.openTasks") }}
              </router-link>
              <p>{{ t("assignmentsPage.workspace.boardDescription") }}</p>
              <span
                v-if="!loading && !loadError"
                class="assignment-board-count"
              >
                {{
                  t("assignmentsPage.workspace.queueCount", {
                    count: filteredAssignments.length,
                  })
                }}
              </span>
            </div>
          </header>

          <div
            v-if="!loading && !loadError && sortedAssignments.length"
            class="assignment-filter-strip"
          >
            <button
              v-for="filter in filterTabs"
              :key="filter.key"
              type="button"
              class="filter-pill"
              :class="{ active: activeFilter === filter.key }"
              @click="activeFilter = filter.key"
            >
              <span>{{ filter.label }}</span>
              <strong>{{ filter.count }}</strong>
            </button>
          </div>

          <div v-if="loading" class="loading-box">
            {{ t("assignmentsPage.states.loading") }}
          </div>

          <div v-else-if="loadError" class="empty-box empty-box--error">
            <strong>{{ t("assignmentsPage.states.loadFailedTitle") }}</strong>
            <p>{{ t("assignmentsPage.states.loadFailedDescription") }}</p>
            <button
              class="detail-btn detail-btn--retry"
              type="button"
              @click="loadAssignments"
            >
              {{ t("common.retry") }}
            </button>
          </div>

          <div v-else-if="filteredAssignments.length" class="assignments-queue">
            <div class="assignment-queue__head">
              <span>{{
                t("assignmentsPage.workspace.columns.assignment")
              }}</span>
              <span>{{ t("assignmentsPage.workspace.columns.deadline") }}</span>
              <span>{{ t("assignmentsPage.workspace.columns.result") }}</span>
              <span>{{ t("assignmentsPage.workspace.columns.actions") }}</span>
            </div>
            <article
              v-for="item in filteredAssignments"
              :key="item.id"
              class="assignment-row"
              :class="[
                `is-${statusClass(item)}`,
                { 'is-focus': focusAssignment?.id === item.id },
              ]"
            >
              <div class="assignment-row__main">
                <div class="card-topline">
                  <span class="card-course">{{
                    item.courseTitle ||
                    t("assignmentsPage.states.unknownCourse")
                  }}</span>
                  <span class="card-status" :class="statusClass(item)">{{
                    statusText(item)
                  }}</span>
                </div>
                <h3 class="card-title">{{ item.title }}</h3>
                <p class="card-desc">
                  {{
                    item.description ||
                    t("assignmentsPage.states.noDescription")
                  }}
                </p>
              </div>

              <div class="assignment-row__detail">
                <span class="assignment-row__label">{{
                  t("assignmentsPage.workspace.queueDeadlineLabel")
                }}</span>
                <strong>{{ formatDateTime(item.deadline) }}</strong>
              </div>

              <div
                class="assignment-row__detail assignment-row__detail--status"
              >
                <span class="assignment-row__label">{{
                  t("assignmentsPage.workspace.queueStateLabel")
                }}</span>
                <span v-if="item.graded" class="score-tag">{{
                  t("assignmentsPage.states.score", {
                    score: item.score ?? "-",
                  })
                }}</span>
                <span v-else class="score-tag score-tag--muted">{{
                  t("assignmentsPage.workspace.waitingTag")
                }}</span>
              </div>

              <div class="assignment-row__actions">
                <button
                  v-if="item.submitted"
                  class="detail-btn"
                  type="button"
                  @click="feedbackTarget = item"
                >
                  {{ t("assignmentsPage.feedback.open") }}
                </button>
                <button
                  v-if="!item.graded"
                  class="detail-btn detail-btn--accent"
                  type="button"
                  @click="openAssignmentSubmissionFlow(item)"
                >
                  {{ t("assignmentsPage.workspace.openFlow") }}
                </button>
              </div>
            </article>
          </div>

          <div v-else class="empty-box">
            {{ t("assignmentsPage.states.empty") }}
          </div>
        </article>
      </section>

      <AssignmentsSideRail />
    </div>

    <AssignmentsFeedbackDialog />

    <AssignmentsSubmitDialog />

    <!-- Quiz section -->
    <section v-if="courseQuizzes.length > 0" class="quiz-section">
      <h3 class="quiz-section-title">
        <FileText :size="16" class="quiz-section-title__icon" />
        {{ t("assignmentsPage.quiz.title") }}
      </h3>
      <div class="quiz-cards">
        <article v-for="q in courseQuizzes" :key="q.id" class="quiz-chip">
          <div class="quiz-chip-info">
            <span class="quiz-chip-title">{{ q.title }}</span>
            <span class="quiz-chip-meta">{{
              t("assignmentsPage.quiz.meta", {
                minutes: q.durationMinutes,
                count: q.questionCount,
              })
            }}</span>
          </div>
          <button
            type="button"
            class="quiz-chip-btn"
            @click="router.push(`/quiz/${q.id}/attempt`)"
          >
            {{ t("assignmentsPage.quiz.start") }}
          </button>
        </article>
      </div>
    </section>
  </div>
</template>

<script setup>
import { provide } from "vue";
import StudentCourseContext from "@/components/student/StudentCourseContext.vue";
import {
  AlertTriangle,
  BadgeCheck,
  Clock3,
  FileText,
  FolderKanban,
  Gauge,
} from "lucide-vue-next";
import AssignmentsSideRail from "./assignments/AssignmentsSideRail.vue";
import AssignmentsFeedbackDialog from "./assignments/AssignmentsFeedbackDialog.vue";
import AssignmentsSubmitDialog from "./assignments/AssignmentsSubmitDialog.vue";
import { useAssignmentsWorkspace, ASSIGNMENTS_CONTEXT_KEY } from "./assignments/useAssignmentsWorkspace";

const ctx = useAssignmentsWorkspace();
provide(ASSIGNMENTS_CONTEXT_KEY, ctx);
const {
  assignments,
  loading,
  loadError,
  t,
  router,
  activeFilter,
  feedbackTarget,
  courseQuizzes,
  sortedAssignments,
  focusAssignment,
  focusCourseName,
  focusCourseHint,
  continueLearningTo,
  refreshAssignmentsTo,
  summaryTotal,
  summaryPending,
  summaryGraded,
  summaryCompletion,
  filterTabs,
  filteredAssignments,
  formatDateTime,
  statusText,
  statusClass,
  loadAssignments,
  openAssignmentSubmissionFlow,
} = ctx;
</script>

<style scoped src="./assignments/Assignments.part1.scoped.css"></style>

<style scoped src="./assignments/Assignments.part2.scoped.css"></style>

<style scoped src="./assignments/Assignments.part3.scoped.css"></style>

<style src="./assignments/Assignments.global.css"></style>
