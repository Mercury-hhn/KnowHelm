<template>
  <AdminPageShell
    compact
    :kicker="t('admin.rag.hero.kicker')"
    :title="t('admin.rag.hero.title')"
    :description="t('admin.rag.hero.description')"
    :badge="t('admin.rag.hero.badge')"
  >
    <template #actions>
      <button
        type="button"
        class="rag-command-button rag-command-button--primary"
        @click="activeTab = 'upload'"
      >
        <Upload :size="16" />
        <span>{{ t("admin.rag.tabs.upload") }}</span>
      </button>
      <button
        type="button"
        class="rag-command-button"
        @click="refreshRagViews"
      >
        <RefreshCw :size="16" />
        <span>{{ t("admin.rag.actions.refreshStatus") }}</span>
      </button>
    </template>
    <div class="admin-rag-page">
      <div class="status-grid">
        <div class="status-card">
          <span class="status-label">{{
            t("admin.rag.status.totalDocuments")
          }}</span>
          <span class="status-value">{{
            indexStatus.documents?.total || 0
          }}</span>
          <span class="status-hint">{{
            t("admin.rag.statusHints.documents")
          }}</span>
        </div>
        <div class="status-card">
          <span class="status-label">{{
            t("admin.rag.status.readyDocuments")
          }}</span>
          <span class="status-value">{{
            indexStatus.documents?.ready || 0
          }}</span>
          <span class="status-hint">{{
            t("admin.rag.statusHints.ready")
          }}</span>
        </div>
        <div class="status-card">
          <span class="status-label">{{
            t("admin.rag.status.totalChunks")
          }}</span>
          <span class="status-value">{{ indexStatus.chunks?.total || 0 }}</span>
          <span class="status-hint">{{
            t("admin.rag.statusHints.chunks")
          }}</span>
        </div>
        <div class="status-card compact">
          <span class="status-label">{{
            t("admin.rag.status.visibilityDistribution")
          }}</span>
          <div class="visibility-tags">
            <el-tag
              v-for="item in indexStatus.chunks?.byVisibility || []"
              :key="item.visibility"
              size="small"
            >
              {{ formatVisibilityLabel(item.visibility) }} {{ item.count }}
            </el-tag>
          </div>
          <span class="status-hint">{{
            t("admin.rag.statusHints.visibility")
          }}</span>
        </div>
      </div>

      <div class="rag-workspace">
        <div
          class="rag-mode-bar"
          role="tablist"
          :aria-label="t('admin.rag.hero.title')"
        >
          <button
            v-for="item in ragModes"
            :key="item.name"
            type="button"
            class="rag-mode"
            :class="{ 'is-active': activeTab === item.name }"
            role="tab"
            :aria-selected="activeTab === item.name"
            @click="activeTab = item.name"
          >
            <component :is="item.icon" :size="16" />
            <span>{{ item.label }}</span>
          </button>
        </div>

        <section
          v-show="activeTab === 'search'"
          class="tab-card rag-panel"
          role="tabpanel"
        >
          <p class="panel-lead">{{ t("admin.rag.tabGuides.search") }}</p>
          <el-form label-position="top" class="rag-search-form">
            <el-form-item :label="t('admin.rag.search.query')">
              <el-input
                v-model="searchQuery"
                :placeholder="t('admin.rag.search.queryPlaceholder')"
                @keyup.enter="handleSearch"
              />
            </el-form-item>
            <el-row :gutter="16">
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.search.courseId')">
                  <el-input
                    v-model.number="searchCourseId"
                    :placeholder="t('admin.rag.common.optional')"
                    type="number"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.search.classId')">
                  <el-input
                    v-model.number="searchClassId"
                    :placeholder="t('admin.rag.common.optional')"
                    type="number"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.search.topK')">
                  <el-input-number
                    v-model="searchLimit"
                    :aria-label="t('admin.rag.search.topK')"
                    class="compact-number"
                    :min="1"
                    :max="50"
                  />
                </el-form-item>
              </el-col>
            </el-row>
            <button
              type="button"
              class="rag-command-button rag-command-button--primary rag-search-submit"
              :disabled="searching"
              @click="handleSearch"
            >
              <Search :size="20" />
              <span>{{ t("admin.rag.actions.search") }}</span>
            </button>
          </el-form>

          <div v-if="searchResults.length" class="results-section">
            <h4>
              {{
                t("admin.rag.search.results", { count: searchResults.length })
              }}
            </h4>
            <div v-for="(r, i) in searchResults" :key="i" class="result-item">
              <div class="result-header">
                <span class="result-source">{{ r.source }}</span>
                <el-tag size="small">{{
                  t("admin.rag.search.distance", {
                    value: r.distance?.toFixed(4),
                  })
                }}</el-tag>
              </div>
              <p class="result-content">{{ r.content }}</p>
            </div>
          </div>
          <div v-else-if="hasSearched" class="empty-state">
            <Search :size="20" />
            <h3>{{ t("admin.rag.search.results", { count: 0 }) }}</h3>
            <p>{{ t("admin.rag.messages.searchValidation") }}</p>
          </div>
        </section>

        <section
          v-show="activeTab === 'documents'"
          class="tab-card rag-panel admin-table-shell"
          role="tabpanel"
        >
          <p class="panel-lead">{{ t("admin.rag.tabGuides.documents") }}</p>
          <div class="toolbar">
            <el-input
              v-model.number="docCourseId"
              class="filter-input"
              :placeholder="t('admin.rag.documents.filterCourse')"
            />
            <el-button type="primary" @click="loadDocuments">{{
              t("admin.rag.actions.refresh")
            }}</el-button>
            <button
              type="button"
              class="rag-command-button"
              @click="activeTab = 'upload'"
            >
              <Upload :size="16" />
              <span>{{ t("admin.rag.tabs.upload") }}</span>
            </button>
          </div>

          <el-table v-loading="loadingDocs" :data="documents" stripe>
            <el-table-column
              prop="id"
              :label="t('admin.rag.documents.columns.id')"
              width="80"
            />
            <el-table-column
              prop="fileName"
              :label="t('admin.rag.documents.columns.fileName')"
              min-width="220"
            />
            <el-table-column
              prop="courseId"
              :label="t('admin.rag.documents.columns.course')"
              width="100"
            />
            <el-table-column
              prop="chunkCount"
              :label="t('admin.rag.documents.columns.chunkCount')"
              width="100"
            />
            <el-table-column
              prop="status"
              :label="t('admin.rag.documents.columns.status')"
              width="210"
            >
              <template #default="{ row }">
                <AdminRagIndexCell :row="row" />
              </template>
            </el-table-column>
            <el-table-column
              :label="t('admin.rag.documents.columns.actions')"
              width="290"
              fixed="right"
            >
              <template #default="{ row }">
                <div class="document-actions">
                  <button
                    v-if="row.status === 'PARTIAL' || row.indexStatus === 'PARTIAL'"
                    type="button"
                    class="doc-action doc-action--primary"
                    @click="resumeIndexDoc(row)"
                  >
                    {{ t("admin.rag.actions.resumeIndex") }}
                  </button>
                  <button
                    type="button"
                    class="doc-action doc-action--primary"
                    @click="reindexDocument(row)"
                  >
                    {{ t("admin.rag.actions.reindex") }}
                  </button>
                  <button
                    type="button"
                    class="doc-action doc-action--danger"
                    @click="removeDocument(row)"
                  >
                    {{ t("admin.rag.actions.delete") }}
                  </button>
                </div>
              </template>
            </el-table-column>
          </el-table>
          <div
            v-if="!loadingDocs && documents.length === 0"
            class="empty-state"
          >
            <Upload :size="20" />
            <h3>{{ t("admin.rag.tabs.documents") }}</h3>
            <p>{{ t("admin.rag.upload.hint") }}</p>
          </div>
        </section>

        <section
          v-show="activeTab === 'upload'"
          class="tab-card rag-panel"
          role="tabpanel"
        >
          <p class="panel-lead">{{ t("admin.rag.tabGuides.upload") }}</p>
          <el-upload
            ref="uploadRef"
            :auto-upload="false"
            :show-file-list="true"
            :limit="1"
            accept=".pdf,.doc,.docx,.ppt,.pptx,.txt,.md,.srt,.vtt"
            :on-change="handleFileChange"
            drag
          >
            <Upload :size="20" />
            <div class="upload-text">{{ t("admin.rag.upload.dropzone") }}</div>
            <div class="upload-hint">{{ t("admin.rag.upload.hint") }}</div>
          </el-upload>

          <el-form label-position="top" class="upload-scope-form">
            <el-row :gutter="16">
              <el-col :span="12">
                <el-form-item
                  v-if="uploadVisibility === 'course'"
                  :label="t('admin.rag.upload.courseId')"
                >
                  <el-input
                    v-model.number="uploadCourseId"
                    :placeholder="t('admin.rag.upload.coursePlaceholder')"
                  />
                </el-form-item>
                <el-form-item
                  v-else-if="uploadVisibility === 'class'"
                  :label="t('admin.rag.upload.classId')"
                >
                  <el-input
                    v-model.number="uploadClassId"
                    :placeholder="t('admin.rag.upload.classPlaceholder')"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item :label="t('admin.rag.upload.visibility')">
                  <el-select
                    v-model="uploadVisibility"
                    :placeholder="t('admin.rag.upload.visibility')"
                    class="scope-select"
                  >
                    <el-option
                      :label="t('admin.rag.visibility.course')"
                      value="course"
                    />
                    <el-option
                      :label="t('admin.rag.visibility.class')"
                      value="class"
                    />
                    <el-option
                      :label="t('admin.rag.visibility.private')"
                      value="private"
                    />
                  </el-select>
                </el-form-item>
              </el-col>
            </el-row>
            <el-button
              type="primary"
              :loading="uploading"
              :disabled="!selectedFile"
              @click="handleUpload"
            >
              <Upload :size="20" />
              {{ t("admin.rag.actions.uploadVectorize") }}
            </el-button>
          </el-form>
        </section>

        <section
          v-show="activeTab === 'ingest'"
          class="tab-card rag-panel"
          role="tabpanel"
        >
          <p class="panel-lead">{{ t("admin.rag.tabGuides.ingest") }}</p>
          <el-form label-position="top">
            <el-row :gutter="16">
              <el-col :span="12">
                <el-form-item :label="t('admin.rag.ingest.source')">
                  <el-input
                    v-model="ingestSource"
                    :placeholder="t('admin.rag.ingest.sourcePlaceholder')"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item :label="t('admin.rag.ingest.visibility')">
                  <el-select
                    v-model="ingestVisibility"
                    :placeholder="t('admin.rag.ingest.visibility')"
                    class="scope-select"
                  >
                    <el-option
                      :label="t('admin.rag.visibility.course')"
                      value="course"
                    />
                    <el-option
                      :label="t('admin.rag.visibility.class')"
                      value="class"
                    />
                    <el-option
                      :label="t('admin.rag.visibility.private')"
                      value="private"
                    />
                  </el-select>
                </el-form-item>
              </el-col>
            </el-row>
            <el-row :gutter="16">
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.ingest.ownerId')">
                  <el-input
                    v-model.number="ingestOwnerId"
                    type="number"
                    :placeholder="t('admin.rag.common.optional')"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.ingest.courseId')">
                  <el-input
                    v-model.number="ingestCourseId"
                    type="number"
                    :placeholder="t('admin.rag.common.optional')"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.ingest.classId')">
                  <el-input
                    v-model.number="ingestClassId"
                    type="number"
                    :placeholder="t('admin.rag.common.optional')"
                  />
                </el-form-item>
              </el-col>
            </el-row>
            <el-form-item :label="t('admin.rag.ingest.rawText')">
              <el-input
                v-model="rawText"
                :placeholder="t('admin.rag.ingest.rawText')"
                type="textarea"
                :rows="5"
                maxlength="4000"
                show-word-limit
              />
            </el-form-item>
            <el-form-item :label="t('admin.rag.ingest.chunkText')">
              <el-input
                v-model="chunkInput"
                :placeholder="t('admin.rag.ingest.chunkText')"
                type="textarea"
                :rows="5"
                maxlength="4000"
                show-word-limit
              />
            </el-form-item>
            <div class="action-row">
              <el-button
                type="primary"
                :loading="ingestingRaw"
                @click="handleRawIngest"
                >{{ t("admin.rag.actions.ingestRaw") }}</el-button
              >
              <el-button
                :loading="ingestingChunks"
                @click="handleChunkIngest"
                >{{ t("admin.rag.actions.ingestChunks") }}</el-button
              >
            </div>
          </el-form>
        </section>

        <section
          v-show="activeTab === 'purge'"
          class="tab-card rag-panel"
          role="tabpanel"
        >
          <p class="panel-lead">{{ t("admin.rag.tabGuides.purge") }}</p>
          <el-alert
            type="warning"
            :title="t('admin.rag.purge.warningTitle')"
            :description="t('admin.rag.purge.warningDescription')"
            show-icon
            :closable="false"
            class="purge-warning"
          />

          <el-form label-position="top">
            <el-row :gutter="16">
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.purge.source')">
                  <el-input
                    v-model="purgeSource"
                    :placeholder="t('admin.rag.purge.sourcePlaceholder')"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.purge.courseId')">
                  <el-input
                    v-model.number="purgeCourseId"
                    :placeholder="t('admin.rag.common.optional')"
                  />
                </el-form-item>
              </el-col>
              <el-col :span="8">
                <el-form-item :label="t('admin.rag.purge.ownerId')">
                  <el-input
                    v-model.number="purgeOwnerId"
                    :placeholder="t('admin.rag.common.optional')"
                  />
                </el-form-item>
              </el-col>
            </el-row>
            <div class="action-row">
              <el-button type="danger" :loading="purging" @click="handlePurge">
                <Trash2 :size="20" />
                {{ t("admin.rag.actions.purge") }}
              </el-button>
              <el-button
                type="primary"
                plain
                :loading="rebuilding"
                @click="handleRebuild"
              >
                <RefreshCw :size="20" />
                {{ t("admin.rag.actions.rebuild") }}
              </el-button>
            </div>
          </el-form>

          <div v-if="purgeResult !== null" class="result-banner">
            <el-tag type="info">{{
              t("admin.rag.results.purged", { count: purgeResult })
            }}</el-tag>
          </div>
          <div v-if="rebuildResult" class="result-banner">
            <el-tag type="success">{{
              t("admin.rag.results.rebuildSuccess", {
                succeeded: rebuildResult.succeeded,
                total: rebuildResult.total,
              })
            }}</el-tag>
            <el-tag v-if="rebuildResult.failed" type="danger">{{
              t("admin.rag.results.rebuildFailed", {
                failed: rebuildResult.failed,
              })
            }}</el-tag>
          </div>
        </section>
      </div>
    </div>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import AdminRagIndexCell from "../components/AdminRagIndexCell.vue";
