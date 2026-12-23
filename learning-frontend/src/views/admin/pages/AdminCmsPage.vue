<template>
  <AdminPageShell
    compact
    :kicker="t('admin.cmsPage.hero.kicker')"
    :title="t('admin.cmsPage.hero.title')"
    :description="t('admin.cmsPage.hero.description')"
  >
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

    <section class="workspace-grid">
      <div class="workspace-main">
        <section class="panel-card control-card admin-control-shell">
          <div class="control-row">
            <label class="field-block field-block--wide">
              <span class="field-label">{{
                t("admin.cmsPage.filters.courseLabel")
              }}</span>
              <el-select
                v-model="selectedCourseId"
                filterable
                clearable
                :placeholder="t('admin.cmsPage.filters.coursePlaceholder')"
                class="course-select admin-filter-control"
              >
                <el-option
                  v-for="course in courses"
                  :key="course.id"
                  :label="course.title"
                  :value="course.id"
                />
              </el-select>
            </label>

            <label class="field-block field-block--search">
              <span class="field-label">{{
                t("admin.cmsPage.filters.keywordLabel")
              }}</span>
              <div class="search-shell admin-filter-control">
                <Search :size="18" />
                <el-input
                  v-model="commentKeyword"
                  class="search-input"
                  :placeholder="t('admin.cmsPage.filters.keywordPlaceholder')"
                  clearable
                  @input="handleCommentSearch"
                />
              </div>
            </label>

            <div class="control-actions">
              <button
                type="button"
                class="ghost-btn"
                :disabled="workspaceLoading"
                @click="reloadWorkspace"
              >
                <RefreshCw :size="16" />
                <span>{{ t("admin.cmsPage.actions.refresh") }}</span>
              </button>
              <button
                type="button"
                class="primary-btn"
                @click="showNoticeDialog = true"
              >
                <Megaphone :size="16" />
                <span>{{ t("admin.cmsPage.actions.publishNotice") }}</span>
              </button>
            </div>
          </div>

          <div v-if="currentCourse" class="course-strip">
            <div class="course-strip__copy">
              <span class="course-strip__eyebrow">{{
                t("admin.cmsPage.currentCourse.eyebrow")
              }}</span>
              <h2>{{ currentCourse.title }}</h2>
              <p>
                {{
                  t("admin.cmsPage.currentCourse.meta", {
                    teacher: currentCourse.teacherName,
                    count: currentCourse.enrollCount,
                  })
                }}
              </p>
            </div>
            <span
              class="course-status"
              :class="(currentCourse.status || '').toLowerCase()"
            >
              {{ statusLabel(currentCourse.status) }}
            </span>
          </div>
          <el-empty
            v-else
            :description="t('admin.cmsPage.currentCourse.empty')"
          />
        </section>

        <section class="panel-card comments-card">
          <div class="panel-head">
            <div>
              <span class="panel-kicker">{{
                t("admin.cmsPage.comments.kicker")
              }}</span>
              <h3>{{ t("admin.cmsPage.comments.title") }}</h3>
              <p>{{ t("admin.cmsPage.comments.description") }}</p>
            </div>
            <span class="counter-pill">{{
              t("admin.cmsPage.comments.count", { count: commentsTotal })
            }}</span>
          </div>

          <div v-loading="commentsLoading" class="comment-stack">
            <template v-if="comments.length">
              <article
                v-for="comment in comments"
                :key="comment.id"
                class="comment-card"
              >
                <div class="comment-avatar">
                  {{ (comment.username || "?").charAt(0) }}
                </div>
                <div class="comment-body">
                  <div class="comment-topline">
                    <div class="comment-author">
                      <strong>{{
                        comment.username ||
                        t("admin.cmsPage.comments.anonymous")
                      }}</strong>
                      <span>{{
                        t("admin.cmsPage.comments.commentId", {
                          id: comment.id,
                        })
                      }}</span>
                    </div>
                    <button
                      type="button"
                      class="danger-text-btn"
                      :disabled="deletingCommentId === comment.id"
                      @click="handleDeleteComment(comment)"
                    >
                      <Trash2 :size="16" />
                      <span>{{
                        deletingCommentId === comment.id
                          ? t("admin.cmsPage.comments.deleting")
                          : t("admin.cmsPage.comments.delete")
                      }}</span>
                    </button>
                  </div>

                  <p class="comment-content">{{ comment.content }}</p>

                  <div class="comment-meta">
                    <span>{{
                      t("admin.cmsPage.comments.likes", {
                        count: comment.likes ?? 0,
                      })
                    }}</span>
                    <span>{{
                      t("admin.cmsPage.comments.time", {
                        value: formatDateTime(comment.createdAt),
                      })
                    }}</span>
                  </div>
                </div>
              </article>
            </template>
            <div v-else class="comment-empty-state">
              <span class="comment-empty-state__icon"></span>
              <strong>{{ t("admin.cmsPage.comments.empty") }}</strong>
              <p>{{ t("admin.cmsPage.comments.description") }}</p>
            </div>
          </div>

          <div v-if="commentsTotal > 0" class="pagination-wrapper">
            <el-pagination
              v-model:current-page="commentPage"
              v-model:page-size="commentPageSize"
              :total="commentsTotal"
              background
              layout="total, prev, pager, next"
              @current-change="handleCommentPageChange"
            />
          </div>
        </section>
      </div>

      <aside class="workspace-side">
        <section class="panel-card rating-card">
          <div class="panel-head">
            <div>
              <span class="panel-kicker">{{
                t("admin.cmsPage.rating.kicker")
              }}</span>
              <h3>{{ t("admin.cmsPage.rating.title") }}</h3>
              <p>{{ t("admin.cmsPage.rating.description") }}</p>
            </div>
            <button
              type="button"
              class="ghost-btn"
              :disabled="ratingLoading || !selectedCourseId"
              @click="loadRating"
            >
              <RefreshCw :size="16" />
              <span>{{ t("admin.cmsPage.rating.refresh") }}</span>
            </button>
          </div>

          <div v-if="selectedCourseId" class="rating-hero">
            <div class="rating-score">
              <strong>{{ formattedAverage }}</strong>
              <span>{{ t("admin.cmsPage.rating.averageLabel") }}</span>
            </div>
            <div class="rating-copy">
              <p>
                {{
                  t("admin.cmsPage.rating.countLabel", {
                    count: ratingInfo.count,
                  })
                }}
              </p>
              <p>
                {{
                  ratingInfo.userScore == null
                    ? t("admin.cmsPage.rating.unrated")
                    : t("admin.cmsPage.rating.currentScore", {
                        score: ratingInfo.userScore,
                      })
                }}
              </p>
            </div>
          </div>
          <el-empty v-else :description="t('admin.cmsPage.rating.empty')" />

          <div class="rating-grid">
            <article class="rating-chip">
              <span class="rating-chip__label">{{
                t("admin.cmsPage.summary.totalCourses.label")
              }}</span>
              <strong>{{ courses.length }}</strong>
            </article>
            <article class="rating-chip">
              <span class="rating-chip__label">{{
                t("admin.cmsPage.summary.comments.label")
              }}</span>
              <strong>{{ commentsTotal }}</strong>
            </article>
            <article class="rating-chip">
              <span class="rating-chip__label">{{
                t("admin.cmsPage.summary.average.label")
              }}</span>
              <strong>{{ formattedAverage }}</strong>
            </article>
            <article class="rating-chip">
              <span class="rating-chip__label">{{
                t("admin.cmsPage.summary.raters.label")
              }}</span>
              <strong>{{ ratingInfo.count }}</strong>
            </article>
          </div>
        </section>

        <section class="panel-card notice-card">
          <div class="panel-head">
            <div>
              <span class="panel-kicker">{{
                t("admin.cmsPage.notices.kicker")
              }}</span>
              <h3>{{ t("admin.cmsPage.notices.title") }}</h3>
              <p>{{ t("admin.cmsPage.notices.description") }}</p>
            </div>
            <button
              type="button"
              class="ghost-btn"
              @click="showNoticeDialog = true"
            >
              <Plus :size="16" />
              <span>{{ t("admin.cmsPage.notices.new") }}</span>
            </button>
          </div>

          <div v-loading="noticesLoading" class="notice-stack">
            <template v-if="notices.length">
              <article
                v-for="notice in notices"
                :key="notice.id"
                class="notice-item"
              >
                <div class="notice-item__meta">
                  <span
                    class="notice-priority"
                    :class="notice.priority?.toLowerCase()"
                  >
                    {{
                      notice.priority === "HIGH"
                        ? t("admin.cmsPage.notices.priority.high")
                        : t("admin.cmsPage.notices.priority.normal")
                    }}
                  </span>
                  <span class="notice-time">{{
                    formatDateTime(notice.createdAt)
                  }}</span>
                </div>
                <strong class="notice-title">{{ notice.title }}</strong>
                <p class="notice-content">{{ notice.content }}</p>
              </article>
            </template>
            <el-empty v-else :description="t('admin.cmsPage.notices.empty')" />
          </div>
        </section>
      </aside>
    </section>

    <el-dialog
      v-model="showNoticeDialog"
      :title="t('admin.cmsPage.dialog.title')"
      width="560px"
      append-to-body
    >
      <el-form :model="noticeForm" label-position="top">
        <el-form-item :label="t('admin.cmsPage.dialog.fields.title')">
          <el-input
            v-model="noticeForm.title"
            :placeholder="t('admin.cmsPage.dialog.placeholders.title')"
            maxlength="80"
            show-word-limit
          />
        </el-form-item>
        <el-form-item :label="t('admin.cmsPage.dialog.fields.content')">
          <el-input
            v-model="noticeForm.content"
            type="textarea"
            :rows="5"
            :placeholder="t('admin.cmsPage.dialog.placeholders.content')"
            maxlength="500"
            show-word-limit
          />
        </el-form-item>
        <el-form-item :label="t('admin.cmsPage.dialog.fields.priority')">
          <el-select
            v-model="noticeForm.priority"
            :placeholder="t('admin.cmsPage.dialog.fields.priority')"
            class="priority-select admin-filter-control"
          >
            <el-option
              :label="t('admin.cmsPage.notices.priority.normal')"
              value="NORMAL"
            />
            <el-option
              :label="t('admin.cmsPage.notices.priority.high')"
              value="HIGH"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showNoticeDialog = false">{{
          t("common.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="publishingNotice"
          @click="publishNotice"
          >{{ t("admin.cmsPage.dialog.actions.publish") }}</el-button
        >
      </template>
    </el-dialog>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from "vue";
import { ElMessageBox } from "element-plus";
import { Megaphone, Plus, RefreshCw, Search, Trash2 } from "lucide-vue-next";
import { useI18n } from "vue-i18n";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import { fetchAdminCourses } from "@/api/adminApi";
import {
  addNotice,
  deleteCourseComment,
  fetchCourseComments,
  fetchCourseRating,
  fetchNotices,
} from "@/api/featureApi";
import notify from "@/utils/notify";

const { t } = useI18n();
const courses = ref([]);
const selectedCourseId = ref("");
const commentKeyword = ref("");
const commentPage = ref(1);
const commentPageSize = ref(8);
const comments = ref([]);
const commentsTotal = ref(0);
const commentsLoading = ref(false);
const ratingInfo = ref({ average: 0, count: 0, userScore: null });
const ratingLoading = ref(false);
const workspaceLoading = computed(
  () => commentsLoading.value || ratingLoading.value,
);
const notices = ref([]);
const noticesLoading = ref(false);
const showNoticeDialog = ref(false);
const publishingNotice = ref(false);
const deletingCommentId = ref(null);
const noticeForm = reactive({
  title: "",
  content: "",
  priority: "NORMAL",
});

const searchTimer = ref(null);

const normalizeCourseStatus = (status) => {
  if (status === null || status === undefined) return "ACTIVE";
  const normalized = String(status).toUpperCase();
  if (normalized === "0" || normalized === "DRAFT") return "DRAFT";
  if (
    normalized === "2" ||
    normalized === "COMPLETED" ||
    normalized === "ARCHIVED"
  )
    return "COMPLETED";
  return "ACTIVE";
};

const normalizeCourseRow = (item) => ({
  id: item?.id,
  title:
    item?.title ||
    t("admin.cmsPage.currentCourse.courseFallback", { id: item?.id || "" }),
  teacherName:
    item?.teacherName ||
    item?.teacherNickname ||
    (item?.teacherId
      ? `#${item.teacherId}`
      : t("admin.cmsPage.currentCourse.unassignedTeacher")),
  status: normalizeCourseStatus(item?.status),
  enrollCount: Number(item?.enrollCount || item?.enrollmentCount || 0),
});

const currentCourse = computed(
  () =>
    courses.value.find(
      (item) => String(item.id) === String(selectedCourseId.value),
    ) || null,
);

const formattedAverage = computed(() => {
  const value = Number(ratingInfo.value?.average ?? 0);
  return Number.isFinite(value) ? value.toFixed(1) : "0.0";
});

const summaryCards = computed(() => [
  {
    label: t("admin.cmsPage.summary.totalCourses.label"),
    value: courses.value.length,
    hint: t("admin.cmsPage.summary.totalCourses.hint"),
  },
  {
    label: t("admin.cmsPage.summary.comments.label"),
    value: commentsTotal.value,
    hint: selectedCourseId.value
      ? t("admin.cmsPage.summary.comments.selectedHint")
      : t("admin.cmsPage.summary.comments.emptyHint"),
  },
  {
    label: t("admin.cmsPage.summary.average.label"),
    value: formattedAverage.value,
    hint: t("admin.cmsPage.summary.average.hint"),
  },
  {
    label: t("admin.cmsPage.summary.raters.label"),
    value: ratingInfo.value?.count ?? 0,
    hint: t("admin.cmsPage.summary.raters.hint"),
  },
]);

const statusLabel = (status) =>
  ({
    ACTIVE: t("admin.cmsPage.status.active"),
    DRAFT: t("admin.cmsPage.status.draft"),
    COMPLETED: t("admin.cmsPage.status.completed"),
  })[status] || t("admin.cmsPage.status.active");

const formatDateTime = (value) => {
  if (!value) return "-";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return new Intl.DateTimeFormat("zh-CN", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
};

const loadCourses = async () => {
  try {
    const { data } = await fetchAdminCourses(
      { page: 1, size: 1000 },
      { silentHttpError: true },
    );
    const list = Array.isArray(data?.data?.records)
      ? data.data.records
      : Array.isArray(data?.data)
        ? data.data
        : [];
    courses.value = list
      .map(normalizeCourseRow)
      .filter((item) => item.id !== undefined && item.id !== null);
    if (!selectedCourseId.value && courses.value.length) {
      selectedCourseId.value = String(courses.value[0].id);
    }
  } catch (error) {
    console.error("[AdminCms] load courses failed", error);
    console.warn("[AdminCms] courses fallback rendered", error);
  }
};

const loadComments = async (page = commentPage.value) => {
  if (!selectedCourseId.value) {
    comments.value = [];
    commentsTotal.value = 0;
    return;
  }
  commentsLoading.value = true;
  try {
    const { data } = await fetchCourseComments(
      selectedCourseId.value,
      {
        page,
        size: commentPageSize.value,
        keyword: commentKeyword.value.trim() || undefined,
      },
      { silentHttpError: true },
    );
    const payload = data?.data || {};
    comments.value = Array.isArray(payload.items) ? payload.items : [];
    commentsTotal.value = Number(payload.total || 0);
    commentPage.value = Number(payload.page || page);
    commentPageSize.value = Number(payload.size || commentPageSize.value);
  } catch (error) {
    console.error("[AdminCms] load comments failed", error);
    comments.value = [];
    commentsTotal.value = 0;
    console.warn("[AdminCms] comments fallback rendered", error);
  } finally {
    commentsLoading.value = false;
  }
};

const loadRating = async () => {
  if (!selectedCourseId.value) {
    ratingInfo.value = { average: 0, count: 0, userScore: null };
    return;
  }
  ratingLoading.value = true;
  try {
    const { data } = await fetchCourseRating(selectedCourseId.value, {
      silentHttpError: true,
    });
    ratingInfo.value = data?.data || { average: 0, count: 0, userScore: null };
  } catch (error) {
    console.error("[AdminCms] load rating failed", error);
    ratingInfo.value = { average: 0, count: 0, userScore: null };
    console.warn("[AdminCms] rating fallback rendered", error);
  } finally {
    ratingLoading.value = false;
  }
};

const reloadWorkspace = async () => {
  await Promise.all([loadComments(commentPage.value), loadRating()]);
};

const handleCommentSearch = () => {
  clearTimeout(searchTimer.value);
  searchTimer.value = setTimeout(() => {
    commentPage.value = 1;
    loadComments(1);
  }, 280);
};

const handleCommentPageChange = (page) => {
  loadComments(page);
};

const handleDeleteComment = async (comment) => {
  if (!selectedCourseId.value) return;
  const confirmed = await ElMessageBox.confirm(
    t("admin.cmsPage.messages.deleteConfirm"),
    t("admin.cmsPage.comments.delete"),
    {
      confirmButtonText: t("admin.cmsPage.comments.delete"),
      cancelButtonText: t("common.cancel"),
      type: "warning",
      autofocus: false,
    },
  ).catch(() => false);
  if (!confirmed) return;

  deletingCommentId.value = comment.id;
  try {
    await deleteCourseComment(selectedCourseId.value, comment.id);
    notify.success(t("admin.cmsPage.messages.commentDeleted"));
    await loadComments(commentPage.value);
    if (!comments.value.length && commentPage.value > 1) {
      commentPage.value -= 1;
      await loadComments(commentPage.value);
    }
  } catch (error) {
    console.error("[AdminCms] delete comment failed", error);
    notify.error(t("admin.cmsPage.messages.deleteCommentFailed"));
  } finally {
    deletingCommentId.value = null;
  }
};

const loadNoticesList = async () => {
  noticesLoading.value = true;
  try {
    const { data } = await fetchNotices();
    const list = Array.isArray(data?.data)
      ? data.data
      : Array.isArray(data)
        ? data
        : [];
    notices.value = list.slice(0, 6);
  } catch (error) {
    console.error("[AdminCms] load notices failed", error);
    notices.value = [];
  } finally {
    noticesLoading.value = false;
  }
};

const resetNoticeForm = () => {
  noticeForm.title = "";
  noticeForm.content = "";
  noticeForm.priority = "NORMAL";
};

const publishNotice = async () => {
  if (!noticeForm.title.trim() || !noticeForm.content.trim()) {
    notify.warning(t("admin.cmsPage.messages.noticeIncomplete"));
    return;
  }
  publishingNotice.value = true;
  try {
    await addNotice(
      noticeForm.title.trim(),
      noticeForm.content.trim(),
      noticeForm.priority,
    );
    notify.success(t("admin.cmsPage.messages.noticePublished"));
    showNoticeDialog.value = false;
    resetNoticeForm();
    await loadNoticesList();
  } catch (error) {
    console.error("[AdminCms] publish notice failed", error);
    notify.error(t("admin.cmsPage.messages.noticePublishFailed"));
  } finally {
    publishingNotice.value = false;
  }
};

watch(
  selectedCourseId,
  async (courseId, prevCourseId) => {
    if (!courseId) {
      comments.value = [];
      commentsTotal.value = 0;
      ratingInfo.value = { average: 0, count: 0, userScore: null };
      return;
    }
    if (courseId !== prevCourseId) {
      commentPage.value = 1;
      commentKeyword.value = "";
    }
    await reloadWorkspace();
  },
  { immediate: true },
);

watch(showNoticeDialog, (visible) => {
  if (!visible) {
    resetNoticeForm();
  }
});

onMounted(async () => {
  await Promise.all([loadCourses(), loadNoticesList()]);
});

onUnmounted(() => {
  clearTimeout(searchTimer.value);
});
</script>

<style scoped>
.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.summary-card,
.panel-card {
  border-radius: var(--radius-card);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--surface-1);
  box-shadow: var(--shadow-sm);
}

.summary-card {
  padding: 12px 16px;
}

.summary-label,
.panel-kicker,
.field-label,
.course-strip__eyebrow {
  display: inline-flex;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.16em;
  text-transform: uppercase;
  color: rgba(var(--color-primary-rgb), 0.68);
}

.summary-value {
  display: block;
  margin-top: 6px;
  font-family: var(--font-heading);
  font-size: 1.375rem;
  color: var(--color-text);
  line-height: 1.05;
}

.summary-hint {
  margin: 4px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.35;
  font-size: 12px;
}

.workspace-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 12px;
}

