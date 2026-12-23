<template>
  <div class="figure-thumb-wrap" @click.stop>
    <button
      type="button"
      class="figure-thumb img-frame"
      :class="{ 'is-compact': compact, 'is-failed': loadError }"
      :title="resolvedCaption"
      @click.stop="openPreview"
    >
      <img
        v-if="blobUrl && !loadError"
        :src="blobUrl"
        :alt="resolvedCaption"
        loading="lazy"
      />
      <div v-else class="figure-thumb__fallback">
        <ImageIcon :size="16" />
        <span>{{
          loadError
            ? t("common.figure.unavailable")
            : loading
              ? t("common.figure.loading")
              : resolvedCaption
        }}</span>
      </div>
      <span v-if="pageNumber" class="figure-thumb__page">
        {{ t("common.figure.pageBadge", { page: pageNumber }) }}
      </span>
    </button>
    <p v-if="resolvedCaption && !compact" class="figure-thumb__caption">
      {{ resolvedCaption }}
    </p>

    <el-dialog
      v-model="previewVisible"
      :title="resolvedCaption || t('common.figure.previewTitle')"
      width="min(760px, 92vw)"
      append-to-body
    >
      <div class="figure-dialog-body img-frame">
        <img v-if="blobUrl" :src="blobUrl" :alt="resolvedCaption" />
        <p v-else>{{ t("common.figure.unavailable") }}</p>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { Image as ImageIcon } from "lucide-vue-next";
import { loadProtectedAsset } from "@/utils/protectedAsset";

const props = defineProps({
  src: { type: String, required: true },
  caption: { type: String, default: "" },
  pageNumber: { type: [Number, String], default: null },
  compact: { type: Boolean, default: false },
});

const { t } = useI18n();
const blobUrl = ref("");
const loading = ref(false);
const loadError = ref(false);
const previewVisible = ref(false);

let revokeAsset = null;
let loadSeq = 0;

const resolvedCaption = computed(
  () => props.caption || t("common.figure.defaultCaption"),
);

const cleanupAsset = () => {
  if (typeof revokeAsset === "function") {
    revokeAsset();
    revokeAsset = null;
  }
};

const fetchImage = async (src) => {
  cleanupAsset();
  blobUrl.value = "";
  loadError.value = false;
  if (!src) {
    loadError.value = true;
    return;
  }
  const currentSeq = ++loadSeq;
  loading.value = true;
  try {
    const asset = await loadProtectedAsset(src);
    if (currentSeq !== loadSeq) {
      asset.revoke?.();
      return;
    }
    blobUrl.value = asset.url;
    revokeAsset = asset.revoke;
  } catch {
    if (currentSeq === loadSeq) {
      loadError.value = true;
    }
  } finally {
    if (currentSeq === loadSeq) {
      loading.value = false;
    }
  }
};

watch(
  () => props.src,
  (val) => {
    void fetchImage(val);
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  loadSeq++;
  cleanupAsset();
});

const openPreview = () => {
  if (!blobUrl.value || loadError.value) return;
  previewVisible.value = true;
};
</script>

<style scoped>
.figure-thumb-wrap {
  display: grid;
  gap: 4px;
}

.figure-thumb {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 148px;
  height: 92px;
  padding: 0;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-2);
  overflow: hidden;
  cursor: pointer;
  transition:
    border-color var(--transition-fast),
    transform var(--transition-fast);
}

.figure-thumb.is-compact {
  width: 96px;
  height: 62px;
}

.figure-thumb:hover {
  border-color: var(--color-primary);
  transform: translateY(-1px);
}

.figure-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.figure-thumb__fallback {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 6px;
  color: var(--color-text-muted);
  font-size: 11px;
  text-align: center;
}

.figure-thumb__page {
  position: absolute;
  right: 4px;
  bottom: 4px;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(15, 23, 42, 0.72);
  color: #f8fafc;
  font-size: 10px;
  font-weight: 700;
}

.figure-thumb__caption {
  margin: 0;
  font-size: 11px;
  color: var(--color-text-secondary);
  line-height: 1.4;
}

.figure-dialog-body {
  display: flex;
  justify-content: center;
  align-items: center;
  padding: 12px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
}

.figure-dialog-body img {
  max-width: 100%;
  max-height: 70vh;
  object-fit: contain;
}
</style>
