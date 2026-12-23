<template>
  <AdminPageShell
    compact
    :kicker="t('admin.knowledgeGraph.hero.kicker')"
    :title="t('admin.knowledgeGraph.hero.title')"
    :description="t('admin.knowledgeGraph.hero.description')"
    :badge="t('admin.knowledgeGraph.hero.badge')"
  >
    <template #actions>
      <button type="button" class="primary-btn" @click="openExtractDialog">
        <Plus :size="18" aria-hidden="true" />
        <span>{{ t("admin.knowledgeGraph.manager.actions.extract") }}</span>
      </button>
    </template>

    <section class="summary-grid">
      <article
        v-for="item in summaryCards"
        :key="item.label"
        class="summary-card"
      >
        <span class="summary-label">{{ item.label }}</span>
        <strong class="summary-value">{{ item.value }}</strong>
        <p class="summary-hint">{{ item.hint }}</p>
      </article>
    </section>

    <section class="workspace-card">
      <div class="toolbar">
        <el-select
          v-model="selectedCourseId"
          class="toolbar-select"
          filterable
          :placeholder="
            t('admin.knowledgeGraph.manager.filters.coursePlaceholder')
          "
        >
          <el-option
            v-for="course in courseList"
            :key="course.id"
            :label="course.title"
            :value="course.id"
          />
        </el-select>
        <label class="search-box">
          <Search :size="16" aria-hidden="true" />
          <el-input
            v-model="searchQuery"
            class="search-input"
            :placeholder="
              t('admin.knowledgeGraph.manager.filters.searchPlaceholder')
            "
            clearable
            @keyup.enter="handleSearch"
          />
        </label>
        <button type="button" class="ghost-btn" @click="handleSearch">
          {{ t("admin.knowledgeGraph.manager.actions.search") }}
        </button>
        <button
          type="button"
          class="ghost-btn"
          :disabled="loading"
          @click="loadGraphData"
        >
          {{ t("admin.knowledgeGraph.manager.actions.refresh") }}
        </button>
        <div class="view-switch" role="tablist">
          <button
            type="button"
            role="tab"
            class="view-switch__btn"
            :class="{ 'is-active': viewMode === 'graph' }"
            :aria-selected="viewMode === 'graph'"
            @click="viewMode = 'graph'"
          >
            {{ t("admin.knowledgeGraph.manager.views.graph") }}
          </button>
          <button
            type="button"
            role="tab"
            class="view-switch__btn"
            :class="{ 'is-active': viewMode === 'list' }"
            :aria-selected="viewMode === 'list'"
            @click="viewMode = 'list'"
          >
            {{ t("admin.knowledgeGraph.manager.views.list") }}
          </button>
        </div>
      </div>

      <div v-if="viewMode === 'graph' && graphData.nodes.length" class="admin-graph-canvas">
        <KnowledgeGraph :data="graphData" />
      </div>

      <div class="content-grid">
        <article class="panel-card">
          <div class="panel-head">
            <div>
              <span class="panel-kicker">{{
                t("admin.knowledgeGraph.manager.panels.nodes.kicker")
              }}</span>
              <h3>
                {{ t("admin.knowledgeGraph.manager.panels.nodes.title") }}
              </h3>
            </div>
            <span class="panel-meta">{{
              t("admin.knowledgeGraph.manager.panels.nodes.count", {
                count: graphData.nodes.length,
              })
            }}</span>
          </div>
          <ul v-if="graphData.nodes.length" class="entity-list">
            <li v-for="node in visibleNodes" :key="node.id" class="entity-item">
              <div>
                <strong>{{ node.name }}</strong>
                <p>{{ getNodeTypeLabel(node.type) }}</p>
              </div>
              <button
                type="button"
                class="ghost-btn ghost-btn--sm"
                @click="focusNode(node.name)"
              >
                {{ t("admin.knowledgeGraph.manager.actions.viewRelations") }}
              </button>
            </li>
          </ul>
          <div v-else class="empty-state">
            <Share2 :size="20" />
            <p>
              {{
                loading
                  ? t("admin.knowledgeGraph.manager.states.loadingNodes")
                  : t("admin.knowledgeGraph.manager.states.emptyNodes")
              }}
            </p>
          </div>
        </article>

        <article class="panel-card">
          <div class="panel-head">
            <div>
              <span class="panel-kicker">{{
                t("admin.knowledgeGraph.manager.panels.relations.kicker")
              }}</span>
              <h3>
                {{ t("admin.knowledgeGraph.manager.panels.relations.title") }}
              </h3>
            </div>
            <span class="panel-meta">{{
              t("admin.knowledgeGraph.manager.panels.relations.count", {
                count: relationList.length,
              })
            }}</span>
          </div>
          <ul v-if="searchResults.length" class="result-list">
            <li
              v-for="item in searchResults"
              :key="item.id || item.name"
              class="result-item"
            >
              <strong>{{ item.name }}</strong>
              <p>{{ getNodeTypeLabel(item.type) }}</p>
            </li>
          </ul>
          <ul v-else-if="relationList.length" class="result-list">
            <li
              v-for="relation in relationList"
              :key="`${relation.source}-${relation.target}-${relation.label}`"
              class="result-item"
            >
              <strong>{{ resolveNodeName(relation.source) }} → {{ resolveNodeName(relation.target) }}</strong>
              <p>
                {{
                  relation.label ||
                  relation.type ||
                  t("admin.knowledgeGraph.manager.fallbacks.relation")
                }}
              </p>
            </li>
          </ul>
          <div v-else class="empty-state">
            <LayoutDashboard :size="20" />
            <p>{{ t("admin.knowledgeGraph.manager.states.emptyRelations") }}</p>
          </div>
        </article>
      </div>
    </section>

    <el-dialog
      v-model="showExtractDialog"
      :title="t('admin.knowledgeGraph.manager.dialogs.extractTitle')"
      width="640px"
    >
      <el-form label-position="top">
        <el-form-item
          :label="t('admin.knowledgeGraph.manager.dialogs.extractField')"
        >
          <el-input
            v-model="extractContent"
            type="textarea"
            :rows="8"
            :placeholder="
              t('admin.knowledgeGraph.manager.dialogs.extractPlaceholder')
            "
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showExtractDialog = false">{{
          t("common.cancel")
        }}</el-button>
        <el-button type="primary" :loading="extracting" @click="handleExtract">
          {{ t("admin.knowledgeGraph.manager.actions.startExtract") }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="showPreviewDialog"
      :title="t('admin.knowledgeGraph.manager.dialogs.previewTitle')"
      width="760px"
    >
      <div class="preview-grid">
        <div class="preview-panel">
          <div class="preview-head">
            <h4>
              {{ t("admin.knowledgeGraph.manager.dialogs.entitiesTitle") }}
            </h4>
            <span>{{
              t("admin.knowledgeGraph.manager.dialogs.entityCount", {
                count: extractedEntities.length,
              })
            }}</span>
          </div>
          <ul class="preview-list">
            <li
              v-for="(entity, index) in extractedEntities"
              :key="`${entity.name}-${index}`"
              class="preview-item"
            >
              <div>
                <strong>{{ entity.name }}</strong>
                <p>
                  {{
                    entity.type ||
                    t("admin.knowledgeGraph.manager.fallbacks.concept")
                  }}
                </p>
              </div>
              <button
                type="button"
                class="row-action row-action--danger"
                @click="removeEntity(index)"
              >
                {{ t("admin.knowledgeGraph.manager.actions.remove") }}
              </button>
            </li>
          </ul>
        </div>

        <div class="preview-panel">
          <div class="preview-head">
            <h4>
              {{ t("admin.knowledgeGraph.manager.dialogs.relationsTitle") }}
            </h4>
            <span>{{
              t("admin.knowledgeGraph.manager.dialogs.relationCount", {
                count: extractedRelations.length,
              })
            }}</span>
          </div>
          <ul class="preview-list">
            <li
              v-for="(relation, index) in extractedRelations"
              :key="`${relation.source}-${relation.target}-${index}`"
              class="preview-item"
            >
              <div>
                <strong>{{ relation.source }} → {{ relation.target }}</strong>
                <p>
                  {{
                    relation.label ||
                    relation.type ||
                    t("admin.knowledgeGraph.manager.fallbacks.relation")
                  }}
                </p>
              </div>
            </li>
          </ul>
        </div>
      </div>

      <div class="bind-grid">
        <el-select
          v-model="bindSectionId"
          clearable
          filterable
          :placeholder="
            t('admin.knowledgeGraph.manager.filters.bindSectionPlaceholder')
          "
        >
          <el-option
            v-for="section in sectionOptions"
            :key="section.id"
            :label="section.title"
            :value="section.id"
          />
        </el-select>
        <el-select
          v-model="bindResourceId"
          clearable
          filterable
          :placeholder="
            t('admin.knowledgeGraph.manager.filters.bindResourcePlaceholder')
          "
        >
          <el-option
            v-for="resource in filteredResourceOptions"
            :key="resource.id"
            :label="getResourceLabel(resource)"
            :value="resource.id"
          />
        </el-select>
      </div>

      <template #footer>
        <el-button @click="showPreviewDialog = false">{{
          t("common.cancel")
        }}</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">{{
          t("admin.knowledgeGraph.manager.actions.save")
        }}</el-button>
      </template>
    </el-dialog>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { ElMessage } from "element-plus";
