<template>
  <div class="knowledge-assets-page">
    <section class="page-header">
      <div class="header-copy">
        <h1 class="page-title">{{ t("teach.knowledgeAssetsPage.title") }}</h1>
        <p class="page-subtitle">
          {{ t("teach.knowledgeAssetsPage.subtitle") }}
        </p>
      </div>
      <div class="header-actions">
        <el-select
          v-model="selectedCourseId"
          clearable
          class="filter-select"
          :placeholder="
            t('teach.knowledgeAssetsPage.filters.coursePlaceholder')
          "
        >
          <el-option
            v-for="item in courses"
            :key="item.id"
            :label="item.title"
            :value="item.id"
          />
        </el-select>
        <el-select
          v-model="selectedKind"
          clearable
          class="filter-select"
          :placeholder="t('teach.knowledgeAssetsPage.filters.kindPlaceholder')"
        >
          <el-option
            v-for="item in kindOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
    </section>

    <section class="asset-stats">
      <article class="asset-stat">
        <span>{{ t("teach.knowledgeAssetsPage.stats.assets") }}</span>
        <strong>{{ metricsKnown ? assets.length : "--" }}</strong>
      </article>
      <article class="asset-stat">
        <span>{{ t("teach.knowledgeAssetsPage.stats.ready") }}</span>
        <strong>{{ metricsKnown ? readyCount : "--" }}</strong>
      </article>
      <article class="asset-stat">
        <span>{{ t("teach.knowledgeAssetsPage.stats.chunks") }}</span>
        <strong>{{ metricsKnown ? totalChunks : "--" }}</strong>
      </article>
    </section>

    <div v-if="loading" role="status">{{ t("common.loading") }}</div>
    <div v-else-if="loadError || coursesError" role="alert">
      <p>{{ coursesError || loadError }}</p>
      <button type="button" class="empty-action" @click="retryWorkspace">
        {{ t("common.retry") }}
      </button>
    </div>
    <section v-else-if="filteredAssets.length" class="asset-grid">
      <article v-for="item in filteredAssets" :key="item.id" class="asset-card">
        <div class="asset-card__head">
          <div>
            <strong>{{ item.title }}</strong>
            <small>{{ kindLabel(item.assetKind) }}</small>
          </div>
          <el-tag :type="statusType(item.status)" effect="plain">
            {{ statusLabel(item.status) }}
          </el-tag>
        </div>
        <p class="asset-card__meta">
          {{ item.contentType?.toUpperCase?.() || "-" }} ·
          {{
            t("teach.knowledgeAssetsPage.asset.chunkCount", {
              count:
                Number.isInteger(item.chunkCount) && item.chunkCount >= 0
                  ? item.chunkCount
                  : "--",
            })
          }}
        </p>
        <p v-if="item.textPreview" class="asset-card__preview">
          {{ item.textPreview }}
        </p>
        <div class="asset-card__foot">
          <button
            v-if="item.resourceId && item.courseId"
            type="button"
            class="asset-source"
            @click="
              router.push({
                path: '/teach/resources',
                query: {
                  courseId: String(item.courseId),
                  resourceId: String(item.resourceId),
                },
              })
            "
          >
            {{
              t("teach.knowledgeAssetsPage.asset.resource", {
                id: item.resourceId,
              })
            }}
          </button>
          <span v-else-if="item.podcastId">{{
            t("teach.knowledgeAssetsPage.asset.podcast", { id: item.podcastId })
          }}</span>
          <span>{{ formatDate(item.updatedAt) }}</span>
        </div>
      </article>
    </section>

    <div v-else class="empty-state">
      <FolderOpen :size="20" />
      <h3>{{ t("teach.knowledgeAssetsPage.empty.title") }}</h3>
      <p>{{ t("teach.knowledgeAssetsPage.empty.description") }}</p>
      <button
        type="button"
        class="empty-action"
        @click="router.push('/teach/resources')"
      >
        {{ t("teach.knowledgeAssetsPage.empty.action") }}
      </button>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { FolderOpen } from "lucide-vue-next";