.workspace-main,
.workspace-side {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.panel-card {
  padding: 16px;
}

.control-row {
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(0, 1fr) auto;
  gap: 12px;
  align-items: end;
}

.field-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.field-block--wide {
  min-width: 0;
}

.field-block--search {
  min-width: 0;
}

.search-shell {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 44px;
  padding: 0 16px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--surface-2);
}

.search-shell:focus-within {
  border-color: var(--color-primary);
  box-shadow: var(--focus-ring);
}

.search-shell :deep(.el-input__wrapper),
.search-shell :deep(.ep-input__wrapper) {
  background: transparent !important;
  border: none !important;
  box-shadow: none !important;
  padding-inline: 0;
}

.search-input {
  width: 100%;
  border: none;
  outline: 2px solid transparent;
  background: transparent;
  color: var(--color-text);
  font-size: 14px;
}

.course-select {
  width: 100%;
}

.priority-select {
  width: min(100%, 180px);
}

.control-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  justify-content: flex-end;
}

.control-actions > .ghost-btn,
.control-actions > .primary-btn {
  flex: 0 1 auto;
  min-width: 144px;
  white-space: nowrap;
}

.ghost-btn,
.primary-btn,
.danger-text-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 44px;
  padding: 0 16px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  cursor: pointer;
  transition:
    transform var(--transition-fast),
    box-shadow var(--transition-fast),
    border-color var(--transition-fast),
    background var(--transition-fast);
}