import { LayoutDashboard, Plus, Search, Share2 } from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import KnowledgeGraph from "@/components/KnowledgeGraph.vue";
import http from "@/api/http";
import {
  buildKnowledgeGraphSavePayload,
  canSaveKnowledgeGraphExtraction,
  normalizeKnowledgeGraphExtractionResult,
} from "@/utils/knowledgeGraph";

const { t } = useI18n();

const loading = ref(false);
const selectedCourseId = ref(null);
const courseList = ref([]);
const graphData = ref({ nodes: [], links: [] });
const searchQuery = ref("");
const searchResults = ref([]);
const showExtractDialog = ref(false);
const extractContent = ref("");
const extracting = ref(false);
const showPreviewDialog = ref(false);
const saving = ref(false);
const extractedEntities = ref([]);
const extractedRelations = ref([]);
const extractedMeta = ref({ mock: false, message: "", extractionToken: "" });
const sectionOptions = ref([]);
const resourceOptions = ref([]);
const bindSectionId = ref(null);
const bindResourceId = ref(null);
const viewMode = ref("graph");

const nodeNameById = computed(() => {
  const map = new Map();
  for (const node of graphData.value.nodes || []) {
    if (node?.id != null) {
      map.set(String(node.id), node.name || String(node.id));
    }
  }
  return map;
});

