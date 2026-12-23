<template>
  <AdminPageShell
    compact
    :kicker="t('admin.audit.hero.kicker')"
    :title="t('admin.audit.hero.title')"
    :description="t('admin.audit.hero.description')"
    :badge="t('admin.audit.hero.badge')"
  >
    <div class="admin-audit-page">
      <div class="stats-grid">
        <div class="stat-card">
          <span class="stat-value">{{ systemStats.totalUsers || 0 }}</span>
          <span class="stat-label">{{
            t("admin.audit.stats.totalUsers")
          }}</span>
        </div>
        <div class="stat-card">
          <span class="stat-value">{{ systemStats.totalCourses || 0 }}</span>
          <span class="stat-label">{{
            t("admin.audit.stats.totalCourses")
          }}</span>
        </div>
        <div class="stat-card">
          <span class="stat-value">{{ systemStats.totalDocuments || 0 }}</span>
          <span class="stat-label">{{
            t("admin.audit.stats.totalDocuments")
          }}</span>
        </div>
        <div class="stat-card warn">
          <span class="stat-value">{{ systemStats.pendingPodcasts || 0 }}</span>
          <span class="stat-label">{{
            t("admin.audit.stats.pendingPodcasts")
          }}</span>
        </div>
      </div>

      <div
        v-if="hasLoadError"
        class="audit-state audit-state--error"
        role="alert"
      >
        <strong>{{ t("admin.audit.messages.loadFailed") }}</strong>
        <span>{{ t("admin.audit.messages.loadFailedHint") }}</span>
        <button type="button" class="state-retry" @click="retryFailedLoads">
          {{ t("admin.audit.actions.retry") }}
        </button>
      </div>

      <div class="audit-workspace">
        <div
          class="audit-mode-bar"
          role="tablist"
          :aria-label="t('admin.audit.hero.title')"
        >
          <button
            v-for="mode in auditModes"
            :key="mode.name"
            type="button"
            class="audit-mode"
            :class="{ 'is-active': activeTab === mode.name }"
            role="tab"
            :aria-selected="activeTab === mode.name"
            @click="activeTab = mode.name"
          >
            <component :is="mode.icon" :size="18" stroke-width="2.2" />
            <span>{{ mode.label }}</span>
          </button>
        </div>

        <section
          v-show="activeTab === 'activities'"
          class="audit-panel"
          role="tabpanel"
        >
          <div class="page-actions">
            <el-select
              v-model="typeFilter"
              class="audit-filter-select audit-filter-select--compact admin-filter-control"
              :placeholder="t('admin.audit.filters.activityType')"
              clearable
              @change="handleActivityFilterChange"
            >
              <el-option
                v-for="type in KNOWN_ADMIN_ACTIVITY_TYPES"
                :key="type"
                :label="getAdminActivityTypeLabel(type)"
                :value="type"
              />
            </el-select>
            <el-date-picker
              v-model="dateRange"
              type="daterange"
              class="audit-date-range admin-filter-control"
              :start-placeholder="t('admin.audit.filters.startDate')"
              :end-placeholder="t('admin.audit.filters.endDate')"
              value-format="YYYY-MM-DD"
              @change="handleActivityFilterChange"
            />
          </div>

          <div class="table-card admin-table-shell">
            <div v-if="logsLoadError" class="audit-inline-error" role="alert">
              <span>{{ t("admin.audit.messages.logFailed") }}</span>
              <button type="button" class="state-retry" @click="loadLogs">
                {{ t("admin.audit.actions.retry") }}
              </button>
            </div>
            <el-table
              v-loading="loading"
              class="audit-table"
              :data="logs"
              size="small"
              stripe
              :empty-text="t('admin.audit.states.emptyActivities')"
            >
              <el-table-column
                :label="t('admin.audit.columns.type')"
                width="160"
              >
                <template #default="{ row }">
                  <el-tag
                    :type="getAdminActivityTagType(row.activityType)"
                    size="small"
                    >{{ getAdminActivityTypeLabel(row.activityType) }}</el-tag
                  >
                </template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.user')"
                width="140"
              >
                <template #default="{ row }">{{
                  row.userName ||
                  (row.userId
                    ? t("admin.audit.fallbacks.user", { id: row.userId })
                    : t("admin.audit.fallbacks.system"))
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.class')"
                width="160"
              >
                <template #default="{ row }">{{
                  row.className ||
                  (row.classId
                    ? t("admin.audit.fallbacks.class", { id: row.classId })
                    : "-")
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.course')"
                width="180"
              >
                <template #default="{ row }">{{
                  row.courseTitle ||
                  (row.courseId
                    ? t("admin.audit.fallbacks.course", { id: row.courseId })
                    : "-")
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.title')"
                min-width="200"
              >
                <template #default="{ row }">{{
                  getAdminActivityHeadline(row)
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.summary')"
                min-width="240"
              >
                <template #default="{ row }">{{
                  getAdminActivitySummary(row) || "-"
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.time')"
                width="180"
              >
                <template #default="{ row }">{{
                  formatDate(row.occurredAt)
                }}</template>
              </el-table-column>
            </el-table>

            <div v-if="total > 0" class="pagination-wrapper">
              <el-pagination
                v-model:current-page="currentPage"
                :total="total"
                background
                layout="total, prev, pager, next"
                @current-change="loadLogs"
              />
            </div>
          </div>
        </section>

        <section
          v-show="activeTab === 'podcasts'"
          class="audit-panel"
          role="tabpanel"
        >
          <div class="page-actions">
            <el-select
              v-model="podcastStatus"
              class="audit-filter-select admin-filter-control"
              :placeholder="t('admin.audit.filters.podcastStatus')"
              clearable
              @change="loadPodcasts"
            >
              <el-option
                :label="t('admin.audit.podcastStatus.pending')"
                value="pending"
              />
              <el-option
                :label="t('admin.audit.podcastStatus.processing')"
                value="processing"
              />
              <el-option
                :label="t('admin.audit.podcastStatus.completed')"
                value="completed"
              />
              <el-option
                :label="t('admin.audit.podcastStatus.scriptOnly')"
                value="script_only"
              />
              <el-option
                :label="t('admin.audit.podcastStatus.approved')"
                value="approved"
              />
              <el-option
                :label="t('admin.audit.podcastStatus.rejected')"
                value="rejected"
              />
            </el-select>
            <el-button type="primary" @click="loadPodcasts">{{
              t("admin.audit.actions.refresh")
            }}</el-button>
          </div>

          <div class="table-card admin-table-shell">
            <div
              v-if="podcastsLoadError"
              class="audit-inline-error"
              role="alert"
            >
              <span>{{ t("admin.audit.messages.podcastListFailed") }}</span>
              <button type="button" class="state-retry" @click="loadPodcasts">
                {{ t("admin.audit.actions.retry") }}
              </button>
            </div>
            <el-table
              v-loading="podcastsLoading"
              class="audit-table"
              :data="podcasts"
              size="small"
              stripe
              :empty-text="t('admin.audit.states.emptyPodcasts')"
            >
              <el-table-column
                prop="title"
                :label="t('admin.audit.columns.title')"
                min-width="220"
              />
              <el-table-column
                prop="userName"
                :label="t('admin.audit.columns.submitter')"
                width="160"
              />
              <el-table-column
                :label="t('admin.audit.columns.courseSection')"
                width="160"
              >
                <template #default="{ row }"
                  >{{ row.courseId || "-" }} /
                  {{ row.sectionId || "-" }}</template
                >
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.status')"
                width="120"
              >
                <template #default="{ row }">
                  <el-tag
                    size="small"
                    :type="getPodcastStatusType(row.status)"
                    >{{ getPodcastStatusLabel(row.status) }}</el-tag
                  >
                </template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.duration')"
                width="100"
              >
                <template #default="{ row }">{{
                  formatDuration(row.durationSeconds)
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.createdAt')"
                width="180"
              >
                <template #default="{ row }">{{
                  formatDate(row.createdAt)
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.actions')"
                width="180"
                fixed="right"
              >
                <template #default="{ row }">
                  <div class="row-actions">
                    <button
                      type="button"
                      class="row-action row-action--success"
                      @click="openReviewDialog(row, 'approved')"
                    >
                      {{ t("admin.audit.actions.approve") }}
                    </button>
                    <button
                      type="button"
                      class="row-action row-action--danger"
                      @click="openReviewDialog(row, 'rejected')"
                    >
                      {{ t("admin.audit.actions.reject") }}
                    </button>
                  </div>
                </template>
              </el-table-column>
            </el-table>
          </div>

          <div class="table-card secondary-card admin-table-shell">
            <div class="sub-title">
              {{ t("admin.audit.sections.podcastLibrary") }}
            </div>
            <div
              v-if="adminPodcastsLoadError"
              class="audit-inline-error"
              role="alert"
            >
              <span>{{ t("admin.audit.messages.podcastLibraryFailed") }}</span>
              <button type="button" class="state-retry" @click="loadPodcasts">
                {{ t("admin.audit.actions.retry") }}
              </button>
            </div>
            <el-table
              v-loading="adminPodcastsLoading"
              class="audit-table"
              :data="adminPodcasts"
              size="small"
              stripe
              :empty-text="t('admin.audit.states.emptyPodcastLibrary')"
            >
              <el-table-column
                prop="title"
                :label="t('admin.audit.columns.title')"
                min-width="220"
              />
              <el-table-column
                :label="t('admin.audit.columns.status')"
                width="120"
              >
                <template #default="{ row }">{{
                  getPodcastStatusLabel(row.status)
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.duration')"
                width="100"
              >
                <template #default="{ row }">{{
                  formatDuration(row.durationSeconds || row.duration_seconds)
                }}</template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.createdAt')"
                width="180"
              >
                <template #default="{ row }">{{
                  formatDate(row.createdAt || row.created_at)
                }}</template>
              </el-table-column>
            </el-table>
          </div>
        </section>

        <section
          v-show="activeTab === 'documents'"
          class="audit-panel"
          role="tabpanel"
        >
          <div class="page-actions">
            <el-select
              v-model="documentStatus"
              class="audit-filter-select admin-filter-control"
              :placeholder="t('admin.audit.filters.documentStatus')"
              clearable
              @change="loadDocuments"
            >
              <el-option
                :label="t('admin.audit.documentStatus.ready')"
                value="READY"
              />
              <el-option
                :label="t('admin.audit.documentStatus.processing')"
                value="PROCESSING"
              />
              <el-option
                :label="t('admin.audit.documentStatus.failed')"
                value="FAILED"
              />
            </el-select>
            <el-button type="primary" @click="loadDocuments">{{
              t("admin.audit.actions.refresh")
            }}</el-button>
          </div>

          <div class="table-card admin-table-shell">
            <div
              v-if="documentsLoadError"
              class="audit-inline-error"
              role="alert"
            >
              <span>{{ t("admin.audit.messages.documentListFailed") }}</span>
              <button type="button" class="state-retry" @click="loadDocuments">
                {{ t("admin.audit.actions.retry") }}
              </button>
            </div>
            <el-table
              v-loading="documentsLoading"
              class="audit-table"
              :data="documents"
              size="small"
              stripe
              :empty-text="t('admin.audit.states.emptyDocuments')"
            >
              <el-table-column
                prop="fileName"
                :label="t('admin.audit.columns.fileName')"
                min-width="220"
              />
              <el-table-column
                prop="userName"
                :label="t('admin.audit.columns.uploader')"
                width="140"
              />
              <el-table-column
                :label="t('admin.audit.columns.courseClass')"
                width="160"
              >
                <template #default="{ row }"
                  >{{ row.courseId || "-" }} /
                  {{ row.classId || "-" }}</template
                >
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.visibility')"
                width="100"
              >
                <template #default="{ row }">{{
                  getVisibilityLabel(row.visibility)
                }}</template>
              </el-table-column>
              <el-table-column
                prop="chunkCount"
                :label="t('admin.audit.columns.chunkCount')"
                width="100"
              />
              <el-table-column
                :label="t('admin.audit.columns.status')"
                width="110"
              >
                <template #default="{ row }">
                  <el-tag
                    size="small"
                    :type="row.status === 'READY' ? 'success' : 'info'"
                    >{{ getDocumentStatusLabel(row.status) }}</el-tag
                  >
                </template>
              </el-table-column>
              <el-table-column
                :label="t('admin.audit.columns.uploadTime')"
                width="180"
              >
                <template #default="{ row }">{{
                  formatDate(row.uploadTime)
                }}</template>
              </el-table-column>
            </el-table>
          </div>
        </section>
      </div>

      <el-dialog
        v-model="reviewDialogVisible"
        :title="t('admin.audit.dialog.title')"
        width="480px"
      >
        <el-form label-position="top">
          <el-form-item :label="t('admin.audit.dialog.result')">
            <el-select
              v-model="reviewForm.status"
              class="review-result-select"
              :placeholder="t('admin.audit.dialog.result')"
            >
              <el-option
                :label="t('admin.audit.actions.approve')"
                value="approved"
              />
              <el-option
                :label="t('admin.audit.actions.reject')"
                value="rejected"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('admin.audit.dialog.comment')">
            <el-input
              v-model="reviewForm.comment"
              :placeholder="t('admin.audit.dialog.comment')"
              type="textarea"
              :rows="4"
              maxlength="200"
              show-word-limit
            />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="reviewDialogVisible = false">{{
            t("admin.audit.dialog.cancel")
          }}</el-button>
          <el-button
            type="primary"
            :loading="reviewSubmitting"
            @click="submitReview"
            >{{ t("admin.audit.dialog.submit") }}</el-button
          >
        </template>
      </el-dialog>
    </div>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from "vue";
