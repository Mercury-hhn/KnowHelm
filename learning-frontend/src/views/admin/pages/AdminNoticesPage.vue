<template>
  <AdminPageShell
    compact
    :kicker="t('admin.noticesPage.hero.kicker')"
    :title="t('admin.noticesPage.hero.title')"
    :description="t('admin.noticesPage.hero.description')"
    :badge="t('admin.noticesPage.hero.badge')"
  >
    <div class="admin-notices-page">
      <div class="page-actions">
        <button type="button" class="create-btn" @click="openCreateDialog">
          <Plus :size="20" />
          {{ t("admin.noticesPage.actions.create") }}
        </button>
      </div>

      <div class="table-card">
        <div v-if="loadError" class="notices-load-error" role="alert">
          <span>{{ loadError }}</span>
          <button type="button" class="row-action" @click="loadNotices">
            {{ t("common.retry") }}
          </button>
        </div>
        <div
          v-if="isNarrowViewport && notices.length"
          class="mobile-record-stack"
          :aria-label="t('admin.noticesPage.columns.title')"
        >
          <article v-for="row in notices" :key="row.id" class="mobile-record">
            <div class="mobile-record__identity">
              <span class="entity-title">{{ row.title }}</span>
            </div>

            <dl class="mobile-record__meta">
              <div>
                <dt>{{ t("admin.noticesPage.columns.priority") }}</dt>
                <dd>
                  <el-tag
                    :type="row.priority === 'HIGH' ? 'danger' : 'info'"
                    size="small"
                  >
                    {{ getPriorityLabel(row.priority) }}
                  </el-tag>
                </dd>
              </div>
              <div>
                <dt>{{ t("admin.noticesPage.columns.creator") }}</dt>
                <dd>{{ row.creatorName || "-" }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.noticesPage.columns.createdAt") }}</dt>
                <dd>{{ formatDate(row.createdAt) }}</dd>
              </div>
            </dl>

            <div class="mobile-record__actions">
              <button type="button" class="row-action" @click="editNotice(row)">
                {{ t("admin.noticesPage.actions.edit") }}
              </button>
              <button
                type="button"
                class="row-action row-action--danger"
                :disabled="deletingId === row.id"
                @click="deleteNotice(row.id)"
              >
                {{ t("admin.noticesPage.actions.delete") }}
              </button>
            </div>
          </article>
        </div>

        <div
          v-else-if="isNarrowViewport && !loading && !loadError"
          class="mobile-empty-state"
        >
          <p>{{ t("admin.noticesPage.states.empty") }}</p>
          <button type="button" class="create-btn" @click="openCreateDialog">
            <Plus :size="18" />
            {{ t("admin.noticesPage.actions.create") }}
          </button>
        </div>

        <el-table
          v-else-if="!isNarrowViewport"
          v-loading="loading"
          class="admin-notices-table"
          :data="notices"
          size="small"
          stripe
        >
          <el-table-column
            prop="title"
            :label="t('admin.noticesPage.columns.title')"
            min-width="200"
          />
          <el-table-column
            :label="t('admin.noticesPage.columns.priority')"
            width="100"
          >
            <template #default="{ row }">
              <el-tag
                :type="row.priority === 'HIGH' ? 'danger' : 'info'"
                size="small"
              >
                {{ getPriorityLabel(row.priority) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            prop="creatorName"
            :label="t('admin.noticesPage.columns.creator')"
            width="120"
          />
          <el-table-column
            :label="t('admin.noticesPage.columns.createdAt')"
            width="180"
          >
            <template #default="{ row }">{{
              formatDate(row.createdAt)
            }}</template>
          </el-table-column>
          <el-table-column
            :label="t('admin.noticesPage.columns.actions')"
            width="150"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <button
                  type="button"
                  class="row-action"
                  @click="editNotice(row)"
                >
                  {{ t("admin.noticesPage.actions.edit") }}
                </button>
                <button
                  type="button"
                  class="row-action row-action--danger"
                  :disabled="deletingId === row.id"
                  @click="deleteNotice(row.id)"
                >
                  {{ t("admin.noticesPage.actions.delete") }}
                </button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div class="pagination-wrapper">
          <el-pagination
            v-model:current-page="currentPage"
            :total="total"
            background
            layout="prev, pager, next"
            @current-change="loadNotices"
          />
        </div>
      </div>
    </div>

    <el-dialog
      v-model="showDialog"
      :title="dialogTitle"
      width="min(600px, 92vw)"
      @closed="resetNoticeForm"
    >
      <el-form :model="noticeForm" label-position="top">
        <el-form-item
          :label="t('admin.noticesPage.dialog.fields.title')"
          required
        >
          <el-input
            v-model="noticeForm.title"
            :placeholder="t('admin.noticesPage.dialog.placeholders.title')"
          />
        </el-form-item>
        <el-form-item
          :label="t('admin.noticesPage.dialog.fields.content')"
          required
        >
          <el-input
            v-model="noticeForm.content"
            type="textarea"
            :rows="5"
            :placeholder="t('admin.noticesPage.dialog.placeholders.content')"
          />
        </el-form-item>
        <el-form-item :label="t('admin.noticesPage.dialog.fields.priority')">
          <el-radio-group
            v-model="noticeForm.priority"
            class="priority-segment"
          >
            <el-radio-button value="NORMAL">{{
              t("admin.noticesPage.priorities.normal")
            }}</el-radio-button>
            <el-radio-button value="HIGH">{{
              t("admin.noticesPage.priorities.high")
            }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showDialog = false">{{
          t("common.cancel")
        }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveNotice">{{
          submitLabel
        }}</el-button>
      </template>
    </el-dialog>
  </AdminPageShell>