const resolveNodeName = (ref) => {
  if (ref && typeof ref === "object") {
    return ref.name || nodeNameById.value.get(String(ref.id)) || String(ref.id || "");
  }
  const key = String(ref ?? "");
  return nodeNameById.value.get(key) || key;
};

const getNodeTypeLabel = (type) => {
  const key = String(type || "concept").trim().toLowerCase();
  const path = `admin.knowledgeGraph.manager.types.${key}`;
  const mapped = t(path);
  return mapped !== path
    ? mapped
    : t("admin.knowledgeGraph.manager.fallbacks.concept");
};

const visibleNodes = computed(() => graphData.value.nodes.slice(0, 8));
const relationList = computed(() => graphData.value.links.slice(0, 12));

const filteredResourceOptions = computed(() => {
  const sectionId = Number(bindSectionId.value);
  if (!Number.isFinite(sectionId) || sectionId <= 0)
    return resourceOptions.value;
  return resourceOptions.value.filter(
    (item) => Number(item?.sectionId) === sectionId,
  );
});

const summaryCards = computed(() => [
  {
    label: t("admin.knowledgeGraph.manager.summary.courses.label"),
    value: courseList.value.length,
    hint: t("admin.knowledgeGraph.manager.summary.courses.hint"),
  },
  {
    label: t("admin.knowledgeGraph.manager.summary.nodes.label"),
    value: graphData.value.nodes.length,
    hint: t("admin.knowledgeGraph.manager.summary.nodes.hint"),
  },
  {
    label: t("admin.knowledgeGraph.manager.summary.relations.label"),
    value: graphData.value.links.length,
    hint: t("admin.knowledgeGraph.manager.summary.relations.hint"),
  },
  {
    label: t("admin.knowledgeGraph.manager.summary.hits.label"),
    value: searchResults.value.length,
    hint: t("admin.knowledgeGraph.manager.summary.hits.hint"),
  },
]);