import { useI18n } from "vue-i18n";
import { ElMessageBox } from "element-plus";
import { Activity, FileText, Radio } from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import http from "../../../api/http";
import dayjs from "dayjs";
import notify from "../../../utils/notify";
import {
  getAdminActivityTagType,
  getAdminActivityHeadline,
  getAdminActivitySummary,
  getAdminActivityTypeLabel,
  KNOWN_ADMIN_ACTIVITY_TYPES,
  normalizeAdminActivityPage,
} from "../../../utils/adminActivity";

const { t, locale } = useI18n();

const activeTab = ref("activities");
const loading = ref(false);
const statsLoadError = ref(false);
const logsLoadError = ref(false);
const logs = ref([]);
const total = ref(0);
const currentPage = ref(1);
const typeFilter = ref("");
const dateRange = ref([]);
const systemStats = ref({
  totalUsers: 0,
  totalCourses: 0,
  totalPodcasts: 0,
  totalDocuments: 0,
  pendingPodcasts: 0,
});

const podcastsLoading = ref(false);
const podcastsLoadError = ref(false);
const podcasts = ref([]);
const podcastStatus = ref("");
const adminPodcastsLoading = ref(false);
const adminPodcastsLoadError = ref(false);
const adminPodcasts = ref([]);
const reviewDialogVisible = ref(false);
const reviewSubmitting = ref(false);
const reviewForm = reactive({ id: null, status: "approved", comment: "" });
const auditModes = computed(() => [
  {
    name: "activities",
    label: t("admin.audit.tabs.activities"),
    icon: Activity,
  },
  { name: "podcasts", label: t("admin.audit.tabs.podcasts"), icon: Radio },
  { name: "documents", label: t("admin.audit.tabs.documents"), icon: FileText },
]);

