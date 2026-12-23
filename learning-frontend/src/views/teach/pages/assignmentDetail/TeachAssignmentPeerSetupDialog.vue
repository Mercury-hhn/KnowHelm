<template>
    <el-dialog
      v-model="scoreDialogVisible"
      class="assignment-review-dialog"
      width="420px"
      :title="t('teach.assignmentDetailPage.dialog.title')"
      :before-close="beforeCloseScore"
      :close-on-click-modal="!scoring"
      :close-on-press-escape="!scoring"
    >
      <el-form label-position="top" :disabled="scoring || scoreWriteLocked">
        <el-form-item>
          <template #label>
            <label :id="scoreInputLabelId" :for="scoreInputId">
              {{ t("teach.assignmentDetailPage.dialog.scoreLabel") }}
            </label>
          </template>
          <el-input-number
            ref="scoreInputNumberRef"
            v-model="scoreForm.score"
            :min="0"
            :max="100"
            :aria-label="scoreInputLabel"
          />
        </el-form-item>
        <el-form-item
          :label="t('teach.assignmentDetailPage.dialog.feedbackLabel')"
        >
          <el-input
            v-model="scoreForm.comment"
            type="textarea"
            :rows="5"
            maxlength="1000"
            show-word-limit
            :disabled="scoring"
            :aria-label="t('teach.assignmentDetailPage.dialog.feedbackLabel')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="scoring" @click="discardScoreDialog">{{
          t("teach.assignmentDetailPage.actions.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="scoring"
          :disabled="scoreWriteLocked"
          @click="submitScore"
        >
          {{ t("teach.assignmentDetailPage.actions.saveScore") }}
        </el-button>
      </template>
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY } from "./useTeachAssignmentDetail";

const ctx = inject(TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY);
const {
  t, assignment, scoring, scoreDialogVisible, scoreWriteLocked, scoreForm,
  scoreInputId, scoreInputLabelId, scoreInputNumberRef, scoreInputLabel,
  discardScoreDialog, beforeCloseScore, submitScore,
} = ctx;
</script>

<style scoped src="./TeachAssignmentDetailPage.part1.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part2.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part3.scoped.css"></style>