import http from "@/api/http";
import { ElMessage, ElMessageBox } from "element-plus";
import { RefreshCw, Search, Upload, Trash2 } from "lucide-vue-next";

const { t, locale } = useI18n();
const formatVisibilityLabel = (value) => {
  const key = String(value || "").trim().toLowerCase();
  const known = {
    public: "admin.rag.visibility.public",
    course: "admin.rag.visibility.course",
    class: "admin.rag.visibility.class",
    private: "admin.rag.visibility.private",
  };
  return known[key] ? t(known[key]) : value;
};

const activeTab = ref("documents");
const ragModes = computed(() => [
  { name: "documents", label: t("admin.rag.tabs.documents"), icon: RefreshCw },
  { name: "search", label: t("admin.rag.tabs.search"), icon: Search },
  { name: "upload", label: t("admin.rag.tabs.upload"), icon: Upload },
  { name: "ingest", label: t("admin.rag.tabs.ingest"), icon: Upload },
  { name: "purge", label: t("admin.rag.tabs.purge"), icon: Trash2 },
]);
const uploadRef = ref(null);
const indexStatus = ref({
  chunks: { total: 0, byVisibility: [] },
  documents: { total: 0, ready: 0 },
});
const statusCourseId = ref(null);
const statusOwnerId = ref(null);