const documentsLoading = ref(false);
const documentsLoadError = ref(false);
const documents = ref([]);
const documentStatus = ref("");
const hasLoadError = computed(
  () =>
    statsLoadError.value ||
    logsLoadError.value ||
    podcastsLoadError.value ||
    adminPodcastsLoadError.value ||
    documentsLoadError.value,
);

const formatDate = (d) => (d ? dayjs(d).format("YYYY-MM-DD HH:mm:ss") : "");
const formatDuration = (seconds) => {
  const value = Number(seconds || 0);
  if (!Number.isFinite(value) || value <= 0) return "-";
  const min = Math.floor(value / 60);
  const sec = value % 60;
  return sec > 0
    ? t("admin.audit.duration.minSec", { min, sec })
    : t("admin.audit.duration.minOnly", { min });
};
const getPodcastStatusType = (status) => {
  if (["approved", "completed"].includes(status)) return "success";
  if (["rejected", "failed"].includes(status)) return "danger";
  if (["pending", "processing"].includes(status)) return "warning";
  return "info";
};
const getPodcastStatusLabel = (status = "") =>
  ({
    pending: t("admin.audit.podcastStatus.pending"),
    processing: t("admin.audit.podcastStatus.processing"),
    completed: t("admin.audit.podcastStatus.completed"),
    script_only: t("admin.audit.podcastStatus.scriptOnly"),
    approved: t("admin.audit.podcastStatus.approved"),
    rejected: t("admin.audit.podcastStatus.rejected"),
    failed: t("admin.audit.documentStatus.failed"),
  })[status] || "-";