const normalizePagedList = (payload) => {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.records)) return payload.records;
  return [];
};

const getResourceLabel = (resource) => {
  if (!resource)
    return t("admin.knowledgeGraph.manager.fallbacks.untitledResource");
  return (
    resource.fileName ||
    resource.title ||
    resource.name ||
    resource.url ||
    t("admin.knowledgeGraph.manager.fallbacks.resourceNumber", {
      id: resource.id,
    })
  );
};

const loadCourses = async () => {
  try {
    const { data } = await http.get("/api/courses", {
      params: { page: 1, size: 100 },
      silentHttpError: true,
    });
    courseList.value = normalizePagedList(data?.data);
    if (!selectedCourseId.value && courseList.value.length) {
      selectedCourseId.value = courseList.value[0].id;
    }
  } catch (error) {
    courseList.value = [];
    console.warn("[AdminKnowledgeGraph] courses load failed", error);
  }
};

const loadBindOptions = async () => {
  if (!selectedCourseId.value) {
    sectionOptions.value = [];
    resourceOptions.value = [];
    return;
  }
  try {
    const [sectionRes, resourceRes] = await Promise.allSettled([
      http.get("/sections", {
        params: { courseId: selectedCourseId.value },
        timeout: 10000,
        silentHttpError: true,
      }),
      http.get("/resources", {
        params: { courseId: selectedCourseId.value },
        timeout: 10000,
        silentHttpError: true,
      }),
    ]);
    sectionOptions.value =
      sectionRes.status === "fulfilled"
        ? normalizePagedList(sectionRes.value?.data?.data)
        : [];
    resourceOptions.value =
      resourceRes.status === "fulfilled"
        ? normalizePagedList(resourceRes.value?.data?.data)
        : [];
  } catch {
    sectionOptions.value = [];
    resourceOptions.value = [];
  }
};

const loadGraphData = async () => {
  if (!selectedCourseId.value) {
    graphData.value = { nodes: [], links: [] };
    return;
  }
  loading.value = true;
  try {
    const { data } = await http.get("/api/knowledge-graph/data", {
      params: { courseId: selectedCourseId.value },
      silentHttpError: true,
    });
    graphData.value = data.data || { nodes: [], links: [] };
  } catch {
    graphData.value = { nodes: [], links: [] };
  } finally {
    loading.value = false;
  }
};

const handleSearch = async () => {
  if (!searchQuery.value.trim() || !selectedCourseId.value) {
    searchResults.value = [];
    return;
  }
  try {
    const { data } = await http.get("/api/knowledge-graph/search", {
      params: {
        courseId: selectedCourseId.value,
        query: searchQuery.value,
        limit: 10,
      },
    });
    searchResults.value = data.data || [];
  } catch {
    searchResults.value = [];
    ElMessage.error(t("admin.knowledgeGraph.manager.messages.searchFailed"));
  }
};

const focusNode = (name) => {
  searchQuery.value = name;
  handleSearch();
};

const openExtractDialog = () => {
  extractContent.value = "";
  showExtractDialog.value = true;
};

const handleExtract = async () => {
  if (!extractContent.value.trim()) {
    ElMessage.warning(
      t("admin.knowledgeGraph.manager.messages.extractContentRequired"),
    );
    return;
  }
  extracting.value = true;
  try {
    const { data } = await http.post("/api/knowledge-graph/extract", {
      courseId: selectedCourseId.value,
      content: extractContent.value,
    });
    const result = normalizeKnowledgeGraphExtractionResult(data.data || {});
    extractedMeta.value = {
      mock: result.mock,
      message: result.message,
      extractionToken: result.extractionToken,
    };
    extractedEntities.value = result.entities;
    extractedRelations.value = result.relations;
    bindSectionId.value = null;
    bindResourceId.value = null;
    showExtractDialog.value = false;
    showPreviewDialog.value = true;
  } catch {
    ElMessage.error(t("admin.knowledgeGraph.manager.messages.extractFailed"));
  } finally {
    extracting.value = false;
  }
};

