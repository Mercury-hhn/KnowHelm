<template>
  <div class="ref-picker-wrap">
    <div v-if="allChips.length" class="ref-chips-bar" role="list" :aria-label="t('assistant.workspace.references.chipsLabel')">
      <span
        v-for="chip in allChips"
        :key="`${chip.type}:${chip.refId}`"
        class="ref-chip"
        :class="{ 'is-pinned': chip.pinned }"
        role="listitem"
      >
        <span class="ref-chip__tag">{{ typeTag(chip.type) }}</span>
        <span class="ref-chip__title">{{ chip.title || `#${chip.refId}` }}</span>
        <button
          type="button"
          class="ref-chip__btn"
          :title="chip.pinned ? t('assistant.workspace.references.unpin') : t('assistant.workspace.references.pin')"
          :aria-label="chip.pinned ? t('assistant.workspace.references.unpin') : t('assistant.workspace.references.pin')"
          @click="$emit('toggle-pin', chip)"
        >
          <PinOff v-if="chip.pinned" :size="12" />
          <Pin v-else :size="12" />
        </button>
        <button
          type="button"
          class="ref-chip__btn"
          :aria-label="t('assistant.workspace.references.remove')"
          @click="$emit('remove', chip)"
        >
          <X :size="12" />
        </button>
      </span>
    </div>

    <div class="ref-picker-trigger-row">
      <button
        type="button"
        class="ref-add-btn"
        :disabled="disabled || !courseId"
        :aria-expanded="open"
        @click="toggleOpen"
      >
        <Plus :size="15" />
        <span>{{ t("assistant.workspace.references.add") }}</span>
        <span v-if="allChips.length" class="ref-count-pill">{{ allChips.length }}/5</span>
      </button>
    </div>

    <el-dialog
      v-model="open"
      :title="t('assistant.workspace.references.dialogTitle')"
      width="min(36rem, calc(100vw - 2rem))"
      append-to-body
      destroy-on-close
    >
      <div class="ref-dialog-body">
        <div class="ref-search-row">
          <Search :size="15" />
          <input
            v-model="keyword"
            type="search"
            class="ref-search-input"
            :placeholder="t('assistant.workspace.references.searchPlaceholder')"
            @input="debouncedLoad"
          />
        </div>

        <div class="ref-tabs" role="tablist">
          <button
            v-for="tab in tabs"
            :key="tab.key"
            type="button"
            role="tab"
            class="ref-tab"
            :class="{ 'is-active': activeTab === tab.key }"
            :aria-selected="activeTab === tab.key"
            @click="activeTab = tab.key"
          >
            {{ tab.label }} ({{ tab.items.length }})
          </button>
        </div>

        <p v-if="loading" class="ref-status">{{ t("common.loading") }}</p>
        <p v-else-if="loadError" class="ref-status is-error">{{ loadError }}</p>
        <div v-else-if="!currentItems.length" class="ref-status">
          {{ t("assistant.workspace.references.empty") }}
        </div>
        <ul v-else class="ref-candidate-list">
          <li v-for="item in currentItems" :key="`${item.type}:${item.refId}`" class="ref-candidate-item">
            <div class="ref-candidate-copy">
              <strong>{{ item.title }}</strong>
              <small>{{ item.subtitle }}</small>
            </div>
            <div class="ref-candidate-actions">
              <button
                type="button"
                class="ref-action-btn"
                :disabled="isSelected(item) || allChips.length >= 5"
                @click="attach(item, false)"
              >
                {{ isSelected(item) ? t("assistant.workspace.references.added") : t("assistant.workspace.references.attachTurn") }}
              </button>
              <button
                type="button"
                class="ref-action-btn is-pin"
                :disabled="isPinned(item) || allChips.length >= 5"
                @click="attach(item, true)"
              >
                <Pin :size="13" />
                <span>{{ t("assistant.workspace.references.pinSession") }}</span>
              </button>
            </div>
          </li>
        </ul>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { Pin, PinOff, Plus, Search, X } from "lucide-vue-next";