const searchQuery = ref("");
const searchCourseId = ref(null);
const searchClassId = ref(null);
const searchLimit = ref(10);
const searching = ref(false);
const searchResults = ref([]);
const hasSearched = ref(false);

const docCourseId = ref(null);
const loadingDocs = ref(false);
const documents = ref([]);

const selectedFile = ref(null);
const uploadCourseId = ref(null);
const uploadClassId = ref(null);
const uploadVisibility = ref("course");
const uploading = ref(false);

const ingestSource = ref("admin-manual");
const ingestVisibility = ref("course");
const ingestOwnerId = ref(null);
const ingestCourseId = ref(null);
const ingestClassId = ref(null);
const rawText = ref("");
const chunkInput = ref("");
const ingestingRaw = ref(false);
const ingestingChunks = ref(false);

const purgeSource = ref("");
const purgeCourseId = ref(null);
const purgeOwnerId = ref(null);
const purging = ref(false);
const rebuilding = ref(false);
const purgeResult = ref(null);
const rebuildResult = ref(null);

const buildScopePayload = () => ({
  source: ingestSource.value?.trim() || "admin-manual",
  ownerId: ingestOwnerId.value || null,
  courseId: ingestCourseId.value || null,
  classId: ingestClassId.value || null,
  visibility: ingestVisibility.value,
});

