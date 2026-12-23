<template>
      <aside class="assignments-side">
        <article class="system-card support-card">
          <header
            class="assignment-section-head assignment-section-head--support"
          >
            <div>
              <span class="assignment-eyebrow">{{
                t("assignmentsPage.workspace.focusLabel")
              }}</span>
              <h2>{{ t("assignmentsPage.workspace.upcomingTitle") }}</h2>
            </div>
            <p>{{ t("assignmentsPage.workspace.upcomingDescription") }}</p>
          </header>

          <div v-if="loadError" class="side-state">
            <AlertTriangle :size="18" />
            <strong>{{
              t("assignmentsPage.workspace.upcomingUnavailableTitle")
            }}</strong>
            <p>{{ t("assignmentsPage.workspace.upcomingUnavailableHint") }}</p>
            <button
              class="focus-card__action"
              type="button"
              @click="loadAssignments"
            >
              {{ t("common.retry") }}
            </button>
          </div>
          <template v-else>
            <div class="focus-card focus-card--compact">
              <span class="focus-card__label">{{
                t("assignmentsPage.workspace.focusLabel")
              }}</span>
              <strong>{{
                focusAssignment?.title ||
                t("assignmentsPage.workspace.focusEmpty")
              }}</strong>
              <p>
                {{
                  focusAssignment
                    ? t("assignmentsPage.card.deadline", {
                        time: formatDateTime(focusAssignment.deadline),
                      })
                    : t("assignmentsPage.workspace.focusHint")
                }}
              </p>
              <div
                v-if="focusAssignment && !focusAssignment.graded"
                class="focus-card__actions"
              >
                <button
                  class="focus-card__action"
                  type="button"
                  :aria-label="
                    focusAssignment.submitted
                      ? t('assignmentsPage.actions.resubmit')
                      : t('assignmentsPage.workspace.openFlow')
                  "
                  @click="openSubmitDialog(focusAssignment)"
                >
                  {{
                    focusAssignment.submitted
                      ? t("assignmentsPage.actions.resubmit")
                      : t("assignmentsPage.workspace.openFlow")
                  }}
                </button>
              </div>
            </div>

            <div v-if="upcomingAssignments.length" class="timeline-block">
              <span class="assignment-eyebrow assignment-eyebrow--muted">{{
                t("assignmentsPage.workspace.upcomingEyebrow")
              }}</span>
              <div class="timeline-list">
                <div
                  v-for="item in upcomingAssignments"
                  :key="item.id"
                  class="timeline-item"
                  role="button"
                  tabindex="0"
                  @click="focusAssignmentById(item.id)"
                  @keyup.enter="focusAssignmentById(item.id)"
                  @keyup.space.prevent="focusAssignmentById(item.id)"
                >
                  <div class="timeline-item__time">
                    {{ formatDateTime(item.deadline) }}
                  </div>
                  <div class="timeline-item__body">
                    <strong>{{ item.title }}</strong>
                    <span>{{
                      item.courseTitle ||
                      t("assignmentsPage.states.unknownCourse")
                    }}</span>
                  </div>
                </div>
              </div>
            </div>
            <div v-else class="side-empty">
              {{ t("assignmentsPage.workspace.upcomingEmpty") }}
            </div>
          </template>
        </article>
      </aside>
</template>

<script setup>
import { inject } from "vue";
import {
  AlertTriangle,
  BadgeCheck,
  Clock3,
  FileText,
  FolderKanban,
  Gauge,
} from "lucide-vue-next";
import { ASSIGNMENTS_CONTEXT_KEY } from "./useAssignmentsWorkspace";

const ctx = inject(ASSIGNMENTS_CONTEXT_KEY);
const {
  assignments,
  loadError,
  t,
  focusAssignment,
  upcomingAssignments,
  formatDateTime,
  openSubmitDialog,
  loadAssignments,
  focusAssignmentById,
} = ctx;
</script>

<style scoped src="./Assignments.part1.scoped.css"></style>
<style scoped src="./Assignments.part2.scoped.css"></style>
<style scoped src="./Assignments.part3.scoped.css"></style>