const getDocumentStatusLabel = (status = "") =>
  ({
    READY: t("admin.audit.documentStatus.ready"),
    PROCESSING: t("admin.audit.documentStatus.processing"),
    FAILED: t("admin.audit.documentStatus.failed"),
  })[status] || "-";
const getVisibilityLabel = (visibility = "") =>
  ({
    course: t("admin.rag.visibility.course"),
    class: t("admin.rag.visibility.class"),
    private: t("admin.rag.visibility.private"),
  })[String(visibility).toLowerCase()] || "-";

const handleActivityFilterChange = () => {
  currentPage.value = 1;
  loadLogs();
};

const loadStats = async () => {
  statsLoadError.value = false;
  try {
    const { data } = await http.get("/api/admin/audit/stats", {
      silentHttpError: true,
    });
    systemStats.value = data.data || systemStats.value;
  } catch (e) {
    statsLoadError.value = true;
    console.warn("[AdminAudit] stats load failed", e);
  }
};

const loadLogs = async () => {
  loading.value = true;
  logsLoadError.value = false;
  try {
    const params = { page: currentPage.value, type: typeFilter.value };
    if (dateRange.value?.length === 2) {
      params.startDate = dateRange.value[0];
      params.endDate = dateRange.value[1];
    }
    const { data } = await http.get("/api/admin/audit/activities", {
      params,
      silentHttpError: true,
    });
    const page = normalizeAdminActivityPage(data.data);
    logs.value = page.records;
    total.value = page.total;
  } catch (e) {
    logsLoadError.value = true;
    console.warn("[AdminAudit] activity logs load failed", e);
  } finally {
    loading.value = false;
  }
};

