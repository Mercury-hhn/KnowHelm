<template>
    <el-dialog
      v-model="showPreviewDialog"
      :title="t('teach.knowledgeGraphPage.dialog.previewTitle')"
      width="720px"
      class="graph-dialog"
      :close-on-click-modal="false"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      :before-close="closePreview"
    >
      <div v-if="extractedEntities.length" class="preview-section">
        <div class="preview-header">
          <h4>
            {{
              t("teach.knowledgeGraphPage.preview.count", {
                count: extractedEntities.length,
              })
            }}
          </h4>
          <span class="preview-chip">{{
            t("teach.knowledgeGraphPage.preview.relationCount", {
              count: extractedRelations.length,
            })
          }}</span>
          <span
            v-if="extractedMeta.mock"
            class="preview-chip preview-chip--warning"
            >{{ t("teach.knowledgeGraphPage.preview.mockResult") }}</span
          >
        </div>
        <p v-if="extractedMeta.message" class="preview-message">
          {{ extractedMeta.message }}
        </p>
        <div class="entities-preview">
          <el-tag
            v-for="(entity, idx) in extractedEntities"
            :key="idx"
            class="entity-tag"
            :type="getTypeTagType(entity.type)"
            :closable="!saving && !saveUnknown"
            @close="removeEntity(idx)"
          >
            {{ entity.name }}
          </el-tag>
        </div>
      </div>
      <p v-if="saveError" class="contract-error" role="alert">
        {{ saveError }}
      </p>
      <div v-if="saveUnknown" role="status" class="save-recovery">
        <p>{{ t("teach.knowledgeGraphPage.contract.unknownSave") }}</p>
        <el-button :disabled="loading || saving" @click="loadGraphData">{{
          t("common.refresh")
        }}</el-button>
      </div>
      <template #footer>
        <el-button :disabled="saving" @click="closePreview()">{{
          t("common.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="saving"
          :disabled="saveUnknown || !extractedEntities.length"
          @click="handleSave"
        >
          {{ t("teach.knowledgeGraphPage.actions.save") }}
        </el-button>
      </template>
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY } from "./useTeachKnowledgeGraph";

const ctx = inject(TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY);
const {
  t, saveError, saveUnknown, loading, extractedEntities, extractedRelations,
  extractedMeta, showPreviewDialog, saving, getTypeTagType, loadGraphData,
  removeEntity, handleSave, closePreview,
} = ctx;
</script>

<style scoped src="./TeachKnowledgeGraphPage.part1.scoped.css"></style>
<style scoped src="./TeachKnowledgeGraphPage.part2.scoped.css"></style>
<style scoped src="./TeachKnowledgeGraphPage.part3.scoped.css"></style>