const loadStatus = async () => {
  try {
    const params = {};
    if (statusCourseId.value) params.courseId = statusCourseId.value;
    if (statusOwnerId.value) params.ownerId = statusOwnerId.value;
    const { data } = await http.get("/rag/status", {
      params,
      silentHttpError: true,
    });
    indexStatus.value = data.data || indexStatus.value;
  } catch (e) {
    console.warn("[AdminRag] status load failed", e);
  }
};

const handleSearch = async () => {
  if (!searchQuery.value.trim()) {
    ElMessage.warning(t("admin.rag.messages.searchValidation"));
    return;
  }
  searching.value = true;
  hasSearched.value = true;
  try {
    const params = { query: searchQuery.value, limit: searchLimit.value };
    if (searchCourseId.value) params.courseId = searchCourseId.value;
    if (searchClassId.value) params.classId = searchClassId.value;

    const { data } = await http.get("/rag/search", { params });
    searchResults.value = data.data || [];
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.searchFailed"),
    );
  } finally {
    searching.value = false;
  }
};

const loadDocuments = async () => {
  loadingDocs.value = true;
  try {
    const params = {};
    if (docCourseId.value) params.courseId = docCourseId.value;
    const { data } = await http.get("/rag/documents", {
      params,
      silentHttpError: true,
    });
    documents.value = data.data || [];
  } catch (e) {
    documents.value = [];
    console.warn("[AdminRag] documents load failed", e);
  } finally {
    loadingDocs.value = false;
  }
};

