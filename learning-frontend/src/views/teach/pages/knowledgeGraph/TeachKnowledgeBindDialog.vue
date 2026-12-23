<template>
    <el-dialog
      v-model="showExtractDialog"
      :title="t('teach.knowledgeGraphPage.dialog.extractTitle')"
      width="640px"
      class="graph-dialog"
      :close-on-click-modal="false"
      :close-on-press-escape="!extracting"
      :show-close="!extracting"
    >
      <div class="dialog-intro">
        <strong>{{ t("teach.knowledgeGraphPage.dialog.introTitle") }}</strong>
        <span>{{ t("teach.knowledgeGraphPage.dialog.introDescription") }}</span>
      </div>
      <p class="source-limit">
        {{ t("teach.knowledgeGraphPage.contract.scopeLimit") }}
      </p>
      <div v-if="bindError" class="contract-error" role="alert">
        <p>{{ t("teach.knowledgeGraphPage.contract.bindingFailed") }}</p>
        <el-button :disabled="bindOptionsLoading" @click="loadBindOptions">{{
          t("common.retry")
        }}</el-button>
      </div>
      <p v-if="extractError" class="contract-error" role="alert">
        {{ extractError }}
      </p>
      <el-form label-position="top" class="extract-form" :disabled="extracting">
        <el-form-item
          :label="t('teach.knowledgeGraphPage.dialog.fields.section')"
        >
          <el-select
            v-model="bindSectionId"
            popper-class="graph-filter-popper"
            :placeholder="
              t('teach.knowledgeGraphPage.dialog.placeholders.section')
            "
            clearable
            filterable
            :disabled="!selectedCourseId"
            :loading="bindOptionsLoading"
          >
            <el-option
              v-for="section in sectionOptions"
              :key="section.id"
              :label="section.title"
              :value="section.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item
          :label="t('teach.knowledgeGraphPage.dialog.fields.resource')"
        >
          <el-select
            v-model="bindResourceId"
            popper-class="graph-filter-popper"
            :placeholder="
              t('teach.knowledgeGraphPage.dialog.placeholders.resource')
            "
            clearable
            filterable
            :disabled="!selectedCourseId"
            :loading="bindOptionsLoading"
          >
            <el-option
              v-for="res in filteredResourceOptions"
              :key="res.id"
              :label="getResourceLabel(res)"
              :value="res.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item
          :label="t('teach.knowledgeGraphPage.dialog.fields.content')"
        >
          <el-input
            v-model="extractContent"
            type="textarea"
            :rows="10"
            :placeholder="
              t('teach.knowledgeGraphPage.dialog.placeholders.content')
            "
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="extracting" @click="stopExtract">{{
          t("teach.knowledgeGraphPage.contract.stop")
        }}</el-button>
        <el-button v-else @click="showExtractDialog = false">{{
          t("common.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="extracting"
          :disabled="bindError || bindOptionsLoading"
          @click="handleExtract"
        >
          {{ t("teach.knowledgeGraphPage.actions.startExtract") }}
        </el-button>
      </template>
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY } from "./useTeachKnowledgeGraph";

const ctx = inject(TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY);
const {
  t, bindError, extractError, loading, selectedCourseId, showExtractDialog,
  extractContent, extracting, bindOptionsLoading, sectionOptions, bindSectionId,
  bindResourceId, filteredResourceOptions, getResourceLabel, loadBindOptions,
  handleExtract, stopExtract,
} = ctx;
</script>

<style scoped src="./TeachKnowledgeGraphPage.part1.scoped.css"></style>
<style scoped src="./TeachKnowledgeGraphPage.part2.scoped.css"></style>
<style scoped src="./TeachKnowledgeGraphPage.part3.scoped.css"></style>