const removeEntity = (index) => {
  const [removed] = extractedEntities.value.splice(index, 1);
  if (!removed?.name) return;
  extractedRelations.value = extractedRelations.value.filter(
    (item) => item.source !== removed.name && item.target !== removed.name,
  );
};

const handleSave = async () => {
  if (
    !canSaveKnowledgeGraphExtraction({
      ...extractedMeta.value,
      entities: extractedEntities.value,
      relations: extractedRelations.value,
    })
  ) {
    ElMessage.warning(
      extractedMeta.value.message ||
        t("admin.knowledgeGraph.manager.messages.saveBlocked"),
    );
    return;
  }
  saving.value = true;
  try {
    await http.post(
      "/api/knowledge-graph/save",
      buildKnowledgeGraphSavePayload({
        courseId: selectedCourseId.value,
        entities: extractedEntities.value,
        relations: extractedRelations.value,
        mock: extractedMeta.value.mock,
        extractionToken: extractedMeta.value.extractionToken,
        sectionId: bindSectionId.value || null,
        resourceId: bindResourceId.value || null,
      }),
    );
    ElMessage.success(t("admin.knowledgeGraph.manager.messages.saveSuccess"));
    showPreviewDialog.value = false;
    await loadGraphData();
  } catch {
    ElMessage.error(t("admin.knowledgeGraph.manager.messages.saveFailed"));
  } finally {
    saving.value = false;
  }
};

watch(selectedCourseId, async () => {
  searchResults.value = [];
  await Promise.all([loadBindOptions(), loadGraphData()]);
});

onMounted(async () => {
  await loadCourses();
  if (selectedCourseId.value) {
    await Promise.all([loadBindOptions(), loadGraphData()]);
  }
});
</script>

<style scoped>
.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.summary-card,
.workspace-card,
.panel-card,
.preview-panel {
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: none;
  min-width: 0;
}

.summary-card {
  border-radius: var(--radius-card);
  padding: 20px;
}

.summary-label {
  display: block;
  font-size: 12px;
  color: var(--color-text-muted);
}

.summary-value {
  display: block;
  margin-top: 8px;
  font-family: var(--font-serif);
  font-variant-numeric: tabular-nums;
  font-size: 28px;
}

.summary-hint {
  margin: 8px 0 0;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.5;
}

.workspace-card {
  border-radius: var(--radius-card);
  padding: 20px;
  display: grid;
  gap: 16px;
}

.toolbar {
  display: grid;
  grid-template-columns: minmax(180px, 240px) minmax(0, 1fr) auto auto auto;
  gap: 12px;
  align-items: center;
  margin-bottom: 0;
}

.view-switch {
  display: inline-flex;
  padding: 4px;
  gap: 4px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-default);
  background: var(--surface-2);
}

.view-switch__btn {
  min-height: 36px;
  padding: 0 12px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
}

.view-switch__btn.is-active {
  background: var(--surface-1);
  color: var(--color-primary);
  font-weight: 600;
}

.admin-graph-canvas {
  height: 380px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  overflow: hidden;
  background: var(--surface-2);
}

.toolbar-select {
  width: 100%;
  min-width: 0;
}

.search-box {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  min-width: 0;
  width: 100%;
  padding: 0 12px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
}

.search-input {
  width: 100%;
  border: none;
  outline: 2px solid transparent;
  background: transparent;
}

.content-grid,
.preview-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.panel-card,
.preview-panel {
  border-radius: var(--radius-card);
  padding: 20px;
}

.panel-head,
.preview-head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
  margin-bottom: 12px;
}

.panel-kicker {
  display: inline-flex;
  font-size: 0.75rem;
  font-weight: 600;
  letter-spacing: 0.02em;
  text-transform: none;
  color: var(--text-tertiary);
}

.panel-head h3,
.preview-head h4 {
  margin: 4px 0 0;
}

.panel-meta {
  color: var(--color-text-muted);
  font-size: 13px;
}

