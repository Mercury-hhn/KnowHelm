<template>
  <div class="teach-question-generator-page">
    <TeachQuestionGenerator />
  </div>
</template>

<script setup>
import TeachQuestionGenerator from "../components/TeachQuestionGenerator.vue";
</script>

<style scoped>
.teach-question-generator-page {
  overflow-x: clip;
}

.teach-question-generator-page :deep(.question-generator) {
  overflow-x: clip;
}

@media (max-width: 900px) {
  .teach-question-generator-page :deep(.panel-header),
  .teach-question-generator-page :deep(.results-header) {
    flex-direction: column;
    align-items: flex-start;
  }

  .teach-question-generator-page :deep(.panel-header h3),
  .teach-question-generator-page :deep(.results-header h3) {
    max-width: 100%;
    line-height: 1.25;
    text-wrap: balance;
    overflow-wrap: anywhere;
  }

  .teach-question-generator-page :deep(.scope-card strong) {
    overflow-wrap: anywhere;
    word-break: keep-all;
    text-wrap: pretty;
  }

  .teach-question-generator-page :deep(.generator-form) {
    grid-template-columns: 1fr;
  }

  .teach-question-generator-page :deep(.choice-group),
  .teach-question-generator-page :deep(.segmented-control) {
    width: 100%;
    max-width: 100%;
    min-width: 0;
  }

  .teach-question-generator-page :deep(.choice-group),
  .teach-question-generator-page :deep(.segmented-control) {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .teach-question-generator-page :deep(.choice-group :is(.el-checkbox-button__inner, .ep-checkbox-button__inner)),
  .teach-question-generator-page :deep(.segmented-control :is(.el-radio-button__inner, .ep-radio-button__inner)) {
    width: 100%;
    min-width: 0;
    white-space: normal;
    line-height: 1.2;
  }

  .teach-question-generator-page :deep(.form-footer) {
    flex-direction: column;
    align-items: stretch;
  }

  .teach-question-generator-page :deep(.section-select),
  .teach-question-generator-page :deep(.count-input),
  .teach-question-generator-page :deep(.validate-switch),
  .teach-question-generator-page :deep(.primary-action) {
    width: 100%;
    max-width: 100%;
    min-width: 0;
  }
}
</style>