.ghost-btn {
  background: var(--surface-2);
  color: var(--color-text-secondary);
}

.primary-btn {
  background: var(--color-primary);
  color: #fff;
  box-shadow: 0 10px 18px rgba(var(--color-primary-rgb), 0.16);
}

.ghost-btn:hover,
.primary-btn:hover,
.danger-text-btn:hover {
  transform: translateY(-1px);
}

.course-strip {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  padding: 12px 16px;
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.04);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
}

.course-strip h2 {
  margin: 8px 0 6px;
  font-family: var(--font-heading);
  color: var(--color-text);
  font-size: 1.35rem;
  line-height: 1.2;
}

.course-strip p {
  margin: 0;
  color: var(--color-text-secondary);
}

.course-status {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 8px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}

.course-status.active {
  background: rgba(95, 122, 99, 0.14);
  color: #2f654d;
}

.course-status.draft {
  background: rgba(96, 120, 138, 0.14);
  color: #315777;
}

.course-status.completed {
  background: rgba(182, 83, 74, 0.14);
  color: #9d3b24;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: flex-start;
}

.workspace-side .panel-head .ghost-btn,
.workspace-side .panel-head .primary-btn {
  flex-shrink: 0;
  white-space: nowrap;
  min-height: 36px;
  padding: 0 12px;
}