</template>

<script setup>
import { computed, ref, reactive, onMounted, onUnmounted } from "vue";
import { useI18n } from "vue-i18n";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import http from "../../../api/http";
import notify, { confirmAction } from "../../../utils/notify";
import dayjs from "dayjs";
import { Plus } from "lucide-vue-next";

const { t, locale } = useI18n();
const loading = ref(false);
const deletingId = ref(null);
const saving = ref(false);
const notices = ref([]);
const total = ref(0);
const currentPage = ref(1);
const isNarrowViewport = ref(false);
const showDialog = ref(false);
const editingNotice = ref(null);
const noticeForm = reactive({ title: "", content: "", priority: "NORMAL" });
const formatDate = (d) =>
  d
    ? dayjs(d)
        .locale(locale.value === "zh-CN" ? "zh-cn" : "en")
        .format("YYYY-MM-DD HH:mm")
    : "";
const dialogTitle = computed(() =>
  t(
    editingNotice.value
      ? "admin.noticesPage.dialog.editTitle"
      : "admin.noticesPage.dialog.createTitle",
  ),
);
const submitLabel = computed(() =>
  t(
    editingNotice.value
      ? "admin.noticesPage.actions.update"
      : "admin.noticesPage.actions.publish",
  ),
);
const getPriorityLabel = (priority) =>
  t(
    priority === "HIGH"
      ? "admin.noticesPage.priorities.high"
      : "admin.noticesPage.priorities.normal",
  );

const syncViewportMode = () => {
  if (typeof window !== "undefined") {
    isNarrowViewport.value = window.innerWidth <= 768;
  }
};

const resetNoticeForm = () => {
  editingNotice.value = null;
  Object.assign(noticeForm, { title: "", content: "", priority: "NORMAL" });
};

const openCreateDialog = () => {
  resetNoticeForm();
  showDialog.value = true;
};

const editNotice = (notice) => {
  editingNotice.value = notice;
  Object.assign(noticeForm, {
    title: notice.title,
    content: notice.content,
    priority: notice.priority || "NORMAL",
  });
  showDialog.value = true;
};

const saveNotice = async () => {
  if (!noticeForm.title?.trim() || !noticeForm.content?.trim())
    return notify.warning(t("admin.noticesPage.messages.formIncomplete"));
  saving.value = true;
  try {
    if (editingNotice.value) {
      await http.put(
        `/api/admin/notices/${editingNotice.value.id}`,
        noticeForm,
      );
      notify.success(t("admin.noticesPage.messages.updated"));
    } else {
      await http.post("/api/admin/notices", noticeForm);
      notify.success(t("admin.noticesPage.messages.published"));
    }
    showDialog.value = false;
    resetNoticeForm();
    loadNotices();
  } catch {
    notify.error(t("admin.noticesPage.messages.saveFailed"));
  } finally {
    saving.value = false;
  }
};

const deleteNotice = async (noticeOrId) => {
  const id = typeof noticeOrId === "object" ? noticeOrId?.id : noticeOrId;
  const notice =
    typeof noticeOrId === "object"
      ? noticeOrId
      : notices.value.find((item) => item.id === id);
  if (!id || deletingId.value === id) return;
  const confirmed = await confirmAction({
    title: t("admin.noticesPage.actions.delete"),
    message: notice?.title
      ? t("admin.noticesPage.messages.deleteConfirmWithTitle", {
          title: notice.title,
        })
      : t("admin.noticesPage.messages.deleteConfirm"),
    confirmText: t("admin.noticesPage.actions.delete"),
    cancelText: t("common.cancel"),
    type: "warning",
  });
  if (!confirmed) return;
  deletingId.value = id;
  try {
    await http.delete(`/api/admin/notices/${id}`);
    notify.success(t("admin.noticesPage.messages.deleted"));
    loadNotices();
  } catch {
    notify.error(t("admin.noticesPage.messages.deleteFailed"));
  } finally {
    if (deletingId.value === id) deletingId.value = null;
  }
};

const loadError = ref("");

const loadNotices = async () => {
  loading.value = true;
  loadError.value = "";
  try {
    const { data } = await http.get("/api/admin/notices", {
      params: { page: currentPage.value },
      silentHttpError: true,
    });
    notices.value = data.data?.records || data.data || [];
    total.value = data.data?.total || notices.value.length;
  } catch (e) {
    notices.value = [];
    total.value = 0;
    loadError.value =
      e?.response?.data?.msg || t("admin.noticesPage.messages.loadFailedRetry");
  } finally {
    loading.value = false;
  }
};