.entity-list,
.result-list,
.preview-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.entity-item,
.result-item,
.preview-item {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
  padding: 12px 16px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
}

.entity-item p,
.result-item p,
.preview-item p,
.empty-state p {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--color-text-secondary);
}

.empty-state {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--color-text-secondary);
}

.bind-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 16px;
}

.primary-btn,
.ghost-btn,
.ghost-btn--sm {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 44px;
  min-width: 44px;
  padding: 0 16px;
  border-radius: var(--radius-md);
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
  transition:
    background var(--transition-fast),
    border-color var(--transition-fast),
    color var(--transition-fast);
}

.primary-btn {
  border: 1px solid var(--color-primary);
  background: var(--color-primary);
  color: var(--text-inverse);
}

.ghost-btn,
.ghost-btn--sm {
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--color-text);
}

.ghost-btn--sm {
  min-height: 36px;
  padding: 0 12px;
  border-radius: var(--radius-sm);
  font-size: 13px;
}

.primary-btn:hover:not(:disabled),
.ghost-btn:hover:not(:disabled),
.ghost-btn--sm:hover:not(:disabled) {
  transform: translateY(-1px);
}

.primary-btn:focus-visible,
.ghost-btn:focus-visible,
.ghost-btn--sm:focus-visible,
.row-action:focus-visible {
  outline: 3px solid rgba(var(--color-primary-rgb), 0.42);
  outline-offset: 3px;
}

.primary-btn:disabled,
.ghost-btn:disabled,
.ghost-btn--sm:disabled,
.row-action:disabled {
  cursor: not-allowed;
  opacity: 0.65;
}

.row-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  min-width: 44px;
  padding: 0 11px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: 12px;
  background: rgba(var(--color-primary-rgb), 0.07);
  color: var(--color-primary);
  font: inherit;
  font-size: 13px;
  font-weight: 700;
  cursor: pointer;
  white-space: normal;
  transition:
    background var(--transition-fast),
    border-color var(--transition-fast),
    transform var(--transition-fast);
}

.row-action:hover {
  background: rgba(var(--color-primary-rgb), 0.12);
  border-color: rgba(var(--color-primary-rgb), 0.22);
  transform: translateY(-1px);
}

.row-action--danger {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.16);
  background: rgba(var(--color-danger-rgb), 0.06);
}

@media (prefers-reduced-motion: reduce) {
  .primary-btn,
  .ghost-btn,
  .ghost-btn--sm,
  .row-action {
    transition: none;
    animation: none;
  }

  .primary-btn:hover:not(:disabled),
  .ghost-btn:hover:not(:disabled),
  .ghost-btn--sm:hover:not(:disabled),
  .row-action:hover {
    transform: none;
  }
}

@media (forced-colors: active) {
  .primary-btn,
  .ghost-btn,
  .ghost-btn--sm,
  .row-action {
    forced-color-adjust: auto;
    border: 2px solid ButtonText;
    background: ButtonFace;
    color: ButtonText;
  }

  .primary-btn:hover:not(:disabled),
  .ghost-btn:hover:not(:disabled),
  .ghost-btn--sm:hover:not(:disabled),
  .row-action:hover {
    border-color: Highlight;
    background: Canvas;
    color: CanvasText;
  }

  .primary-btn:focus-visible,
  .ghost-btn:focus-visible,
  .ghost-btn--sm:focus-visible,
  .row-action:focus-visible {
    outline: 3px solid Highlight;
  }

  .row-action--danger {
    border-color: Highlight;
    color: CanvasText;
  }
}

@media (max-width: 1100px) {
  .summary-grid,
  .content-grid,
  .preview-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .toolbar {
    grid-template-columns: minmax(0, 1fr);
  }

  .toolbar > * {
    min-width: 0;
  }
}

@media (max-width: 768px) {
  .summary-grid,
  .content-grid,
  .preview-grid,
  .bind-grid {
    grid-template-columns: 1fr;
  }

  .panel-head,
  .preview-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .entity-item,
  .result-item,
  .preview-item {
    align-items: stretch;
    flex-direction: column;
  }

  .ghost-btn,
  .ghost-btn--sm,
  .primary-btn {
    width: 100%;
  }
}
</style>