.panel-head h3 {
  margin: 4px 0 0;
  font-family: var(--font-heading);
  color: var(--color-text);
  font-size: 1.1rem;
  line-height: 1.22;
}

.panel-head p {
  margin: 4px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.4;
  font-size: 12px;
}

.counter-pill {
  display: inline-flex;
  align-items: center;
  padding: 8px 12px;
  border-radius: 999px;
  background: rgba(36, 65, 91, 0.08);
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 700;
}

.comment-stack {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 12px;
}

.comment-empty-state,
.comment-stack :deep(.el-empty) {
  min-height: 160px;
  padding: 24px 20px;
  border-radius: var(--radius-card);
  border: 1px dashed rgba(var(--color-primary-rgb), 0.16);
  background: var(--surface-2);
}

.comment-empty-state {
  display: grid;
  place-items: center;
  align-content: center;
  text-align: center;
}

.comment-empty-state__icon {
  width: 56px;
  height: 56px;
  border-radius: var(--radius-md);
  border: 1px solid rgba(var(--color-primary-rgb), 0.16);
  background: var(--color-primary-soft);
}

.comment-empty-state strong {
  margin-top: 16px;
  color: var(--color-text);
  font-size: 1.08rem;
}

.comment-empty-state p {
  max-width: 34rem;
  margin: 8px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.7;
}

