<template>
    <el-dialog
      :model-value="!!feedbackTarget"
      :title="t('assignmentsPage.feedback.title')"
      width="620px"
      append-to-body
      class="assignment-dialog"
      @close="feedbackTarget = null"
    >
      <div v-if="feedbackTarget" class="assignment-feedback">
        <h3>{{ feedbackTarget.title }}</h3>
        <p class="assignment-feedback__status">
          {{
            feedbackTarget.graded
              ? t("assignmentsPage.states.score", {
                  score: feedbackTarget.score,
                })
              : t("assignmentsPage.feedback.pending")
          }}
        </p>
        <p
          v-if="feedbackTarget.graded && feedbackTarget.gradedAt"
          class="assignment-feedback__date"
        >
          {{
            t("assignmentsPage.feedback.gradedAt", {
              time: formatDateTime(feedbackTarget.gradedAt),
            })
          }}
        </p>
        <h4>{{ t("assignmentsPage.feedback.comment") }}</h4>
        <p class="assignment-feedback__text">
          {{
            feedbackTarget.graded
              ? feedbackTarget.aiComment ||
                t("assignmentsPage.feedback.noComment")
              : t("assignmentsPage.feedback.pending")
          }}
        </p>
        <h4>{{ t("assignmentsPage.feedback.answer") }}</h4>
        <p class="assignment-feedback__text">
          {{ feedbackTarget.content || t("assignmentsPage.feedback.noText") }}
        </p>
        <el-button
          v-if="feedbackTarget.attachment"
          class="assignment-feedback__attachment"
          :loading="downloadingAttachment"
          :disabled="downloadingAttachment"
          @click="downloadFeedbackAttachment"
        >
          {{ t("assignmentsPage.feedback.downloadAttachment") }}
        </el-button>
      </div>
      <template #footer>
        <el-button @click="feedbackTarget = null">{{
          t("common.close")
        }}</el-button>
      </template>
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { ASSIGNMENTS_CONTEXT_KEY } from "./useAssignmentsWorkspace";

const ctx = inject(ASSIGNMENTS_CONTEXT_KEY);
const {
  loading,
  t,
  feedbackTarget,
  downloadingAttachment,
  formatDateTime,
  downloadFeedbackAttachment,
} = ctx;
</script>

<style scoped src="./Assignments.part1.scoped.css"></style>
<style scoped src="./Assignments.part2.scoped.css"></style>
<style scoped src="./Assignments.part3.scoped.css"></style>