import { listAssistantReferenceCandidates } from "@/api/assistantApi";

const props = defineProps({
  courseId: { type: [Number, String], default: null },
  pinnedRefs: { type: Array, default: () => [] },
  turnRefs: { type: Array, default: () => [] },
  disabled: { type: Boolean, default: false },
});

const emit = defineEmits(["attach", "toggle-pin", "remove"]);
const { t } = useI18n();

const open = ref(false);
const activeTab = ref("resources");
const keyword = ref("");
const loading = ref(false);
const loadError = ref("");
const candidates = ref({ resources: [], wrongQuestions: [], savedAssets: [] });
let debounceTimer = null;

const allChips = computed(() => {
  const seen = new Set();
  const list = [];
  for (const item of props.pinnedRefs || []) {
    const key = `${item.type}:${item.refId}`;
    if (!seen.has(key)) {
      seen.add(key);
      list.push({ ...item, pinned: true });
    }
  }
  for (const item of props.turnRefs || []) {
    const key = `${item.type}:${item.refId}`;
    if (!seen.has(key)) {
      seen.add(key);
      list.push({ ...item, pinned: false });
    }
  }
  return list;
});

const tabs = computed(() => [
  { key: "resources", label: t("assistant.workspace.references.tabs.resources"), items: candidates.value.resources || [] },
  { key: "wrongQuestions", label: t("assistant.workspace.references.tabs.wrongQuestions"), items: candidates.value.wrongQuestions || [] },
  { key: "savedAssets", label: t("assistant.workspace.references.tabs.savedAssets"), items: candidates.value.savedAssets || [] },
]);

const currentItems = computed(() => tabs.value.find((tab) => tab.key === activeTab.value)?.items || []);

const typeTag = (type) => {
  const k = String(type || "").toUpperCase();
  if (k === "RESOURCE") return t("assistant.workspace.references.short.resource");
  if (k === "WRONG_QUESTION") return t("assistant.workspace.references.short.wrongQuestion");
  return t("assistant.workspace.references.short.savedAsset");
};

const isSelected = (item) =>
  allChips.value.some((c) => c.type === item.type && String(c.refId) === String(item.refId));

const isPinned = (item) =>
  (props.pinnedRefs || []).some((c) => c.type === item.type && String(c.refId) === String(item.refId));

const loadCandidates = async () => {
  if (!props.courseId) return;
  loading.value = true;
  loadError.value = "";
  try {
    const { data } = await listAssistantReferenceCandidates(props.courseId, keyword.value.trim());
    const payload = data?.data || {};
    candidates.value = {
      resources: Array.isArray(payload.resources) ? payload.resources : [],
      wrongQuestions: Array.isArray(payload.wrongQuestions) ? payload.wrongQuestions : [],
      savedAssets: Array.isArray(payload.savedAssets) ? payload.savedAssets : [],
    };
  } catch {
    loadError.value = t("assistant.workspace.references.loadFailed");
  } finally {
    loading.value = false;
  }
};

const debouncedLoad = () => {
  clearTimeout(debounceTimer);
  debounceTimer = setTimeout(loadCandidates, 220);
};

const toggleOpen = () => {
  open.value = !open.value;
  if (open.value) loadCandidates();
};

const attach = (item, pinned) => {
  emit("attach", { type: item.type, refId: item.refId, title: item.title, pinned });
};

watch(() => props.courseId, () => {
  if (open.value) loadCandidates();
});
</script>