.comment-stack :deep(.el-empty__image) {
  width: 96px;
  height: 72px;
}

.comment-stack :deep(.el-empty__image svg) {
  width: 100%;
  height: 100%;
  opacity: 0.62;
}

.comment-stack :deep(.el-empty__description) {
  margin-top: 14px;
  color: var(--color-text-secondary);
  font-size: 14px;
}

.comment-card {
  display: grid;
  grid-template-columns: 44px minmax(0, 1fr);
  gap: 16px;
  padding: 12px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  background: var(--surface-2);
}

.comment-avatar {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: var(--radius-md);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 700;
}

.comment-body {
  min-width: 0;
}

.comment-topline {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
}

.comment-author {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.comment-author strong {
  color: var(--color-text);
}

.comment-author span,
.comment-meta {
  color: var(--color-text-muted);
  font-size: 12px;
}

.comment-content {
  margin: 10px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.comment-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 10px;
}

.danger-text-btn {
  min-height: 40px;
  padding: 0 12px;
  border-color: rgba(182, 83, 74, 0.18);
  background: rgba(255, 245, 244, 0.92);
  color: #9d3b24;
}

.pagination-wrapper {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.rating-hero {
  display: flex;
  gap: 16px;
  align-items: center;
  padding: 12px 16px;
  margin-top: 12px;
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.06);
}

.rating-score {
  display: flex;
  flex-direction: column;
  min-width: 88px;
}

.rating-score strong {
  font-family: var(--font-heading);
  font-size: 2rem;
  line-height: 1;
  color: var(--color-text);
}

.rating-score span,
.rating-copy p {
  color: var(--color-text-secondary);
  margin: 0;
}

.rating-copy {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.rating-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  margin-top: 10px;
}

.rating-chip {
  padding: 12px;
  border-radius: var(--radius-base);
  background: var(--surface-2);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
}

.rating-chip__label {
  display: block;
  color: var(--color-text-muted);
  font-size: 12px;
  margin-bottom: 8px;
}

.rating-chip strong {
  font-family: var(--font-heading);
  font-size: 1.1rem;
  color: var(--color-text);
}

.notice-stack {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 12px;
}

.notice-item {
  padding: 12px;
  border-radius: var(--radius-base);
  background: var(--surface-2);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
}

.notice-item__meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
  margin-bottom: 8px;
}

