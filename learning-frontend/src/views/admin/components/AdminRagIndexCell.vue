<template>
  <div class="rag-index-cell">
    <div class="rag-index-cell__row">
      <el-tag
        :type="tagType"
        size="small"
      >
        {{ displayStatus }}
      </el-tag>
      <span class="rag-index-cell__ver">v{{ row.indexVersion || 1 }}</span>
    </div>
    <div v-if="row.embeddingModel || showProgress" class="rag-index-cell__meta">
      <span v-if="row.embeddingModel">{{ row.embeddingModel }}</span>
      <span v-if="showProgress">
        {{
          t("admin.rag.documents.checkpoint", {
            done: Math.max(0, (row.lastIndexedChunkIndex ?? -1) + 1),
            total: row.chunkCount || 0,
          })
        }}
      </span>
    </div>
    <span v-if="row.stale" class="rag-index-cell__stale">
      {{ t("admin.rag.documents.staleHint") }}
    </span>
  </div>
</template>

<script setup>
import { computed } from "vue";
import { useI18n } from "vue-i18n";

const props = defineProps({
  row: { type: Object, required: true },
});

const { t } = useI18n();

const displayStatus = computed(() =>
  props.row?.stale
    ? "STALE"
    : props.row?.indexStatus || props.row?.status || "PENDING",
);

const tagType = computed(() => {
  const s = String(displayStatus.value).toUpperCase();
  if (s === "READY") return "success";
  if (s === "STALE" || s === "PARTIAL") return "warning";
  if (s === "FAILED") return "danger";
  return "info";
});

const showProgress = computed(
  () =>
    props.row?.status === "PARTIAL" ||
    props.row?.indexStatus === "PARTIAL" ||
    props.row?.status === "INDEXING",
);
</script>

<style scoped>
.rag-index-cell {
  display: grid;
  gap: 4px;
}

.rag-index-cell__row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.rag-index-cell__ver {
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--color-text-muted);
}

.rag-index-cell__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.rag-index-cell__stale {
  font-size: 0.75rem;
  font-weight: 600;
  color: var(--color-warning, #b45309);
}
</style>