onMounted(() => {
  syncViewportMode();
  window.addEventListener("resize", syncViewportMode, { passive: true });
  loadNotices();
});

onUnmounted(() => {
  window.removeEventListener("resize", syncViewportMode);
});
</script>

<style scoped>
.admin-notices-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}

.page-actions {
  display: flex;
  justify-content: flex-end;
}

.create-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  min-width: 44px;
  padding: 0 16px;
  background: var(--gradient-primary);
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  border-radius: var(--radius-base);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  white-space: normal;
  transition:
    background var(--transition-fast),
    border-color var(--transition-fast),
    transform var(--transition-fast),
    box-shadow var(--transition-fast);
  box-shadow: 0 8px 16px rgba(var(--color-primary-rgb), 0.18);
}

.create-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgba(var(--color-primary-rgb), 0.3);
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

.admin-notices-table :deep(.el-table__row) {
  height: 48px;
}

.admin-notices-table :deep(.cell) {
  min-height: 40px;
}

.pagination-wrapper {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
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
  min-width: 44px;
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

.row-action--danger {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.16);
  background: rgba(var(--color-danger-rgb), 0.06);
}

.notices-load-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  margin-bottom: 12px;
  border-radius: var(--radius-md);
  background: rgba(var(--color-danger-rgb), 0.1);
  border: 1px solid rgba(var(--color-danger-rgb), 0.24);
  color: var(--color-seal);
  font-size: 0.8125rem;
}

.mobile-empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 28px 16px;
  color: var(--color-text-secondary, #64748b);
  text-align: center;
}

.mobile-record-stack {
  display: none;
  flex-direction: column;
  gap: 12px;
}

.mobile-record {
  display: grid;
  gap: 12px;
  padding: 12px;
  border-radius: var(--radius-base);
  background: var(--surface-2);
  box-shadow: inset 0 0 0 1px rgba(var(--color-primary-rgb), 0.1);
}

.mobile-record__identity {
  min-width: 0;
}

.mobile-record__meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  margin: 0;
}

.mobile-record__meta div {
  min-width: 0;
}

.mobile-record__meta dt {
  color: var(--color-text-muted);
  font-size: 12px;
  line-height: 1.4;
}

.mobile-record__meta dd {
  margin: 2px 0 0;
  color: var(--color-text);
  font-size: 13px;
  font-weight: 700;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.mobile-record__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.priority-segment {
  display: inline-flex;
  gap: 8px;
  padding: 4px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-card);
  background: var(--surface-2);
  flex-wrap: wrap;
}

.priority-segment :deep(.el-radio-button__inner),
.priority-segment :deep(.ep-radio-button__inner) {
  min-width: 86px;
  min-height: 44px;
  padding: 0 16px;
  border: 0;
  border-radius: 12px;
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 13px;
  font-weight: 700;
  line-height: 44px;
  box-shadow: none;
  white-space: normal;
}

.priority-segment :deep(.el-radio-button__original-radio),
.priority-segment :deep(.ep-radio-button__original-radio) {
  position: absolute;
  opacity: 0;
  pointer-events: none;
}

.priority-segment
  :deep(.el-radio-button__original-radio:checked + .el-radio-button__inner),
.priority-segment
  :deep(.ep-radio-button__original-radio:checked + .ep-radio-button__inner) {
  background: var(--color-primary);
  color: var(--text-inverse);
  box-shadow: 0 12px 24px rgba(var(--color-primary-rgb), 0.2);
}

.priority-segment :deep(.el-radio-button:first-child .el-radio-button__inner),
.priority-segment :deep(.el-radio-button:last-child .el-radio-button__inner),
.priority-segment :deep(.ep-radio-button:first-child .ep-radio-button__inner),
.priority-segment :deep(.ep-radio-button:last-child .ep-radio-button__inner) {
  border-radius: 12px;
}

[data-theme="dark"] .table-card {
  background: var(--color-bg-surface, #1e293b);
}

/* Mobile Responsive */
@media (max-width: 768px) {
  .page-actions {
    justify-content: flex-start;
  }
  .create-btn {
    width: 100%;
    justify-content: center;
    max-width: 100%;
  }
  .table-card {
    padding: 12px;
    border-radius: 12px;
    overflow-x: hidden;
  }
  .admin-notices-table {
    display: none;
  }
  .notices-load-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  margin-bottom: 12px;
  border-radius: var(--radius-md);
  background: rgba(var(--color-danger-rgb), 0.1);
  border: 1px solid rgba(var(--color-danger-rgb), 0.24);
  color: var(--color-seal);
  font-size: 0.8125rem;
}

.mobile-empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 28px 16px;
  color: var(--color-text-secondary, #64748b);
  text-align: center;
}

.mobile-record-stack {
    display: flex;
  }
  .pagination-wrapper {
    justify-content: center;
  }
  .mobile-record__meta {
    grid-template-columns: 1fr;
  }
  .mobile-record__actions .row-action {
    flex: 1 1 104px;
    min-height: 44px;
  }
}
</style>