const loadPodcasts = async () => {
  podcastsLoading.value = true;
  adminPodcastsLoading.value = true;
  podcastsLoadError.value = false;
  adminPodcastsLoadError.value = false;
  try {
    const params = podcastStatus.value ? { status: podcastStatus.value } : {};
    const [reviewRes, listRes] = await Promise.allSettled([
      http.get("/api/admin/audit/podcasts", { params, silentHttpError: true }),
      http.get("/api/podcast/admin/list", {
        params: { ...params, page: 1, size: 20 },
        silentHttpError: true,
      }),
    ]);
    if (reviewRes.status === "fulfilled") {
      podcasts.value = reviewRes.value.data.data || [];
    } else {
      podcastsLoadError.value = true;
    }
    if (listRes.status === "fulfilled") {
      adminPodcasts.value = listRes.value.data.data || [];
    } else {
      adminPodcastsLoadError.value = true;
    }
  } catch (e) {
    podcastsLoadError.value = true;
    adminPodcastsLoadError.value = true;
    console.warn("[AdminAudit] podcast lists load failed", e);
  } finally {
    podcastsLoading.value = false;
    adminPodcastsLoading.value = false;
  }
};

const loadDocuments = async () => {
  documentsLoading.value = true;
  documentsLoadError.value = false;
  try {
    const params = documentStatus.value ? { status: documentStatus.value } : {};
    const { data } = await http.get("/api/admin/audit/documents", {
      params,
      silentHttpError: true,
    });
    documents.value = data.data || [];
  } catch (e) {
    documentsLoadError.value = true;
    console.warn("[AdminAudit] documents load failed", e);
  } finally {
    documentsLoading.value = false;
  }
};

const retryFailedLoads = () => {
  if (statsLoadError.value) loadStats();
  if (logsLoadError.value) loadLogs();
  if (podcastsLoadError.value || adminPodcastsLoadError.value) loadPodcasts();
  if (documentsLoadError.value) loadDocuments();
};

const openReviewDialog = (row, status) => {
  reviewForm.id = row.id;
  reviewForm.status = status;
  reviewForm.comment = row.reviewComment || "";
  reviewDialogVisible.value = true;
};

