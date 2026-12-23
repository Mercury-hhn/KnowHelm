<template>
  <section
    class="cover-picker"
    :aria-label="t('teach.courseManager.cover.label')"
  >
    <div class="cover-picker__preview" :aria-busy="loading">
      <img
        v-if="preview"
        :src="preview"
        :alt="t('teach.courseManager.cover.preview')"
        @error="handlePreviewError"
      />
      <div v-else class="cover-picker__empty">
        <ImagePlus :size="28" aria-hidden="true" />
        <span>{{
          loading ? t("common.loading") : t("teach.courseManager.cover.empty")
        }}</span>
      </div>
      <span v-if="file" class="cover-picker__pending">{{
        t("teach.courseManager.cover.pending")
      }}</span>
    </div>
    <div class="cover-picker__body">
      <p class="cover-picker__name">
        {{ file?.name || t("teach.courseManager.cover.label") }}
      </p>
      <p class="cover-picker__hint">
        {{ t("teach.courseManager.cover.hint") }}
      </p>
      <div class="cover-picker__actions">
        <el-button :disabled="disabled" @click="input?.click()">
          <Upload :size="15" aria-hidden="true" />
          {{
            t(
              file || cover
                ? "teach.courseManager.cover.replace"
                : "teach.courseManager.cover.choose",
            )
          }}
        </el-button>
        <el-button
          v-if="file"
          text
          :disabled="disabled"
          @click="$emit('update:file', null)"
        >
          {{ t("teach.courseManager.cover.undo") }}
        </el-button>
        <el-button
          v-if="loadError && !file"
          text
          :disabled="disabled"
          @click="retry++"
        >
          {{ t("common.retry") }}
        </el-button>
      </div>
      <p v-if="error || loadError" class="cover-picker__error" role="alert">
        {{ error || t("teach.courseManager.cover.loadError") }}
      </p>
    </div>
    <input
      ref="input"
      type="file"
      accept="image/png,image/jpeg"
      hidden
      :disabled="disabled"
      :aria-label="t('teach.courseManager.cover.choose')"
      @change="selectFile"
    />
  </section>
</template>

<script setup>
import { ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { ImagePlus, Upload } from "lucide-vue-next";
import { loadProtectedAsset } from "@/utils/protectedAsset";

const props = defineProps({
  file: { type: File, default: null },
  cover: { type: String, default: "" },
  disabled: Boolean,
});
const emit = defineEmits(["update:file"]);
const { t } = useI18n();
const input = ref(null);
const preview = ref("");
const error = ref("");
const loading = ref(false);
const loadError = ref(false);
const retry = ref(0);

watch(
  () => [props.file, props.cover, retry.value],
  async ([file, cover], _previous, onCleanup) => {
    let active = true;
    let revoke = () => {};
    onCleanup(() => {
      active = false;
      revoke();
    });
    error.value = "";
    loadError.value = false;
    loading.value = false;
    preview.value = "";
    if (file) {
      preview.value = URL.createObjectURL(file);
      // Capture this URL, because a later selection owns preview.value.
      const url = preview.value;
      revoke = () => URL.revokeObjectURL(url);
    } else if (cover) {
      loading.value = true;
      try {
        const asset = await loadProtectedAsset(cover);
        if (!active) {
          asset.revoke();
          return;
        }
        preview.value = asset.url;
        revoke = asset.revoke;
      } catch {
        if (active) loadError.value = true;
      } finally {
        if (active) loading.value = false;
      }
    }
  },
  { immediate: true },
);

const selectFile = (event) => {
  const file = event.target.files?.[0];
  event.target.value = "";
  if (!file || props.disabled) return;
  if (
    !/\.(png|jpe?g)$/i.test(file.name) ||
    !["image/png", "image/jpeg"].includes(file.type)
  ) {
    error.value = t("teach.courseManager.cover.invalidType");
    return;
  }
  if (file.size === 0 || file.size > 20 * 1024 * 1024) {
    error.value = t("teach.courseManager.cover.invalidSize");
    return;
  }
  error.value = "";
  emit("update:file", file);
};

const handlePreviewError = () => {
  preview.value = "";
  loadError.value = true;
};
</script>

<style scoped>
.cover-picker {
  width: 100%;
  display: grid;
  grid-template-columns: 180px minmax(0, 1fr);
  gap: 20px;
  padding: 16px;
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-surface);
}
.cover-picker__preview {
  position: relative;
  aspect-ratio: 16 / 9;
  overflow: hidden;
  border-radius: 9px;
  background: var(--color-bg-surface-alt);
}
.cover-picker__preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.cover-picker__empty {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 9px;
  color: var(--color-text-secondary);
  font-size: 12px;
  text-align: center;
  padding: 12px;
}
.cover-picker__pending {
  position: absolute;
  bottom: 8px;
  left: 8px;
  border-radius: 6px;
  background: #10243e;
  color: #fff;
  font-size: 0.75rem;
  padding: 4px 8px;
}
.cover-picker__body {
  min-width: 0;
  align-self: center;
}
.cover-picker__name {
  font-size: 14px;
  font-weight: 600;
  line-height: 1.5;
  overflow-wrap: anywhere;
  margin: 0 0 5px;
}
.cover-picker__hint {
  font-size: 12px;
  line-height: 1.65;
  color: var(--color-text-secondary);
  margin: 0 0 10px;
}
.cover-picker__actions {
  display: flex;
  gap: 4px;
  align-items: center;
  flex-wrap: wrap;
}
.cover-picker__actions .el-button {
  margin: 0;
  min-height: 40px;
}
.cover-picker__actions svg {
  margin-right: 6px;
}
.cover-picker__error {
  color: var(--color-danger-strong);
  font-size: 12px;
  line-height: 1.6;
  margin: 8px 0 0;
}
@media (max-width: 560px) {
  .cover-picker {
    grid-template-columns: 1fr;
    gap: 14px;
  }
  .cover-picker__preview {
    max-height: 180px;
  }
  .cover-picker__actions .el-button {
    min-height: 44px;
  }
}
</style>
