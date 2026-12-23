<template>
    <el-dialog
      v-model="submitDialogVisible"
      width="560px"
      :title="
        submitTarget
          ? t('assignmentsPage.dialog.titleWithName', {
              title: submitTarget.title,
            })
          : t('assignmentsPage.dialog.title')
      "
      append-to-body
      destroy-on-close
      class="assignment-dialog"
      :close-on-click-modal="!submitting"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
      :before-close="confirmSubmitClose"
      @close="clearClosedSubmitDialog"
    >
      <p v-if="submitUncertain" role="alert">
        {{ t("assignmentsPage.messages.submitUnknown") }}
      </p>
      <el-button
        v-if="submitUncertain"
        :disabled="submitting"
        @click="checkSubmission"
        >{{ t("assignmentsPage.actions.checkSubmission") }}</el-button
      >
      <el-form label-position="top">
        <el-form-item :label="t('assignmentsPage.dialog.content')">
          <el-input
            v-model="submitForm.content"
            type="textarea"
            :rows="7"
            :placeholder="t('assignmentsPage.dialog.contentPlaceholder')"
            class="assignment-dialog__textarea"
            :disabled="submitting || submitUncertain"
          />
        </el-form-item>
        <el-form-item :label="t('assignmentsPage.dialog.attachment')">
          <div class="attachment-picker">
            <input
              ref="fileInputRef"
              class="attachment-picker__input"
              type="file"
              :disabled="submitting || submitUncertain"
              @change="handleFileChange"
            />
            <div class="attachment-picker__actions">
              <button
                class="attachment-picker__button"
                type="button"
                :disabled="submitting || submitUncertain"
                @click="pickAttachment"
              >
                {{
                  submitForm.fileName
                    ? t("assignmentsPage.dialog.changeFile")
                    : t("assignmentsPage.dialog.pickFile")
                }}
              </button>
              <button
                v-if="submitForm.fileName"
                class="attachment-picker__clear"
                type="button"
                :disabled="submitting || submitUncertain"
                @click="clearAttachment"
              >
                {{ t("assignmentsPage.dialog.clearFile") }}
              </button>
            </div>
            <p v-if="submitForm.fileName" class="file-name">
              {{
                t("assignmentsPage.dialog.selectedFile", {
                  name: submitForm.fileName,
                })
              }}
            </p>
            <p v-else class="file-name file-name--muted">
              {{ t("assignmentsPage.dialog.noFile") }}
            </p>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="closeSubmitDialog">{{
          t("common.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="submitting"
          :disabled="submitting || submitUncertain"
          @click="submitAssignment"
        >
          {{ t("assignmentsPage.actions.submit") }}
        </el-button>
      </template>
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { ASSIGNMENTS_CONTEXT_KEY } from "./useAssignmentsWorkspace";

const ctx = inject(ASSIGNMENTS_CONTEXT_KEY);
const {
  submitUncertain,
  loading,
  submitting,
  t,
  submitDialogVisible,
  submitTarget,
  fileInputRef,
  submitForm,
  confirmSubmitClose,
  closeSubmitDialog,
  clearClosedSubmitDialog,
  handleFileChange,
  pickAttachment,
  clearAttachment,
  checkSubmission,
  submitAssignment,
} = ctx;
</script>

<style scoped src="./Assignments.part1.scoped.css"></style>
<style scoped src="./Assignments.part2.scoped.css"></style>
<style scoped src="./Assignments.part3.scoped.css"></style>