import dayjs from "dayjs";
import http from "@/api/http";
import { useAuthStore } from "@/store/auth";

const router = useRouter();
const auth = useAuthStore();
let epoch = 0,
  requestVersion = 0,
  disposed = false;
const loading = ref(false),
  loadError = ref(""),
  coursesError = ref("");
const valid = (scope) => !disposed && scope === epoch && auth.isAuthenticated;
const metricsKnown = computed(
  () =>
    !loading.value &&
    !loadError.value &&
    !coursesError.value &&
    auth.isAuthenticated,
);
const { t } = useI18n();

const courses = ref([]);
const assets = ref([]);
const selectedCourseId = ref(null);
const selectedKind = ref(null);

const kindOptions = computed(() => [
  {
    value: "RESOURCE_FILE",
    label: t("teach.knowledgeAssetsPage.kinds.resourceFile"),
  },
  {
    value: "RESOURCE_TRANSCRIPT",
    label: t("teach.knowledgeAssetsPage.kinds.resourceTranscript"),
  },
  {
    value: "PODCAST_SCRIPT",
    label: t("teach.knowledgeAssetsPage.kinds.podcastScript"),
  },
]);

const filteredAssets = computed(() =>
  assets.value.filter(
    (item) => !selectedKind.value || item.assetKind === selectedKind.value,
  ),
);

const readyCount = computed(
  () => assets.value.filter((item) => item.status === "READY").length,
);

const totalChunks = computed(() =>
  assets.value.every(
    (item) => Number.isInteger(item.chunkCount) && item.chunkCount >= 0,
  )
    ? assets.value.reduce((sum, item) => sum + item.chunkCount, 0)
    : "--",
);

const loadCourses = async () => {
  const scope = epoch;
  coursesError.value = "";
  try {
    const { data } = await http.get("/api/courses/teaching", {
      silentHttpError: true,
    });
    if (!valid(scope)) return;
    if (!Array.isArray(data?.data)) throw new Error("Invalid courses");
    courses.value = data.data;
  } catch (e) {
    if (!valid(scope)) return;
    courses.value = [];
    coursesError.value = t(
      e?.response?.status === 403
        ? "teach.resourcePreparation.forbidden"
        : "teach.resourcePreparation.loadFailed",
    );
  }
};

const loadAssets = async () => {
  const scope = epoch,
    request = ++requestVersion;
  assets.value = [];
  loading.value = true;
  loadError.value = "";
  try {
    const params = selectedCourseId.value
      ? { courseId: selectedCourseId.value }
      : undefined;
    const { data } = await http.get("/api/knowledge-assets", {
      params,
      silentHttpError: true,
    });
    if (!valid(scope) || request !== requestVersion) return;
    if (!Array.isArray(data?.data)) throw new Error("Invalid assets");
    assets.value = data.data;
  } catch (e) {
    if (!valid(scope) || request !== requestVersion) return;
    loadError.value = t(
      e?.response?.status === 403
        ? "teach.resourcePreparation.forbidden"
        : "teach.resourcePreparation.loadFailed",
    );
    assets.value = [];
    console.warn("[TeachKnowledgeAssets] assets load failed", e);
  } finally {
    if (valid(scope) && request === requestVersion) loading.value = false;
  }
};

const retryWorkspace = async () => {
  const scope = epoch;
  if (coursesError.value) await loadCourses();
  if (valid(scope) && !coursesError.value) await loadAssets();
};

const kindLabel = (kind) =>
  kindOptions.value.find((option) => option.value === kind)?.label || "--";

const statusType = (status) =>
  ({ READY: "success", FAILED: "danger", EMPTY: "warning", PARSING: "info" })[
    status
  ] || "info";

const statusLabel = (status) =>
  !["READY", "FAILED", "EMPTY", "PARSING"].includes(status)
    ? "--"
    : t(
        `teach.knowledgeAssetsPage.status.${String(status || "").toLowerCase()}`,
      );