const submitReview = async () => {
  if (!reviewForm.id) {
    return;
  }
  if (reviewForm.status === "rejected") {
    const confirmed = await ElMessageBox.confirm(
      locale.value === "zh-CN"
        ? "确认驳回这条播客审核吗？驳回后需要重新提交。"
        : "Reject this podcast review? It will need to be resubmitted.",
      t("common.confirm.title"),
      {
        confirmButtonText: t("common.confirm.confirm"),
        cancelButtonText: t("common.confirm.cancel"),
        type: "warning",
        autofocus: false,
      },
    ).catch(() => false);
    if (!confirmed) {
      return;
    }
  }
  reviewSubmitting.value = true;
  try {
    await http.post(`/api/admin/audit/podcasts/${reviewForm.id}/review`, {
      status: reviewForm.status,
      comment: reviewForm.comment,
    });
    notify.success(t("admin.audit.messages.reviewSubmitted"));
    reviewDialogVisible.value = false;
    await Promise.all([loadStats(), loadPodcasts()]);
  } catch (e) {
    notify.error(
      e?.response?.data?.msg || t("admin.audit.messages.reviewFailed"),
    );
  } finally {
    reviewSubmitting.value = false;
  }
};

onMounted(() => {
  loadStats();
  loadLogs();
  loadPodcasts();
  loadDocuments();
});
</script>

<style scoped>
.admin-audit-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.audit-state {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 14px 0;
  padding: 12px 16px;
  border-radius: var(--radius-md);
  font-size: 0.86rem;
}

