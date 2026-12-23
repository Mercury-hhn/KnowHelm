<template>
    <el-dialog
      v-model="aiResultDialogVisible"
      class="assignment-review-dialog"
      width="480px"
      :title="t('teach.assignmentDetailPage.aiResult.title')"
    >
      <div v-if="aiResult" class="ai-result-panel">
        <div class="ai-result-score">
          <span class="ai-score-label">{{
            t("teach.assignmentDetailPage.aiResult.scoreLabel")
          }}</span>
          <strong class="ai-score-value">{{ aiResult.score }}</strong>
          <span class="ai-score-unit">{{
            t("teach.assignmentDetailPage.aiResult.scoreUnit")
          }}</span>
        </div>
        <div v-if="aiResult.comment" class="ai-result-comment">
          <span class="ai-comment-label">{{
            t("teach.assignmentDetailPage.aiResult.commentLabel")
          }}</span>
          <p class="ai-comment-text">{{ aiResult.comment }}</p>
        </div>
        <div class="ai-result-tip">
          <span>{{ t("teach.assignmentDetailPage.aiResult.savedTip") }}</span>
        </div>
      </div>
      <template #footer>
        <el-button @click="aiResultDialogVisible = false">{{
          t("common.close")
        }}</el-button>
        <el-button type="primary" @click="modifyAiScore">{{
          t("teach.assignmentDetailPage.aiResult.modifyScore")
        }}</el-button>
      </template>
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY } from "./useTeachAssignmentDetail";

const ctx = inject(TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY);
const {
  t, assignment, aiResult, aiResultDialogVisible, modifyAiScore,
} = ctx;
</script>

<style scoped src="./TeachAssignmentDetailPage.part1.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part2.scoped.css"></style>
<style scoped src="./TeachAssignmentDetailPage.part3.scoped.css"></style>