const formatDate = (value) =>
  value ? dayjs(value).format("YYYY/MM/DD HH:mm") : "-";

watch(selectedCourseId, () => {
  void loadAssets();
});

watch(
  () => [auth.accountRevision, auth.profile?.id, auth.isAuthenticated],
  async () => {
    epoch++;
    requestVersion++;
    assets.value = [];
    courses.value = [];
    selectedCourseId.value = null;
    if (auth.isAuthenticated) {
      await loadCourses();
      await loadAssets();
    }
  },
  { flush: "sync" },
);
onBeforeUnmount(() => {
  disposed = true;
  epoch++;
});
onMounted(async () => {
  if (auth.isAuthenticated) {
    await loadCourses();
    if (auth.isAuthenticated) await loadAssets();
  }
});
</script>

<style scoped>
.knowledge-assets-page {
  padding: 24px;
  display: grid;
  gap: 20px;
  min-width: 0;
  font-size: 1rem;
  overflow-x: clip;
}

.page-header,
.asset-stat,
.asset-card,
.empty-state {
  background: var(--surface-1);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  border-radius: var(--radius-card);
  box-shadow: 0 16px 32px rgba(15, 23, 42, 0.08);
}

.page-header {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  padding: 22px;
  align-items: flex-start;
}

.header-copy {
  display: grid;
  gap: 8px;
  min-width: 0;
}

.page-title {
  margin: 0;
  font-size: 1.75rem;
  color: var(--text-primary);
  text-wrap: balance;
  overflow-wrap: anywhere;
}

.page-subtitle {
  margin: 0;
  color: var(--text-secondary);
  max-width: 56ch;
}

.header-actions {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  min-width: 0;
  flex: 1 1 320px;
  justify-content: flex-end;
}

.filter-select {
  width: min(220px, 100%);
  min-width: 0;
  flex: 1 1 220px;
}

.asset-stats,
.asset-grid {
  display: grid;
  gap: 16px;
}

.asset-stats {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.asset-stat {
  padding: 18px;
  display: grid;
  gap: 8px;
}

.asset-stat span {
  color: var(--text-secondary);
  font-size: 0.8125rem;
}

.asset-stat strong {
  font-size: 1.75rem;
  color: var(--text-primary);
}

.asset-grid {
  grid-template-columns: repeat(auto-fill, minmax(min(280px, 100%), 1fr));
}

.asset-card {
  padding: 18px;
  display: grid;
  gap: 12px;
  min-width: 0;
  overflow-wrap: anywhere;
}

.asset-card__head,
.asset-card__foot {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
}

.asset-card__head > div {
  min-width: 0;
}

.asset-card__foot {
  flex-wrap: wrap;
}

.asset-card :deep(.el-tag) {
  height: auto;
  max-width: 100%;
  white-space: normal;
  line-height: 1.4;
}

.asset-card__head strong {
  display: block;
  color: var(--text-primary);
}

.asset-card__head small,
.asset-card__meta,
.asset-card__foot {
  color: var(--text-secondary);
}

.asset-card__preview {
  margin: 0;
  color: var(--text-secondary);
  line-height: 1.6;
}

.empty-state {
  padding: 48px 24px;
  text-align: center;
  display: grid;
  gap: 12px;
  justify-items: center;
  color: var(--text-secondary);
}

.empty-action {
  border: none;
  border-radius: 12px;
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary-dark);
  padding: 10px 16px;
  cursor: pointer;
}

@media (max-width: 900px) {
  .page-header {
    align-items: stretch;
  }

  .header-actions {
    width: 100%;
    display: grid;
    grid-auto-flow: row !important;
    grid-auto-columns: initial !important;
    grid-template-columns: 1fr;
    align-items: stretch;
  }

  .header-actions > .filter-select {
    width: 100% !important;
    max-width: 100%;
    min-width: 0;
    flex: none;
    justify-self: stretch;
  }

  .asset-stats {
    grid-template-columns: 1fr;
  }
}

