<template>
  <div
    v-if="visible && selectedText"
    class="selection-popover"
    role="toolbar"
    :aria-label="t('resourceStudyPage.companion.selectionToolbar')"
  >
    <button type="button" class="selection-popover__btn" @click="$emit('explain', selectedText)">
      <Sparkles :size="14" />
      <span>{{ t("resourceStudyPage.companion.actions.explain") }}</span>
    </button>
    <button type="button" class="selection-popover__btn" @click="$emit('quiz', selectedText)">
      <HelpCircle :size="14" />
      <span>{{ t("resourceStudyPage.companion.actions.quiz") }}</span>
    </button>
    <button type="button" class="selection-popover__btn" @click="$emit('note', selectedText)">
      <NotebookPen :size="14" />
      <span>{{ t("resourceStudyPage.companion.actions.saveToNote") }}</span>
    </button>
    <button
      type="button"
      class="selection-popover__close"
      :aria-label="t('common.close')"
      @click="$emit('dismiss')"
    >
      <X :size="13" />
    </button>
  </div>
</template>

<script setup>
import { useI18n } from "vue-i18n";
import { HelpCircle, NotebookPen, Sparkles, X } from "lucide-vue-next";

defineProps({
  visible: { type: Boolean, default: false },
  selectedText: { type: String, default: "" },
});

defineEmits(["explain", "quiz", "note", "dismiss"]);
const { t } = useI18n();
</script>

<style scoped>
.selection-popover {
  display: inline-flex; align-items: center; flex-wrap: wrap; gap: 6px;
  padding: 6px 8px; margin-top: 8px; border-radius: 10px;
  border: 1px solid var(--color-primary); background: var(--surface-1);
  box-shadow: var(--shadow-sm);
}
.selection-popover__btn {
  display: inline-flex; align-items: center; gap: 4px;
  padding: 4px 9px; border-radius: 7px; font-size: 0.78rem; font-weight: 500;
  border: 1px solid var(--border-default); background: var(--surface-2); color: var(--text-primary);
  cursor: pointer;
}
.selection-popover__btn:hover { border-color: var(--color-primary); color: var(--color-primary); }
.selection-popover__close {
  display: inline-flex; align-items: center; justify-content: center;
  width: 24px; height: 24px; border: 0; border-radius: 6px;
  background: transparent; color: var(--text-secondary); cursor: pointer;
}
</style>