.notice-priority {
  display: inline-flex;
  align-items: center;
  padding: 4px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}

.notice-priority.high {
  background: rgba(182, 83, 74, 0.14);
  color: #9d3b24;
}

.notice-priority.normal {
  background: rgba(95, 122, 99, 0.14);
  color: #2f654d;
}

.notice-time {
  color: var(--color-text-muted);
  font-size: 12px;
}

.notice-title {
  display: block;
  color: var(--color-text);
}

.notice-content {
  margin: 8px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.7;
}

[data-theme="dark"] .summary-card,
[data-theme="dark"] .panel-card,
[data-theme="dark"] .search-shell,
[data-theme="dark"] .comment-card,
[data-theme="dark"] .rating-chip,
[data-theme="dark"] .notice-item {
  background: rgba(28, 34, 41, 0.96);
  border-color: rgba(132, 169, 224, 0.12);
}

[data-theme="dark"] .summary-hint,
[data-theme="dark"] .panel-head p,
[data-theme="dark"] .course-strip p,
[data-theme="dark"] .comment-author span,
[data-theme="dark"] .comment-meta,
[data-theme="dark"] .notice-content,
[data-theme="dark"] .notice-time,
[data-theme="dark"] .rating-copy p,
[data-theme="dark"] .rating-chip__label {
  color: rgba(201, 217, 235, 0.74);
}

@media (max-width: 1200px) {
  .workspace-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 1024px) {
  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .control-row {
    grid-template-columns: 1fr;
  }

  .control-actions {
    justify-content: flex-start;
  }
}

@media (max-width: 768px) {
  .summary-grid,
  .rating-grid {
    grid-template-columns: 1fr;
  }

  .course-strip,
  .panel-head,
  .comment-topline,
  .notice-item__meta {
    flex-direction: column;
    align-items: stretch;
  }

  .comment-card {
    grid-template-columns: 1fr;
  }

  .comment-avatar {
    width: 40px;
    height: 40px;
  }

  .control-actions {
    width: 100%;
  }

  .control-actions > .ghost-btn,
  .control-actions > .primary-btn {
    width: 100%;
    min-width: 0;
    flex: 1 1 100%;
    white-space: normal;
  }
}

@media (forced-colors: active) {
  .summary-card,
  .panel-card,
  .search-shell,
  .comment-card,
  .rating-chip,
  .notice-item,
  .ghost-btn,
  .primary-btn,
  .danger-text-btn {
    forced-color-adjust: auto;
    border-color: CanvasText !important;
    background: Canvas !important;
    color: CanvasText !important;
  }
}
</style>