.knowledge-assets-page {
  padding: 20px;
}

.page-header,
.asset-stat,
.asset-card,
.empty-state {
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-sm);
}

.page-header {
  padding: 20px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  background: var(--surface-1);
}

.page-title {
  font-size: 1.5rem;
  line-height: 1.2;
}

.page-subtitle {
  text-wrap: pretty;
}

.header-actions {
  gap: 12px;
}

.filter-select {
  width: min(220px, 100%);
  max-width: 100%;
}

.filter-select,
.filter-select :deep(.el-select__wrapper),
.filter-select :deep(.ep-select__wrapper) {
  min-width: 0;
}

.page-header,
.asset-stat,
.asset-card,
.empty-state {
  max-width: 100%;
}

.filter-select :deep(.el-select__wrapper),
.filter-select :deep(.ep-select__wrapper) {
  min-height: 44px;
}

.filter-select :deep(.el-select__selection),
.filter-select :deep(.el-select__placeholder),
.filter-select :deep(.el-select__selected-item),
.filter-select :deep(.el-select__input),
.filter-select :deep(.ep-select__selection),
.filter-select :deep(.ep-select__placeholder),
.filter-select :deep(.ep-select__selected-item),
.filter-select :deep(.ep-select__input),
.filter-select :deep(.ep-select__input-wrapper) {
  min-width: 0 !important;
  max-width: 100%;
}

.asset-stat,
.asset-card,
.empty-state {
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
}

.asset-stat {
  padding: 16px;
}

.asset-stat strong {
  font-variant-numeric: tabular-nums;
}

.asset-card {
  padding: 16px;
}

.asset-card__preview,
.asset-card__head strong,
.asset-card__meta,
.asset-card__foot {
  text-wrap: pretty;
}

.empty-state {
  padding: 36px 20px;
}

.empty-action {
  min-height: 44px;
  border-radius: var(--radius-base);
}

@media (prefers-reduced-motion: reduce) {
  .asset-card,
  .empty-action {
    transition: none;
  }
}

@media (forced-colors: active) {
  .page-header,
  .asset-stat,
  .asset-card,
  .empty-state {
    forced-color-adjust: auto;
    background: Canvas;
    color: CanvasText;
    border: 1px solid CanvasText;
    box-shadow: none;
  }

  .filter-select :deep(.el-select__wrapper),
  .empty-action {
    forced-color-adjust: auto;
    border: 1px solid CanvasText;
    background: Canvas;
    color: CanvasText;
  }
}

@media (max-width: 640px) {
  .header-actions {
    grid-template-columns: 1fr;
  }

  .filter-select {
    width: 100%;
    justify-self: stretch;
  }

  .filter-select :deep(.el-select__wrapper),
  .filter-select :deep(.ep-select__wrapper) {
    width: 100%;
  }
}
.knowledge-assets-page {
  color: var(--text-primary);
  background: var(--surface-base);
}
.asset-card,
.page-header,
.asset-stat {
  background: var(--surface-1);
  border-color: var(--border-light);
}
.asset-source {
  min-height: 44px;
  color: var(--primary);
  background: var(--surface-2);
  border: 1px solid var(--border-light);
  border-radius: 6px;
  font: inherit;
}
button:focus-visible,
a:focus-visible {
  outline: 3px solid var(--primary);
  outline-offset: 3px;
}
@media (prefers-reduced-motion: reduce) {
  *,
  *::before,
  *::after {
    animation: none !important;
    transition: none !important;
  }
}

.filter-select :deep(.el-select__wrapper) {
  background: var(--surface-2) !important;
  border: 1px solid var(--border-light);
}
.filter-select :deep(.el-select__selected-item) {
  color: var(--text-primary) !important;
}

.filter-select :deep(.el-select__wrapper) {
  font-size: 0.875rem;
  line-height: 1.5;
}
</style>