<style scoped>
.ref-picker-wrap { display: grid; gap: 8px; margin-bottom: 8px; }
.ref-chips-bar { display: flex; flex-wrap: wrap; gap: 6px; }
.ref-chip {
  display: inline-flex; align-items: center; gap: 6px; max-width: 100%;
  padding: 4px 8px; border-radius: 999px; font-size: 0.78rem;
  background: var(--surface-2); color: var(--text-primary);
  border: 1px solid var(--border-default);
}
.ref-chip.is-pinned {
  border-color: var(--color-primary);
  background: rgba(var(--color-primary-rgb), 0.1);
}
.ref-chip__tag { font-weight: 600; color: var(--color-primary); flex-shrink: 0; }
.ref-chip__title { max-width: 180px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ref-chip__btn {
  display: inline-flex; align-items: center; justify-content: center;
  min-width: 24px; min-height: 24px; border: 0; border-radius: 50%;
  background: transparent; color: var(--text-secondary); cursor: pointer;
}
.ref-chip__btn:hover { background: var(--surface-hover); color: var(--text-primary); }
.ref-picker-trigger-row { display: flex; align-items: center; gap: 8px; }
.ref-add-btn {
  display: inline-flex; align-items: center; gap: 6px;
  padding: 5px 11px; border-radius: 8px; font-size: 0.8rem; font-weight: 500;
  border: 1px solid var(--border-default); background: var(--surface-2); color: var(--text-primary);
  cursor: pointer; transition: border-color var(--transition-fast), background-color var(--transition-fast);
}
.ref-add-btn:hover:not(:disabled) { border-color: var(--color-primary); background: var(--surface-hover); }
.ref-add-btn:disabled { opacity: 0.5; cursor: not-allowed; }
.ref-count-pill {
  padding: 0 6px; border-radius: 999px; font-size: 0.72rem;
  background: rgba(var(--color-primary-rgb), 0.14); color: var(--color-primary);
}
.ref-dialog-body { display: grid; gap: 12px; }
.ref-search-row {
  display: flex; align-items: center; gap: 8px; padding: 6px 10px;
  border-radius: 8px; border: 1px solid var(--border-default); background: var(--surface-2);
  color: var(--text-secondary);
}
.ref-search-row:focus-within {
  border-color: var(--border-focus);
  box-shadow: var(--focus-ring);
}
.ref-search-input {
  flex: 1; border: 0; outline: 2px solid transparent; background: transparent; color: var(--text-primary); font-size: 0.88rem;
}
.ref-tabs { display: flex; gap: 6px; flex-wrap: wrap; }
.ref-tab {
  padding: 6px 12px; border-radius: 8px; font-size: 0.82rem; font-weight: 500;
  border: 1px solid var(--border-default); background: var(--surface-2); color: var(--text-secondary);
  cursor: pointer;
}
.ref-tab.is-active {
  border-color: var(--color-primary); color: var(--color-primary);
  background: rgba(var(--color-primary-rgb), 0.1);
}
.ref-status { margin: 8px 0; font-size: 0.85rem; color: var(--text-secondary); text-align: center; }
.ref-status.is-error { color: var(--color-danger); }
.ref-candidate-list {
  list-style: none; margin: 0; padding: 0; display: grid; gap: 8px;
  max-height: 320px; overflow-y: auto;
}
.ref-candidate-item {
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  padding: 10px 12px; border-radius: 8px;
  border: 1px solid var(--border-default); background: var(--surface-1);
}
.ref-candidate-copy { min-width: 0; flex: 1; display: grid; gap: 2px; }
.ref-candidate-copy strong { font-size: 0.88rem; color: var(--text-primary); overflow-wrap: anywhere; }
.ref-candidate-copy small { font-size: 0.76rem; color: var(--text-secondary); }
.ref-candidate-actions { display: flex; gap: 6px; flex-shrink: 0; }
.ref-action-btn {
  display: inline-flex; align-items: center; gap: 4px;
  padding: 5px 10px; border-radius: 6px; font-size: 0.78rem;
  border: 1px solid var(--border-default); background: var(--surface-2); color: var(--text-primary);
  cursor: pointer;
}
.ref-action-btn.is-pin { border-color: var(--color-primary); color: var(--color-primary); }
.ref-action-btn:disabled { opacity: 0.48; cursor: not-allowed; }
</style>
