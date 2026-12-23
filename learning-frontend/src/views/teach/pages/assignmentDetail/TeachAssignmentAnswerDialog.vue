<template>
    <el-dialog
      v-model="answerDialogVisible"
      class="assignment-review-dialog"
      width="620px"
      :title="
        t('teach.assignmentDetailPage.answerDialog.title', {
          id: answerTarget?.id || '-',
        })
      "
    >
      <div v-if="answerTarget" class="answer-dialog">
        <div class="answer-dialog__meta">
          <span>{{
            t("teach.assignmentDetailPage.answerDialog.student", {
              id: answerTarget.userId,
            })
          }}</span>
          <span>{{
            t("teach.assignmentDetailPage.answerDialog.submittedAt", {
              time: formatDate(answerTarget.createdAt),
            })
          }}</span>
          <span>{{
            t("teach.assignmentDetailPage.answerDialog.score", {
              score: answerTarget.score ?? "-",
            })
          }}</span>
        </div>
        <section class="answer-dialog__section">
          <span class="answer-dialog__label">{{
            t("teach.assignmentDetailPage.answerDialog.content")
          }}</span>
          <p class="answer-dialog__content">
            {{
              submissionAnswerFull(answerTarget) ||
              t("teach.assignmentDetailPage.states.emptyContent")
            }}
          </p>
        </section>
        <a
          v-if="submissionAttachment(answerTarget)"
          class="answer-dialog__attachment"
          href="#"
          @click.prevent="openSubmissionAttachment(answerTarget)"
        >
          {{ t("teach.assignmentDetailPage.answerDialog.openAttachment") }}
        </a>
      </div>
      <template #footer>
        <el-button @click="answerDialogVisible = false">{{
          t("common.close")
        }}</el-button>
      </template>
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY } from "./useTeachAssignmentDetail";

const ctx = inject(TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY);
const {
  t, assignment, answerDialogVisible, answerTarget, formatDate, submissionAnswerFull,
  submissionAttachment, openSubmissionAttachment,
} = ctx;
</script>

<style scoped src="./TeachAssignmentDetailPage.part1.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part2.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part3.scoped.css"></style>