const handleFileChange = (file) => {
  selectedFile.value = file.raw;
};

const refreshRagViews = async () => {
  await Promise.all([loadDocuments(), loadStatus()]);
};

const handleUpload = async () => {
  if (!selectedFile.value) return;
  if (uploadVisibility.value === "course" && !uploadCourseId.value) {
    ElMessage.warning(t("admin.rag.messages.courseVisibilityValidation"));
    return;
  }
  if (uploadVisibility.value === "class" && !uploadClassId.value) {
    ElMessage.warning(t("admin.rag.messages.classVisibilityValidation"));
    return;
  }
  uploading.value = true;
  try {
    const formData = new FormData();
    formData.append("file", selectedFile.value);
    if (uploadCourseId.value) formData.append("courseId", uploadCourseId.value);
    if (uploadClassId.value) formData.append("classId", uploadClassId.value);
    formData.append("visibility", uploadVisibility.value);

    const { data } = await http.post("/rag/doc/upload", formData, {
      headers: { "Content-Type": "multipart/form-data" },
    });
    ElMessage.success(
      t("admin.rag.messages.uploadSuccess", {
        count: data.data?.chunkCount || 0,
      }),
    );
    selectedFile.value = null;
    uploadRef.value?.clearFiles?.();
    await refreshRagViews();
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.uploadFailed"),
    );
  } finally {
    uploading.value = false;
  }
};

