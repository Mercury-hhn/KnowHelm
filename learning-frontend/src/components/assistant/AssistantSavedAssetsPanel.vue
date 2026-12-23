<template>
  <section class="assistant-saved-assets" aria-live="polite">
    <header class="assistant-saved-assets__header">
      <div>
        <h3>{{ t("assistant.workspace.savedAssets.title") }}</h3>
        <p>{{ t("assistant.workspace.savedAssets.description") }}</p>
      </div>
      <div class="assistant-saved-assets__header-actions">
        <button
          type="button"
          class="assistant-saved-assets__icon-btn"
          :title="trashMode ? t('assistant.workspace.recycleBin.backToActive') : t('assistant.workspace.recycleBin.title')"
          :aria-label="trashMode ? t('assistant.workspace.recycleBin.backToActive') : t('assistant.workspace.recycleBin.title')"
          @click="$emit('toggle-trash')"
        >
          <RotateCcw v-if="trashMode" :size="16" />
          <Trash2 v-else :size="16" />
        </button>
        <button
          type="button"
          class="assistant-saved-assets__icon-btn"
          :aria-label="t('assistant.workspace.savedAssets.refresh')"
          :disabled="loading"
          @click="$emit('refresh')"
        >
          <RefreshCw :size="16" />
        </button>
      </div>
    </header>

    <p v-if="error" class="assistant-saved-assets__state is-error" role="alert">
      {{ t("assistant.workspace.savedAssets.error") }}
    </p>
    <p
      v-else-if="successMessage"
      class="assistant-saved-assets__state is-success"
    >
      {{ successMessage }}
    </p>

    <div v-if="loading && !assets.length" class="assistant-saved-assets__empty">
      <LoaderCircle :size="22" />
      <strong>{{ t("assistant.workspace.savedAssets.loading") }}</strong>
    </div>

    <div v-else-if="!assets.length" class="assistant-saved-assets__empty">
      <BookmarkCheck :size="24" />
      <strong>{{ t("assistant.workspace.savedAssets.emptyTitle") }}</strong>
      <span>{{ t("assistant.workspace.savedAssets.emptyDescription") }}</span>
    </div>

    <ol v-else class="assistant-saved-assets__list">
      <li v-for="asset in assets" :key="asset.id">
        <article>
          <header>
            <div>
              <strong>{{ asset.title || kindLabel(asset.kind) }}</strong>
              <span
                >{{ kindLabel(asset.kind) }} ·
                {{ statusLabel(asset.status) }}</span
              >
            </div>
          </header>
          <p v-if="asset.selectedText">{{ asset.selectedText }}</p>
          <footer>
            <span>{{ sourceLabel(asset) }}</span>
            <time v-if="asset.createdAt">{{
              formatDate(asset.createdAt)
            }}</time>
            <div class="assistant-saved-assets__item-actions">
              <button
                v-if="!trashMode"
                type="button"
                class="assistant-saved-assets__mini-btn"
                @click="$emit('soft-delete', asset)"
              >
                <Trash2 :size="13" />
                <span>{{ t("common.delete") }}</span>
              </button>
              <template v-else>
                <button
                  type="button"
                  class="assistant-saved-assets__mini-btn"
                  @click="$emit('restore', asset)"
                >
                  <RotateCcw :size="13" />
                  <span>{{ t("assistant.workspace.recycleBin.restore") }}</span>
                </button>
                <button
                  type="button"
                  class="assistant-saved-assets__mini-btn is-danger"
                  @click="$emit('permanent-delete', asset)"
                >
                  <Trash2 :size="13" />
                  <span>{{ t("assistant.workspace.recycleBin.permanentDelete") }}</span>
                </button>
              </template>
            </div>
          </footer>
        </article>
      </li>
    </ol>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";
import { BookmarkCheck, LoaderCircle, RefreshCw, RotateCcw, Trash2 } from "lucide-vue-next";

defineProps({
  assets: { type: Array, default: () => [] },
  error: { type: String, default: "" },
  loading: { type: Boolean, default: false },
  successMessage: { type: String, default: "" },
  trashMode: { type: Boolean, default: false },
});

defineEmits(["refresh", "toggle-trash", "soft-delete", "restore", "permanent-delete"]);

const { t, te } = useI18n();

const label = (prefix, value, fallback) => {
  const key = `${prefix}.${String(value || fallback).toLowerCase()}`;
  return te(key) ? t(key) : t(`${prefix}.${fallback}`);
};

const kindLabel = (kind) =>
  label("assistant.workspace.savedAssets.kind", kind, "notebook");
