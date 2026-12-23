<template>
      <article class="panel">
        <div class="panel-head">
          <div>
            <span class="panel-kicker">{{
              t("teach.assignmentDetailPage.sections.submissions.kicker")
            }}</span>
            <h2>
              {{ t("teach.assignmentDetailPage.sections.submissions.title") }}
            </h2>
          </div>
          <button
            type="button"
            class="ghost-btn"
            :disabled="loadingSubmissions"
            @click="loadSubmissions"
          >
            {{ t("teach.assignmentDetailPage.actions.refresh") }}
          </button>
        </div>

        <div v-if="submissionsError" class="state-tip" role="alert">
          {{ t("teach.assessmentWorkflow.loadFailed") }}
          <button type="button" class="ghost-btn" @click="loadSubmissions">
            {{ t("common.retry") }}
          </button>
        </div>
        <div
          v-else-if="submissions.length"
          class="submission-table-shell"
          :class="{ 'submission-table-shell--compact': compactSubmissions }"
          :aria-busy="loadingSubmissions"
        >
          <ul v-if="compactSubmissions" class="submission-list">
            <li v-for="row in submissions" :key="row.id" class="submission-row">
              <div class="submission-row__identity">
                <strong>{{
                  t("teach.assignmentDetailPage.columns.studentValue", {
                    id: row.userId,
                  })
                }}</strong>
                <span>#{{ row.id }}</span>
              </div>
              <button
                v-if="hasSubmissionAnswer(row)"
                type="button"
                class="answer-preview"
                @click="openAnswerDialog(row)"
              >
                <span class="answer-preview__text">{{
                  submissionAnswerPreview(row)
                }}</span>
                <span
                  v-if="submissionAttachment(row)"
                  class="answer-preview__attachment"
                >
                  {{
                    t("teach.assignmentDetailPage.columns.attachmentAvailable")
                  }}
                </span>
              </button>
              <span v-else class="answer-empty">{{
                t("teach.assignmentDetailPage.states.emptyContent")
              }}</span>
              <dl class="submission-row__details">
                <div>
                  <dt>
                    {{ t("teach.assignmentDetailPage.columns.createdAt") }}
                  </dt>
                  <dd>{{ formatDate(row.createdAt) }}</dd>
                </div>
                <div>
                  <dt>{{ t("teach.assignmentDetailPage.columns.score") }}</dt>
                  <dd class="submission-row__score">{{ row.score ?? "-" }}</dd>
                </div>
              </dl>
              <div class="row-actions">
                <button
                  type="button"
                  class="row-action"
                  :disabled="
                    pendingScores.has(row.id) || uncertainAi.has(row.id)
                  "
                  @click="openScoreDialog(row)"
                >
                  <PencilLine :size="14" aria-hidden="true" />
                  {{ t("teach.assignmentDetailPage.actions.score") }}
                </button>
                <button
                  type="button"
                  class="row-action row-action--ai"
                  :disabled="
                    aiGradingId === row.id ||
                    !row.content ||
                    pendingScores.has(row.id) ||
                    uncertainAi.has(row.id)
                  "
                  @click="runAiGrade(row)"
                >
                  <Sparkles :size="14" aria-hidden="true" />
                  {{
                    aiGradingId === row.id
                      ? t("teach.assignmentDetailPage.actions.aiRunning")
                      : t("teach.assignmentDetailPage.actions.aiScore")
                  }}
                </button>
                <button
                  type="button"
                  class="row-action row-action--muted"
                  @click="loadAudits(row.id)"
                >
                  <History :size="14" aria-hidden="true" />
                  {{ t("teach.assignmentDetailPage.actions.audit") }}
                </button>
              </div>
            </li>
          </ul>
          <el-table
            v-else
            v-loading="loadingSubmissions"
            :data="submissions"
            stripe
            class="submission-table"
          >
            <el-table-column
              :label="t('teach.assignmentDetailPage.columns.submissionId')"
              width="86"
            >
              <template #default="{ row }">#{{ row.id }}</template>
            </el-table-column>
            <el-table-column
              :label="t('teach.assignmentDetailPage.columns.student')"
              width="110"
            >
              <template #default="{ row }">
                {{
                  t("teach.assignmentDetailPage.columns.studentValue", {
                    id: row.userId,
                  })
                }}
              </template>
            </el-table-column>
            <el-table-column
              :label="t('teach.assignmentDetailPage.columns.answer')"
              min-width="260"
            >
              <template #default="{ row }">
                <button
                  v-if="hasSubmissionAnswer(row)"
                  type="button"
                  class="answer-preview"
                  @click="openAnswerDialog(row)"
                >
                  <span class="answer-preview__text">{{
                    submissionAnswerPreview(row)
                  }}</span>
                  <span
                    v-if="submissionAttachment(row)"
                    class="answer-preview__attachment"
                  >
                    {{
                      t(
                        "teach.assignmentDetailPage.columns.attachmentAvailable",
                      )
                    }}
                  </span>
                </button>
                <span v-else class="answer-empty">{{
                  t("teach.assignmentDetailPage.states.emptyContent")
                }}</span>
              </template>
            </el-table-column>
            <el-table-column
              :label="t('teach.assignmentDetailPage.columns.createdAt')"
              width="150"
            >
              <template #default="{ row }">{{
                formatDate(row.createdAt)
              }}</template>
            </el-table-column>
            <el-table-column
              :label="t('teach.assignmentDetailPage.columns.score')"
              width="76"
            >
              <template #default="{ row }">{{ row.score ?? "-" }}</template>
            </el-table-column>
            <el-table-column
              :label="t('teach.assignmentDetailPage.columns.actions')"
              width="172"
              fixed="right"
            >
              <template #default="{ row }">
                <div class="row-actions">
                  <button
                    type="button"
                    class="row-action"
                    :disabled="
                      pendingScores.has(row.id) || uncertainAi.has(row.id)
                    "
                    @click="openScoreDialog(row)"
                  >
                    {{ t("teach.assignmentDetailPage.actions.score") }}
                  </button>
                  <button
                    type="button"
                    class="row-action row-action--ai"
                    :disabled="
                      aiGradingId === row.id ||
                      !row.content ||
                      pendingScores.has(row.id) ||
                      uncertainAi.has(row.id)
                    "
                    @click="runAiGrade(row)"
                  >
                    {{
                      aiGradingId === row.id
                        ? t("teach.assignmentDetailPage.actions.aiRunning")
                        : t("teach.assignmentDetailPage.actions.aiScore")
                    }}
                  </button>
                  <button
                    type="button"
                    class="row-action row-action--muted"
                    @click="loadAudits(row.id)"
                  >
                    {{ t("teach.assignmentDetailPage.actions.audit") }}
                  </button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div v-else class="panel-empty">
          <p>
            {{
              loadingSubmissions
                ? t("teach.assignmentDetailPage.states.loadingSubmissions")
                : t("teach.assignmentDetailPage.states.emptySubmissions")
            }}
          </p>
        </div>
      </article>
</template>

<script setup>
import { inject } from "vue";
import {
  BarChart2,
  History,
  PencilLine,
  Sparkles,
  Users,
} from "lucide-vue-next";
import { TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY } from "./useTeachAssignmentDetail";

const ctx = inject(TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY);
const {
  t, submissions, compactSubmissions, loadingSubmissions, submissionsError,
  pendingScores, uncertainAi, aiGradingId, formatDate, submissionAttachment,
  hasSubmissionAnswer, submissionAnswerPreview, openAnswerDialog, loadSubmissions,
  loadAudits, openScoreDialog, runAiGrade,
} = ctx;
</script>

<style scoped src="./TeachAssignmentDetailPage.part1.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part2.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part3.scoped.css"></style>