const handleRawIngest = async () => {
  if (!rawText.value.trim()) {
    ElMessage.warning(t("admin.rag.messages.rawValidation"));
    return;
  }
  ingestingRaw.value = true;
  try {
    const { data } = await http.post("/rag/ingest/raw", {
      ...buildScopePayload(),
      rawText: rawText.value.trim(),
    });
    ElMessage.success(
      t("admin.rag.messages.ingestSuccess", { count: data.data?.count || 0 }),
    );
    rawText.value = "";
    await refreshRagViews();
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.rawFailed"),
    );
  } finally {
    ingestingRaw.value = false;
  }
};

const handleChunkIngest = async () => {
  const contents = chunkInput.value
    .split(/\r?\n/)
    .map((item) => item.trim())
    .filter(Boolean);
  if (!contents.length) {
    ElMessage.warning(t("admin.rag.messages.chunkValidation"));
    return;
  }
  ingestingChunks.value = true;
  try {
    const { data } = await http.post("/rag/ingest", {
      ...buildScopePayload(),
      contents,
    });
    ElMessage.success(
      t("admin.rag.messages.ingestSuccess", { count: data.data?.count || 0 }),
    );
    chunkInput.value = "";
    await refreshRagViews();
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.chunkFailed"),
    );
  } finally {
    ingestingChunks.value = false;
  }
};

const reindexDocument = async (row) => {
  try {
    await http.post(`/rag/doc/${row.id}/reindex`);
    ElMessage.success(t("admin.rag.messages.reindexSuccess"));
    await refreshRagViews();
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.reindexFailed"),
    );
  }
};

const resumeIndexDoc = async (row) => {
  try {
    await http.post(`/rag/documents/${row.id}/resume-index`);
    ElMessage.success(t("admin.rag.messages.resumeSuccess"));
    await refreshRagViews();
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.resumeFailed"),
    );
  }
};

const removeDocument = async (row) => {
  try {
    await ElMessageBox.confirm(
      t("admin.rag.messages.deleteConfirm", { name: row.fileName }),
      t("admin.rag.actions.delete"),
      {
        confirmButtonText: t("admin.rag.actions.delete"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
        autofocus: false,
      },
    );
  } catch {
    return;
  }
  try {
    await http.delete(`/rag/doc/${row.id}`);
    ElMessage.success(t("admin.rag.messages.deleteSuccess"));
    await refreshRagViews();
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.deleteFailed"),
    );
  }
};

const handlePurge = async () => {
  const confirmed = await ElMessageBox.confirm(
    locale.value === "zh-CN"
      ? "确认清理当前条件匹配的知识切片？此操作会影响检索结果，且不可撤销。"
      : "Purge knowledge chunks matching the current filters? This affects retrieval results and cannot be undone.",
    t("admin.rag.purge.warningTitle"),
    {
      confirmButtonText: t("admin.rag.actions.purge"),
      cancelButtonText: t("common.cancel"),
      type: "warning",
      autofocus: false,
    },
  ).catch(() => false);
  if (!confirmed) {
    return;
  }
  purging.value = true;
  try {
    const { data } = await http.post("/rag/purge", {
      source: purgeSource.value || null,
      courseId: purgeCourseId.value || null,
      ownerId: purgeOwnerId.value || null,
    });
    purgeResult.value = data.data?.deleted || 0;
    ElMessage.success(
      t("admin.rag.results.purged", { count: purgeResult.value }),
    );
    await refreshRagViews();
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.purgeFailed"),
    );
  } finally {
    purging.value = false;
  }
};

const handleRebuild = async () => {
  if (!purgeCourseId.value && !purgeOwnerId.value) {
    ElMessage.warning(t("admin.rag.messages.rebuildValidation"));
    return;
  }
  const confirmed = await ElMessageBox.confirm(
    locale.value === "zh-CN"
      ? "确认按当前课程或所有者范围批量重建索引？重建期间检索结果可能暂时不稳定。"
      : "Rebuild indexes for the current course or owner scope? Retrieval results may be temporarily unstable.",
    t("common.confirm.title"),
    {
      confirmButtonText: t("admin.rag.actions.rebuild"),
      cancelButtonText: t("common.cancel"),
      type: "warning",
      autofocus: false,
    },
  ).catch(() => false);
  if (!confirmed) {
    return;
  }
  rebuilding.value = true;
  try {
    const { data } = await http.post("/rag/rebuild", {
      courseId: purgeCourseId.value || null,
      ownerId: purgeOwnerId.value || null,
    });
    rebuildResult.value = data.data || null;
    ElMessage.success(t("admin.rag.messages.rebuildSuccess"));
    await refreshRagViews();
  } catch (e) {
    ElMessage.error(
      e?.response?.data?.msg || t("admin.rag.messages.rebuildFailed"),
    );
  } finally {
    rebuilding.value = false;
  }
};

