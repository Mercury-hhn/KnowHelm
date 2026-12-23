<template>
    <el-dialog
      v-model="showCreateDialog"
      class="wrong-question-create-dialog"
      :title="t('wrongQuestionsPage.dialog.title')"
      width="min(560px, calc(100vw - 32px))"
      :close-on-click-modal="false"
      :close-on-press-escape="!creating"
      :show-close="!creating"
    >
      <el-form label-position="top" :disabled="creating || createUncertain">
        <el-form-item :label="t('wrongQuestionsPage.dialog.courseId')">
          <el-input
            v-model="createForm.courseId"
            type="number"
            :placeholder="t('wrongQuestionsPage.dialog.coursePlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('wrongQuestionsPage.dialog.assignmentId')">
          <el-input
            v-model="createForm.assignmentId"
            type="number"
            :placeholder="t('wrongQuestionsPage.dialog.assignmentPlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('wrongQuestionsPage.dialog.questionContent')">
          <el-input
            v-model="createForm.questionContent"
            :placeholder="t('wrongQuestionsPage.dialog.questionContent')"
            type="textarea"
            :rows="4"
            maxlength="2000"
            show-word-limit
          />
        </el-form-item>
        <el-form-item :label="t('wrongQuestionsPage.dialog.correctAnswer')">
          <el-input
            v-model="createForm.correctAnswer"
            :placeholder="t('wrongQuestionsPage.dialog.correctAnswer')"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
          />
        </el-form-item>
        <el-form-item :label="t('wrongQuestionsPage.dialog.userAnswer')">
          <el-input
            v-model="createForm.userAnswer"
            :placeholder="t('wrongQuestionsPage.dialog.userAnswer')"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="creating" @click="showCreateDialog = false">{{
          t("wrongQuestionsPage.dialog.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="creating"
          :disabled="createUncertain"
          @click="createQuestion"
          >{{ t("wrongQuestionsPage.dialog.save") }}</el-button
        >
      </template>
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { WRONGQUESTIONS_CONTEXT_KEY } from "./useWrongQuestions";

const ctx = inject(WRONGQUESTIONS_CONTEXT_KEY);
const {
  t, loading, createUncertain, showCreateDialog, creating, createForm, createQuestion,
} = ctx;
</script>

<style scoped src="./WrongQuestions.part1.scoped.css"></style>
<style scoped src="./WrongQuestions.part2.scoped.css"></style>
<style scoped src="./WrongQuestions.part3.scoped.css"></style>