.audit-state--error,
.audit-inline-error {
  border: 1px solid
    color-mix(in srgb, var(--color-danger, #b42318) 22%, transparent);
  background: color-mix(
    in srgb,
    var(--color-danger, #b42318) 7%,
    var(--color-surface, #fff)
  );
  color: var(--color-danger, #b42318);
}

.audit-state span,
.audit-inline-error span {
  flex: 1;
  min-width: 0;
}

.audit-inline-error {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 0 0 10px;
  padding: 12px;
  font-size: 0.82rem;
}

.state-retry {
  min-height: 40px;
  padding: 0 12px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: inherit;
  cursor: pointer;
  font: inherit;
  font-weight: 700;
  text-decoration: underline;
  text-underline-offset: 3px;
}

@media (max-width: 560px) {
  .audit-state,
  .audit-inline-error {
    align-items: flex-start;
    flex-wrap: wrap;
  }

  .audit-state .state-retry,
  .audit-inline-error .state-retry {
    width: 100%;
  }
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.stat-card {
  min-height: 78px;
  padding: 12px 16px;
  border-radius: var(--radius-base);
  background: var(--surface-1);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  box-shadow: var(--shadow-sm);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.stat-card.warn {
  background: rgba(255, 241, 242, 0.94);
  border-color: rgba(244, 63, 94, 0.14);
}

.stat-value {
  font-size: 1.35rem;
  font-weight: 700;
  color: var(--color-text-primary, #1a1a1a);
}

.stat-label {
  font-size: 13px;
  color: var(--color-text-muted, #64748b);
}

.audit-workspace {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px;
  border-radius: var(--radius-card);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  background: var(--surface-1);
  box-shadow: var(--shadow-sm);
}

.audit-mode-bar {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 4px;
  padding: 4px;
  border-radius: var(--radius-card);
  background: rgba(226, 238, 249, 0.72);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
}

.audit-mode {
  min-height: 44px;
  border: 0;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--color-text-secondary, #475569);
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  cursor: pointer;
  transition:
    transform 180ms ease,
    box-shadow 180ms ease,
    background 180ms ease,
    color 180ms ease;
}

.audit-mode:hover {
  transform: translateY(-1px);
  color: var(--color-primary, #1f74aa);
}

.audit-mode.is-active {
  background: var(--surface-1);
  color: var(--color-primary, #1f74aa);
  box-shadow: var(--shadow-xs);
}

.audit-panel {
  display: block;
}

.page-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
  padding: 12px;
  border-radius: var(--radius-base);
  border: var(--glass-border);
  background: var(--surface-2);
  box-shadow: var(--shadow-xs);
}

.page-actions :deep(.el-select),
.page-actions :deep(.el-date-editor) {
  width: min(100%, 240px) !important;
  min-width: 0;
}

.page-actions :deep(.el-date-editor) {
  width: min(100%, 320px) !important;
  min-width: 0;
}

.page-actions :deep(.el-button) {
  min-height: 44px;
  border-radius: var(--radius-base);
  font-weight: 700;
  white-space: normal;
}

.audit-filter-select {
  width: min(100%, 220px);
  min-width: 0;
}

.audit-filter-select--compact {
  width: min(100%, 200px);
  min-width: 0;
}

.audit-date-range {
  width: min(100%, 280px);
  min-width: 0;
}

.audit-date-range :deep(.el-range-input),
.audit-date-range :deep(.ep-range-input) {
  border: 0 !important;
  background: transparent;
  box-shadow: none;
  color: var(--text-primary);
  font-size: 13px;
}

.audit-date-range :deep(.el-range-input:focus),
.audit-date-range :deep(.ep-range-input:focus) {
  outline: 2px solid transparent;
}

.audit-date-range :deep(.el-range-separator),
.audit-date-range :deep(.ep-range-separator) {
  color: var(--text-muted);
}

.review-result-select {
  width: 100%;
}

.table-card {
  background: var(--surface-1);
  border-radius: var(--radius-card);
  padding: 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  box-shadow: var(--shadow-sm);
  overflow-x: auto;
}

.table-card :deep(.el-table) {
  border-radius: var(--radius-md);
}

.secondary-card {
  margin-top: 10px;
}

.sub-title {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 12px;
}

.pagination-wrapper {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}

.audit-table :deep(.el-table__row) {
  height: 48px;
}

.audit-table :deep(.cell) {
  min-height: 40px;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.row-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}

.row-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  padding: 0 12px;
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

.row-action--success {
  color: #047857;
  border-color: rgba(16, 185, 129, 0.18);
  background: rgba(16, 185, 129, 0.08);
}

.row-action--danger {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.16);
  background: rgba(var(--color-danger-rgb), 0.06);
}

[data-theme="dark"] .stat-card,
[data-theme="dark"] .table-card,
[data-theme="dark"] .page-actions,
[data-theme="dark"] .audit-workspace {
  background: var(--color-bg-surface, #1e293b);
}

[data-theme="dark"] .audit-mode-bar {
  background: rgba(15, 23, 42, 0.55);
}

@media (max-width: 1024px) {
  .stats-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .audit-workspace {
    padding: 12px;
    border-radius: var(--radius-card);
  }

  .audit-mode-bar {
    grid-template-columns: 1fr;
  }

  .page-actions {
    flex-direction: column;
    gap: 12px;
  }

  .page-actions :deep(.el-select),
  .page-actions :deep(.el-date-editor),
  .page-actions :deep(.el-button),
  .audit-filter-select,
  .audit-date-range {
    width: 100% !important;
    max-width: 100%;
  }

  .stats-grid {
    grid-template-columns: 1fr;
  }

  .table-card {
    padding: 12px;
    border-radius: 12px;
    overflow-x: auto;
  }

  .pagination-wrapper {
    justify-content: center;
  }
}

@media (forced-colors: active) {
  .stat-card,
  .table-card,
  .page-actions,
  .audit-workspace,
  .audit-mode,
  .row-action {
    forced-color-adjust: auto;
    border-color: CanvasText !important;
    background: Canvas !important;
    color: CanvasText !important;
  }
}
</style>

<style>
.audit-date-range.el-date-editor,
.audit-date-range.el-date-editor--daterange,
.audit-date-range.ep-date-editor,
.audit-date-range.ep-date-editor--daterange {
  display: inline-flex;
  align-items: center;
  width: 100%;
  min-height: 44px;
  padding: 0 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12) !important;
  border-radius: var(--radius-base, 12px);
  background: var(--surface-1) !important;
  box-shadow: none !important;
}

.audit-date-range .el-range-input,
.audit-date-range .ep-range-input,
.audit-date-range input {
  min-width: 0;
  flex: 1 1 0;
  border: 0 !important;
  outline: 2px solid transparent !important;
  appearance: none !important;
  -webkit-appearance: none !important;
  background: transparent !important;
  box-shadow: none !important;
  color: var(--text-primary);
  font-size: 13px;
  text-align: left;
}

.audit-date-range .el-range-input:focus,
.audit-date-range .ep-range-input:focus,
.audit-date-range input:focus {
  border: 0 !important;
  outline: 2px solid transparent !important;
  box-shadow: none !important;
}
</style>