onMounted(() => {
  loadStatus();
  loadDocuments();
});
</script>

<style scoped>
.admin-rag-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-width: 1180px;
}

.status-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 0;
}

.status-card {
  background: var(--surface-1);
  border-radius: var(--radius-lg);
  padding: 16px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  box-shadow: var(--shadow-sm);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.status-card.compact {
  justify-content: space-between;
}

.status-value {
  font-size: 22px;
  line-height: 1.05;
  font-weight: 700;
  color: var(--color-text-primary);
}

.status-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-text-secondary, #64748b);
}

.status-hint {
  font-size: 12px;
  line-height: 1.45;
  color: var(--text-tertiary, #64748b);
}

.panel-lead {
  margin: 0 0 16px;
  padding: 12px 16px;
  border-radius: var(--radius-sm);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.5;
}

.toolbar {
  margin-bottom: 16px;
}

.visibility-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.scope-controls,
.toolbar,
.action-row {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}

.rag-scope-panel {
  display: flex;
  flex-direction: row;
  justify-content: space-between;
  gap: 16px;
  align-items: center;
  padding: 12px 16px;
  margin-bottom: 0;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-lg);
  background: var(--surface-1);
  box-shadow: var(--shadow-sm);
}

.scope-copy {
  display: grid;
  gap: 4px;
}

.scope-copy span {
  color: var(--color-accent-dark);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.scope-copy strong {
  color: var(--color-text-primary);
  font-size: 15px;
}

.rag-command-button,
.doc-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 44px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  border-radius: var(--radius-md);
  background: var(--surface-1);
  color: var(--color-text);
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition:
    background var(--transition-fast),
    border-color var(--transition-fast),
    box-shadow var(--transition-fast),
    transform var(--transition-fast);
}

.rag-command-button {
  padding: 0 16px;
}

.rag-command-button--primary {
  color: var(--text-inverse);
  border-color: transparent;
  background: var(--color-primary);
  box-shadow: 0 10px 18px rgba(var(--color-primary-rgb), 0.16);
}

.rag-command-button:disabled {
  cursor: not-allowed;
  opacity: 0.7;
  transform: none;
  box-shadow: none;
}

.rag-command-button:hover,
.doc-action:hover {
  transform: translateY(-1px);
  box-shadow: 0 10px 18px rgba(15, 23, 34, 0.06);
}

.rag-command-button:disabled:hover {
  transform: none;
  box-shadow: none;
}

.filter-input {
  width: 170px;
}

.rag-workspace {
  display: grid;
  gap: 12px;
}

.rag-mode-bar {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
  width: fit-content;
  padding: 4px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-lg);
  background: var(--surface-2);
  box-shadow: var(--shadow-xs);
}

.rag-mode {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 40px;
  padding: 0 14px;
  border: 0;
  border-radius: 999px;
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  transition:
    background var(--transition-fast),
    color var(--transition-fast),
    box-shadow var(--transition-fast),
    transform var(--transition-fast);
}

.rag-mode:hover {
  background: var(--surface-1);
  color: var(--color-primary-dark);
}

.rag-mode:focus-visible {
  outline: 3px solid rgba(var(--color-primary-rgb), 0.16);
  outline-offset: 3px;
}

.rag-mode.is-active {
  background: var(--color-primary);
  color: var(--text-inverse);
  box-shadow: 0 8px 16px rgba(var(--color-primary-rgb), 0.14);
}

.tab-card {
  background: var(--surface-1);
  border-radius: var(--radius-lg);
  padding: 16px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  box-shadow: var(--shadow-sm);
  overflow-x: auto;
}

