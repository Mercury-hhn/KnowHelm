<template>
  <button
    type="button"
    class="global-search-trigger"
    :aria-label="t('globalSearch.open')"
    :title="`${t('globalSearch.open')} (${shortcut})`"
    aria-haspopup="dialog"
    @click="opened = true"
  >
    <Search :size="16" aria-hidden="true" />
    <span class="global-search-trigger__label">{{ t("globalSearch.open") }}</span>
    <kbd class="global-search-trigger__kbd">{{ shortcut }}</kbd>
  </button>
  <el-dialog
    v-model="opened"
    :title="t('globalSearch.open')"
    width="min(42rem, calc(100vw - 2rem))"
    top="6vh"
    class="global-search-dialog"
    append-to-body
    destroy-on-close
    @opened="searchRef?.focus()"
  >
    <SearchBox
      ref="searchRef"
      v-model="query"
      :results="results"
      :loading="loading"
      :error="error"
      @search="searchNow"
      @select="opened = false"
      @composition-change="composing = $event"
    />
  </el-dialog>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { useI18n } from "vue-i18n";
import { Search } from "lucide-vue-next";
import SearchBox from "./SearchBox.vue";
import { searchWorkspace } from "@/api/search";
import { useAuthStore } from "@/store/auth";

const { t } = useI18n(),
  auth = useAuthStore(),
  route = useRoute();
const opened = ref(false),
  query = ref(""),
  results = ref([]),
  loading = ref(false),
  error = ref("");
const searchRef = ref(null);
const composing = ref(false);
const shortcut = /Mac|iPhone|iPad/.test(navigator.platform) ? "⌘K" : "Ctrl+K";
const accountScope = computed(() => {
  const id = auth.profile?.id ?? auth.profile?.userId;
  return auth.token && id != null && !auth.rolePending
    ? `${id}:${auth.profile?.role}`
    : "";
});
let timer,
  controller,
  revision = 0;
function cancel() {
  revision++;
  clearTimeout(timer);
  controller?.abort();
  controller = null;
  loading.value = false;
}
function linkFor(item, keyword) {
  if (item.type === "course") return `/course/${item.id}`;
  if (item.type === "assignment") {
    if (auth.isTeacher) return `/teach/assignments/${item.id}`;
    if (auth.isAdmin) return `/admin/assignments/${item.id}`;
    return { path: "/assignments", query: { assignmentId: String(item.id) } };
  }
  if (item.type === "assistant_session") {
    return { path: "/assistant", query: { session: String(item.id) } };
  }
  if (item.type === "saved_asset") {
    return {
      path: "/assistant",
      query: item.courseId
        ? { courseId: String(item.courseId), assetId: String(item.id) }
        : { assetId: String(item.id) },
    };
  }
  return {
    path: `/course/${item.courseId}/discussion`,
    query: { keyword, commentId: String(item.id) },
  };
}
function validItem(item) {
  if (
    !item ||
    ![
      "course",
      "assignment",
      "discussion",
      "assistant_session",
      "saved_asset",
    ].includes(item.type) ||
    !Number.isSafeInteger(item.id) ||
    item.id <= 0 ||
    typeof item.title !== "string" ||
    typeof item.description !== "string"
  ) {
    return false;
  }
  if (item.type === "assistant_session" || item.type === "saved_asset") {
    return (
      item.courseId == null ||
      (Number.isSafeInteger(item.courseId) && item.courseId > 0)
    );
  }
  return Number.isSafeInteger(item.courseId) && item.courseId > 0;
}
async function executeSearch() {
  const keyword = query.value.trim();
  if (!opened.value || !accountScope.value || !keyword || composing.value)
    return;
  const requestRevision = revision;
  controller = new window.AbortController();
  loading.value = true;
  error.value = "";
  try {
    const { data } = await searchWorkspace(keyword, {
      signal: controller.signal,
    });
    if (revision !== requestRevision) return;
    if (!Array.isArray(data?.data) || !data.data.every(validItem))
      throw new Error("Invalid search response");
    results.value = data.data.map((item) => ({
      ...item,
      link: linkFor(item, keyword),
    }));
  } catch {
    if (revision === requestRevision) error.value = t("globalSearch.error");
  } finally {
    if (revision === requestRevision) loading.value = false;
  }
}
function searchNow() {
  cancel();
  results.value = [];
  void executeSearch();
}
watch(
  [query, opened, accountScope, composing],
  () => {
    cancel();
    results.value = [];
    error.value = "";
    if (
      opened.value &&
      accountScope.value &&
      query.value.trim() &&
      !composing.value
    ) {
      loading.value = true;
      timer = setTimeout(executeSearch, 250);
    }
  },
  { flush: "sync" },
);
watch(
  accountScope,
  () => {
    opened.value = false;
    query.value = "";
  },
  { flush: "sync" },
);
watch(
  opened,
  (value) => {
    if (!value) {
      query.value = "";
      composing.value = false;
    }
  },
  { flush: "sync" },
);
watch(
  () => route.fullPath,
  () => {
    opened.value = false;
  },
);
function onShortcut(event) {
  if (event.isComposing || !accountScope.value || event.altKey) return;
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
    event.preventDefault();
    opened.value = true;
    searchRef.value?.focus();
  }
}
onMounted(() => window.addEventListener("keydown", onShortcut));
onBeforeUnmount(() => {
  cancel();
  window.removeEventListener("keydown", onShortcut);
});
</script>

<style scoped>
.global-search-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  flex: none;
  min-width: 44px;
  height: 44px;
  padding: 0 12px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-1);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    border-color var(--transition-fast),
    color var(--transition-fast);
}

.global-search-trigger__label {
  white-space: nowrap;
}

.global-search-trigger__kbd {
  display: inline-flex;
  align-items: center;
  padding: 2px 6px;
  border-radius: var(--radius-xs);
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--text-tertiary);
  font-family: var(--font-mono);
  font-size: var(--font-size-2xs);
  line-height: 1.4;
}

@media (max-width: 992px) {
  .global-search-trigger {
    width: 44px;
    height: 44px;
    padding: 0;
  }

  .global-search-trigger__label,
  .global-search-trigger__kbd {
    display: none;
  }
}

@media (hover: hover) and (pointer: fine) {
  .global-search-trigger:hover {
    color: var(--text-primary);
    border-color: var(--border-strong);
    background: var(--surface-2);
  }
}
.global-search-trigger:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 3px;
}
:global(.dialog-fade-enter-active:has(.global-search-dialog)),
:global(.dialog-fade-leave-active:has(.global-search-dialog)),
:global(.dialog-fade-enter-active:has(.global-search-dialog) .global-search-dialog),
:global(.dialog-fade-leave-active:has(.global-search-dialog) .global-search-dialog) {
  animation: none !important;
  transition: none !important;
}
:global(.global-search-dialog) {
  padding: 0;
  max-height: calc(94dvh - 2rem);
  display: flex;
  flex-direction: column;
}
:global(.global-search-dialog .el-dialog__body) {
  padding: 20px !important;
  min-height: 0;
  max-height: none;
  overflow-y: auto;
}
:global(.global-search-dialog .el-dialog__header) {
  padding: 16px 64px 16px 20px !important;
  flex: none;
}
:global(.global-search-dialog .el-dialog__header::after) {
  display: none !important;
}
:global(.global-search-dialog .el-dialog__title) {
  font-size: 1.125rem !important;
}
:global(.global-search-dialog .el-dialog__headerbtn) {
  top: 6px !important;
  right: 12px !important;
  width: 44px !important;
  height: 44px !important;
}
</style>