const statusLabel = (status) =>
  label("assistant.workspace.savedAssets.status", status, "saved");

const sourceLabel = (asset) => {
  if (asset.sourceRequestId) {
    return t("assistant.workspace.savedAssets.sourceRequest", {
      requestId: asset.sourceRequestId,
    });
  }
  if (asset.sourceTurnId) {
    return t("assistant.workspace.savedAssets.sourceTurn", {
      turnId: asset.sourceTurnId,
    });
  }
  return t("assistant.workspace.savedAssets.sourceUnknown");
};

const formatDate = (value) => {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "";
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "short",
    timeStyle: "short",
  }).format(date);
};
</script>

<style scoped>
.assistant-saved-assets {
  display: grid;
  gap: 14px;
}

.assistant-saved-assets__header {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.assistant-saved-assets__header > div {
  min-width: 0;
  flex: 1;
}

.assistant-saved-assets h3 {
  margin: 0;
  color: var(--color-text);
  font-size: 1.1rem;
  line-height: 1.4;
}

.assistant-saved-assets p {
  margin: 4px 0 0;
  color: var(--color-text-secondary);
  font-size: 0.84rem;
  line-height: 1.6;
  text-wrap: pretty;
}

.assistant-saved-assets__icon-btn {
  width: 44px;
  min-height: 44px;
  padding: 0;
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: 8px;
  background: var(--color-surface-hover);
  color: var(--color-text);
  cursor: pointer;
  transition:
    transform var(--transition-fast),
    border-color var(--transition-fast),
    box-shadow var(--transition-fast),
    background var(--transition-fast);
}

.assistant-saved-assets__icon-btn:hover:not(:disabled) {
  transform: translateY(-1px);
  border-color: rgba(var(--color-primary-rgb), 0.22);
  box-shadow: 0 10px 18px rgba(15, 23, 42, 0.06);
}

.assistant-saved-assets__icon-btn:disabled {
  cursor: not-allowed;
  opacity: 0.58;
}

.assistant-saved-assets__state {
  border-radius: 8px;
  padding: 10px 12px;
  font-size: 0.8rem;
}

.assistant-saved-assets__state.is-error {
  background: rgba(220, 38, 38, 0.08);
  color: var(--color-danger-strong);
}

.assistant-saved-assets__state.is-success {
  background: rgba(22, 163, 74, 0.08);
  color: var(--color-success-strong);
}

.assistant-saved-assets__empty {
  min-height: 150px;
  display: grid;
  place-items: center;
  align-content: center;
  gap: 8px;
  border: 1px dashed rgba(var(--color-primary-rgb), 0.14);
  border-radius: 12px;
  background: var(--color-bg-alt);
  color: var(--color-info-strong);
  text-align: center;
}

.assistant-saved-assets__empty strong {
  color: var(--color-text);
  font-size: 0.92rem;
}

.assistant-saved-assets__empty span {
  max-width: 30ch;
  color: var(--color-text-muted);
  font-size: 0.8rem;
  line-height: 1.55;
}

.assistant-saved-assets__list {
  display: grid;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.assistant-saved-assets__list article {
  display: grid;
  gap: 8px;
  padding: 12px;
  border-radius: 8px;
  background: var(--color-surface);
  box-shadow: inset 0 0 0 1px rgba(var(--color-primary-rgb), 0.1);
}

.assistant-saved-assets__list header {
  display: flex;
  min-width: 0;
}

.assistant-saved-assets__list strong,
.assistant-saved-assets__list span,
.assistant-saved-assets__list time {
  overflow-wrap: anywhere;
}

.assistant-saved-assets__list strong {
  display: block;
  color: var(--color-text);
  font-size: 0.9rem;
}

.assistant-saved-assets__list header span,
.assistant-saved-assets__list footer {
  color: var(--color-text-muted);
  font-size: 0.76rem;
  line-height: 1.55;
}

.assistant-saved-assets__list p {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 4;
}

.assistant-saved-assets__list footer {
  display: grid;
  gap: 4px;
}

.assistant-saved-assets__header-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.assistant-saved-assets__item-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 4px;
}

.assistant-saved-assets__mini-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 8px;
  border-radius: 6px;
  font-size: 0.74rem;
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--text-primary);
  cursor: pointer;
}

.assistant-saved-assets__mini-btn.is-danger {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.35);
}

@media (prefers-reduced-motion: reduce) {
  .assistant-saved-assets__icon-btn,
  .assistant-saved-assets__icon-btn:hover:not(:disabled) {
    transform: none;
    transition: none;
  }
}
</style>