.tab-card :deep(.el-form-item) {
  margin-bottom: 12px;
}

.rag-search-form :deep(.el-button) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-width: 96px;
  min-height: 38px;
  border-radius: var(--radius-base);
}

.rag-search-form :deep(.el-button span) {
  display: inline-flex;
  align-items: center;
  white-space: nowrap;
}

.rag-search-submit {
  width: auto !important;
  min-width: 112px !important;
  padding: 0 18px !important;
  white-space: nowrap !important;
}

.rag-search-submit span {
  display: inline-flex !important;
  flex-direction: row !important;
  align-items: center !important;
  justify-content: center !important;
  white-space: nowrap !important;
  width: auto !important;
}

.tab-card :deep(.el-input__wrapper),
.tab-card :deep(.el-select__wrapper),
.tab-card :deep(.el-input-number .el-input__wrapper),
.rag-scope-panel :deep(.el-input__wrapper) {
  min-height: 44px;
  border-radius: var(--radius-base);
  background: var(--surface-1);
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.12) inset;
}

.tab-card :deep(.el-input__wrapper.is-focus),
.tab-card :deep(.el-select__wrapper.is-focused),
.rag-scope-panel :deep(.el-input__wrapper.is-focus) {
  box-shadow:
    0 0 0 1px rgba(var(--color-primary-rgb), 0.3) inset,
    0 0 0 3px rgba(var(--color-primary-rgb), 0.08);
}

.compact-number {
  width: min(100%, 180px);
}

.results-section {
  margin-top: 12px;
}

.results-section h4 {
  margin: 0 0 16px;
  font-size: 16px;
}

.result-item {
  background: var(--color-bg-alt, #f8fafc);
  border-radius: 12px;
  padding: 12px;
  margin-bottom: 8px;
}

.result-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.document-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.doc-action {
  min-height: 36px;
  padding: 0 12px;
  border-radius: var(--radius-sm);
  white-space: nowrap;
  flex-shrink: 0;
}

.doc-action--primary {
  color: var(--color-primary);
  background: rgba(var(--color-primary-rgb), 0.07);
}

.doc-action--danger {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.16);
  background: rgba(var(--color-danger-rgb), 0.06);
}

.result-source {
  font-weight: 600;
  color: var(--color-primary);
}

.result-content {
  margin: 0;
  font-size: 14px;
  color: var(--color-text-secondary);
  line-height: 1.6;
}

.upload-text {
  margin-top: 12px;
  font-size: 14px;
  color: var(--color-text-primary);
}

.upload-hint {
  font-size: 12px;
  color: var(--color-text-muted);
}

.upload-scope-form {
  margin-top: 20px;
}

.scope-select {
  width: 100%;
}

.purge-warning {
  margin-bottom: 20px;
}

.result-banner {
  margin-top: 16px;
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  margin-top: 12px;
  padding: 16px;
  border: 1px dashed rgba(var(--color-primary-rgb), 0.18);
  border-radius: var(--radius-base);
  background: var(--surface-2);
  color: var(--color-text-secondary);
}

.empty-state h3,
.empty-state p {
  margin: 0;
}

[data-theme="dark"] .status-card,
[data-theme="dark"] .tab-card {
  background: var(--color-bg-surface, #1e293b);
}

[data-theme="dark"] .result-item {
  background: var(--color-bg-muted, #334155);
}

@media (max-width: 1024px) {
  .status-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .admin-rag-page {
    padding: 16px;
  }

  .status-grid {
    grid-template-columns: 1fr;
  }

  .rag-scope-panel,
  .scope-controls,
  .toolbar,
  .action-row {
    flex-direction: column;
    align-items: stretch;
  }

  .filter-input,
  .compact-number {
    width: 100%;
  }

  .tab-card {
    padding: 16px;
  }
}

@media (forced-colors: active) {
  .status-card,
  .rag-scope-panel,
  .rag-mode-bar,
  .rag-mode,
  .tab-card,
  .rag-command-button,
  .doc-action,
  .result-item,
  .empty-state {
    forced-color-adjust: auto;
    border-color: CanvasText !important;
    background: Canvas !important;
    color: CanvasText !important;
  }
}
</style>
