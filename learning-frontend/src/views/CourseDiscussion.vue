<template>
  <div class="discussion-page system-page">
    <section class="discussion-hero system-card">
      <div class="hero-copy">
        <span class="hero-eyebrow">{{
          t("courseDiscussionPage.hero.kicker")
        }}</span>
        <h1 class="hero-title">
          {{ courseName || t("courseDiscussionPage.hero.fallbackTitle") }}
        </h1>
        <p class="hero-sub">{{ t("courseDiscussionPage.hero.subtitle") }}</p>
      </div>
      <div class="hero-actions">
        <router-link :to="`/course/${courseId}`" class="back-btn">{{
          t("courseDiscussionPage.actions.backToCourse")
        }}</router-link>
      </div>
    </section>

    <div class="discussion-layout">
      <section class="system-card compose-card">
        <div class="compose-header">
          <div class="user-avatar">{{ userInitial }}</div>
          <div class="compose-body">
            <el-input
              v-model="newComment"
              type="textarea"
              class="compose-input"
              :aria-label="t('courseDiscussionPage.compose.placeholder')"
              :placeholder="t('courseDiscussionPage.compose.placeholder')"
              :autosize="{ minRows: 4, maxRows: 8 }"
              maxlength="500"
            />
            <p class="compose-tip">
              {{ t("courseDiscussionPage.compose.tip") }}
              {{ t("resourceStudyPage.evidence.draftSaved") }}
            </p>
          </div>
        </div>
        <div class="compose-footer">
          <span
            class="char-count"
            :class="{ 'is-near-limit': newComment.length > 420 }"
          >
            {{
              t("courseDiscussionPage.compose.count", {
                count: newComment.length,
              })
            }}
          </span>
          <button
            type="button"
            class="post-btn"
            :disabled="!newComment.trim() || posting || writeUncertain"
            @click="postComment"
          >
            {{
              posting
                ? t("courseDiscussionPage.actions.posting")
                : t("courseDiscussionPage.actions.post")
            }}
          </button>
        </div>
      </section>

      <section class="system-card comments-card">
        <div class="comments-toolbar">
          <div class="search-wrap">
            <Search :size="16" class="search-icon" />
            <el-input
              v-model="keyword"
              class="search-input"
              :aria-label="t('courseDiscussionPage.search.placeholder')"
              :placeholder="t('courseDiscussionPage.search.placeholder')"
              clearable
              @keydown.enter="loadComments(1)"
            />
          </div>
          <button type="button" class="refresh-btn" @click="loadComments(1)">
            {{ t("courseDiscussionPage.actions.refresh") }}
          </button>
        </div>

        <div v-if="loading" class="loading-list">
          <div v-for="i in 5" :key="i" class="skeleton-row"></div>
        </div>

        <div v-else-if="loadError" class="empty-state empty-state--error">
          <MessageSquare :size="40" />
          <h3>{{ t("courseDiscussionPage.errorTitle") }}</h3>
          <p>{{ t("courseDiscussionPage.errorDescription") }}</p>
          <button
            type="button"
            class="empty-action"
            @click="loadComments(page)"
          >
            {{ t("courseDiscussionPage.actions.retry") }}
          </button>
        </div>

        <div v-else-if="!comments.length" class="empty-state">
          <MessageSquare :size="40" />
          <h3>
            {{
              keyword.trim()
                ? t("courseDiscussionPage.emptySearchTitle")
                : t("courseDiscussionPage.emptyTitle")
            }}
          </h3>
          <p>{{ t("courseDiscussionPage.empty") }}</p>
          <div v-if="!keyword.trim()" class="starter-list">
            <button
              v-for="topic in starterTopics"
              :key="topic"
              type="button"
              class="starter-topic"
              @click="newComment = topic"
            >
              {{ topic }}
            </button>
          </div>
        </div>

        <div v-else ref="commentsList" class="comments-list">
          <article
            v-for="(comment, index) in comments"
            :key="comment.id"
            class="comment-card"
            :class="{
              'is-search-target': String(comment.id) === targetCommentId,
            }"
            :data-comment-id="comment.id"
            tabindex="-1"
            :style="{ animationDelay: `${index * 0.04}s` }"
          >
            <div class="comment-meta">
              <div class="comment-avatar">
                {{ (comment.username || "U").charAt(0).toUpperCase() }}
              </div>
              <div class="comment-info">
                <span class="comment-author">{{
                  comment.username ||
                  t("courseDiscussionPage.fallbacks.anonymous")
                }}</span>
                <span class="comment-time">{{
                  formatTime(comment.createdAt)
                }}</span>
              </div>
              <div class="comment-actions-right">
                <button
                  type="button"
                  class="like-btn"
                  :class="{ liked: comment.isLiked }"
                  :aria-label="t('courseDiscussionPage.actions.like')"
                  :disabled="pendingComments.has(String(comment.id))"
                  :aria-pressed="Boolean(comment.isLiked)"
                  @click="toggleLike(comment)"
                >
                  <Heart
                    :size="14"
                    :fill="comment.isLiked ? 'currentColor' : 'none'"
                  />
                  <span>{{ comment.likes || 0 }}</span>
                </button>
                <button
                  v-if="canDelete(comment)"
                  type="button"
                  class="delete-btn"
                  :aria-label="t('courseDiscussionPage.actions.delete')"
                  :disabled="pendingComments.has(String(comment.id))"
                  @click="deleteComment(comment)"
                >
                  <Trash2 :size="14" />
                </button>
              </div>
            </div>
            <p class="comment-body">{{ comment.content }}</p>
          </article>
        </div>

        <div v-if="totalPages > 1" class="pagination">
          <button
            type="button"
            class="page-btn"
            :disabled="page <= 1"
            @click="loadComments(page - 1)"
          >
            {{ t("courseDiscussionPage.actions.prevPage") }}
          </button>
          <span class="page-info">{{ page }} / {{ totalPages }}</span>
          <button
            type="button"
            class="page-btn"
            :disabled="page >= totalPages"
            @click="loadComments(page + 1)"
          >
            {{ t("courseDiscussionPage.actions.nextPage") }}
          </button>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useRoute, onBeforeRouteLeave, onBeforeRouteUpdate } from "vue-router";
import { useAuthStore } from "@/store/auth";
import { Heart, Search, Trash2, MessageSquare } from "lucide-vue-next";
import { ElInput, ElMessage, ElMessageBox } from "element-plus";
import http from "@/api/http";
import dayjs from "dayjs";

const route = useRoute();
const auth = useAuthStore();
const { t } = useI18n();
const message = ElMessage;
let confirmationActive = false;
const closeConfirmation = () => {
  if (confirmationActive) {
    confirmationActive = false;
    ElMessageBox.close();
  }
};
const confirmAction = async (content) => {
  closeConfirmation();
  confirmationActive = true;
  try {
    await ElMessageBox.confirm(content, "", {
      confirmButtonText: t("resourceStudyPage.evidence.confirm"),
      cancelButtonText: t("resourceStudyPage.evidence.cancel"),
      autofocus: false,
      customClass: "discussion-confirm-box",
    });
    confirmationActive = false;
    return true;
  } catch {
    confirmationActive = false;
    return false;
  }
};

const courseId = computed(() => route.params.id);
const accountScope = computed(() => {
  const id = auth.profile?.id ?? auth.profile?.userId;
  return auth.token && id != null
    ? `${id}:${auth.profile?.role || ""}:${auth.accountRevision ?? 0}`
    : "";
});
const queryText = (value) => (typeof value === "string" ? value : "");
const targetCommentId = computed(() => queryText(route.query.commentId));
const userInitial = computed(() =>
  (auth.profile?.nickname || auth.profile?.username || "U")
    .charAt(0)
    .toUpperCase(),
);

const courseName = ref("");
const comments = ref([]);
const commentsList = ref(null);
const newComment = ref("");
const draftKey = computed(() =>
  accountScope.value
    ? `learning:discussion:${auth.profile?.id ?? auth.profile?.userId}:${courseId.value}`
    : "",
);
let activeDraftKey = "";
const draftPersistFailed = ref(false);
const persistDraft = () => {
  if (!activeDraftKey) return;
  try {
    if (newComment.value)
      localStorage.setItem(activeDraftKey, newComment.value);
    else localStorage.removeItem(activeDraftKey);
    draftPersistFailed.value = false;
  } catch {
    draftPersistFailed.value = true;
    /* Draft stays in the current editor. */
  }
};
watch(newComment, persistDraft, { flush: "sync" });
const protectUnsavedDraft = () =>
  !draftPersistFailed.value ||
  !newComment.value.trim() ||
  confirmAction(t("resourceStudyPage.evidence.leaveDraft"));
onBeforeRouteLeave(protectUnsavedDraft);
onBeforeRouteUpdate(protectUnsavedDraft);
const protectUnload = (event) => {
  if (draftPersistFailed.value && newComment.value.trim()) {
    event.preventDefault();
    event.returnValue = "";
  }
};
window.addEventListener("beforeunload", protectUnload);
const keyword = ref("");
const loading = ref(false);
const posting = ref(false);
const writeUncertain = ref(false);
const loadError = ref(false);
const page = ref(1);
const total = ref(0);
const pendingComments = ref(new Set());
let scopeRevision = 0;
let commentsRevision = 0;
let scopeController;
let commentsController;
let disposed = false;
const currentScope = () => scopeRevision;
const isCurrent = (revision) =>
  !disposed && revision === scopeRevision && Boolean(accountScope.value);
const PAGE_SIZE = 15;
const totalPages = computed(() => Math.ceil(total.value / PAGE_SIZE));
const starterTopics = computed(() => [
  t("courseDiscussionPage.starters.pace"),
  t("courseDiscussionPage.starters.resource"),
  t("courseDiscussionPage.starters.quiz"),
]);

const formatTime = (t) => (t ? dayjs(t).format("MM-DD HH:mm") : "");

const canDelete = (comment) => {
  const uid = auth.profile?.id || auth.user?.id;
  return (
    uid && (String(uid) === String(comment.userId) || auth.hasRole?.("ADMIN"))
  );
};

const loadCourseName = async (revision) => {
  try {
    const { data } = await http.get(`/api/courses/${courseId.value}`, {
      signal: scopeController.signal,
      silentHttpError: true,
    });
    if (!isCurrent(revision)) return;
    courseName.value = data?.data?.course?.title || data?.data?.title || "";
  } catch {
    /* ignore */
  }
};

const loadComments = async (p = 1) => {
  if (!accountScope.value || disposed) return;
  const revision = currentScope();
  const requestRevision = ++commentsRevision;
  commentsController?.abort();
  commentsController = new globalThis.AbortController();
  const signal = commentsController.signal;
  const isLatest = () =>
    isCurrent(revision) && requestRevision === commentsRevision;
  page.value = p;
  loading.value = true;
  loadError.value = false;
  try {
    const params = { page: p, size: PAGE_SIZE };
    if (keyword.value.trim()) params.keyword = keyword.value.trim();
    const { data } = await http.get(`/api/courses/${courseId.value}/comments`, {
      params,
      signal,
      silentHttpError: true,
    });
    if (!isLatest()) return;
    const result = data?.data || {};
    comments.value = Array.isArray(result.items) ? result.items : [];
    writeUncertain.value = false;
    total.value = result.total || 0;
    loading.value = false;
    await nextTick();
    if (!isLatest() || !targetCommentId.value) return;
    const target = Array.from(commentsList.value?.children || []).find(
      (element) => element.dataset.commentId === targetCommentId.value,
    );
    if (target) {
      target.focus({ preventScroll: true });
      target.scrollIntoView({ block: "center", behavior: "instant" });
    }
  } catch (e) {
    if (!isLatest() || signal.aborted) return;
    comments.value = [];
    total.value = 0;
    loadError.value = true;
    console.warn("[CourseDiscussion] comments load failed", e);
  } finally {
    if (isLatest()) loading.value = false;
  }
};

const postComment = async () => {
  const content = newComment.value.trim();
  if (!content || posting.value || !accountScope.value) return;
  const revision = currentScope();
  posting.value = true;
  try {
    await http.post(
      `/api/courses/${courseId.value}/comments`,
      { content },
      {
        signal: scopeController.signal,
        silentHttpError: true,
      },
    );
    if (!isCurrent(revision)) return;
    if (newComment.value.trim() === content) newComment.value = "";
    message.success(t("courseDiscussionPage.messages.postSuccess"));
    await loadComments(1);
  } catch (e) {
    if (!isCurrent(revision)) return;
    writeUncertain.value = true;
    await loadComments(1);
    if (!isCurrent(revision)) return;
    const existing = comments.value.some(
      (c) =>
        String(c.userId) === String(auth.profile?.id ?? auth.profile?.userId) &&
        c.content === content,
    );
    if (existing && newComment.value.trim() === content) newComment.value = "";
    message.error(
      e?.response?.data?.msg || t("courseDiscussionPage.messages.postFailed"),
    );
  } finally {
    if (isCurrent(revision)) posting.value = false;
  }
};

const toggleLike = async (comment) => {
  const id = String(comment.id);
  if (!accountScope.value || pendingComments.value.has(id)) return;
  const revision = currentScope();
  const config = { signal: scopeController.signal, silentHttpError: true };
  pendingComments.value.add(id);
  try {
    const { data } = comment.isLiked
      ? await http.delete(`/api/comments/${comment.id}/like`, config)
      : await http.post(`/api/comments/${comment.id}/like`, undefined, config);
    if (!isCurrent(revision)) return;
    comment.isLiked = Boolean(data?.data?.liked);
    comment.likes = Math.max(0, Number(data?.data?.likes) || 0);
    await loadComments(page.value);
  } catch {
    if (isCurrent(revision)) {
      message.error(t("resourceStudyPage.evidence.unconfirmed"));
      await loadComments(page.value);
    }
  } finally {
    if (isCurrent(revision)) pendingComments.value.delete(id);
  }
};

const deleteComment = async (comment) => {
  const id = String(comment.id);
  if (!accountScope.value || pendingComments.value.has(id)) return;
  const revision = currentScope();
  if (!(await confirmAction(t("courseDiscussionPage.messages.deleteConfirm"))))
    return;
  if (!isCurrent(revision) || pendingComments.value.has(id)) return;
  pendingComments.value.add(id);
  try {
    await http.delete(`/api/courses/${courseId.value}/comments/${comment.id}`, {
      signal: scopeController.signal,
      silentHttpError: true,
    });
    if (!isCurrent(revision)) return;
    message.success(t("courseDiscussionPage.messages.deleted"));
    await loadComments(page.value);
  } catch {
    if (!isCurrent(revision)) return;
    message.error(t("courseDiscussionPage.messages.deleteFailed"));
  } finally {
    if (isCurrent(revision)) pendingComments.value.delete(id);
  }
};

watch(
  [accountScope, courseId, () => route.query.keyword, targetCommentId],
  (values, previous) => {
    closeConfirmation();
    scopeRevision++;
    commentsRevision++;
    scopeController?.abort();
    commentsController?.abort();
    scopeController = new globalThis.AbortController();
    comments.value = [];
    total.value = 0;
    page.value = 1;
    loading.value = false;
    loadError.value = false;
    posting.value = false;
    writeUncertain.value = false;
    pendingComments.value = new Set();
    keyword.value = queryText(route.query.keyword);
    if (values[0] !== previous?.[0] || values[1] !== previous?.[1]) {
      courseName.value = "";
      persistDraft();
      activeDraftKey = draftKey.value;
      try {
        newComment.value = activeDraftKey
          ? localStorage.getItem(activeDraftKey) || ""
          : "";
      } catch {
        newComment.value = "";
      }
    }
    if (!accountScope.value || !courseId.value) return;
    void loadCourseName(currentScope());
    void loadComments(1);
  },
  { immediate: true, flush: "sync" },
);

onBeforeUnmount(() => {
  persistDraft();
  closeConfirmation();
  window.removeEventListener("beforeunload", protectUnload);
  disposed = true;
  scopeRevision++;
  scopeController?.abort();
  commentsController?.abort();
});
</script>

<style scoped>
.discussion-page {
  max-width: 1280px;
  margin: auto;
  display: flex;
  flex-direction: column;
  gap: 24px;
  color: var(--text-primary);
  font-size: 1rem;
  line-height: 1.6;
}
.discussion-hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;
  padding: 0 0 24px;
  border-bottom: 1px solid var(--border-light);
  background: transparent;
}
.hero-eyebrow {
  color: var(--color-seal);
  font-size: var(--font-size-xs);
  font-weight: 600;
}
.hero-title {
  margin: 8px 0;
  font-family: var(--font-serif);
  font-size: 1.875rem;
  font-weight: 600;
  letter-spacing: -0.015em;
  line-height: 1.3;
  overflow-wrap: anywhere;
  text-wrap: balance;
}
.hero-sub,
.compose-tip,
.char-count,
.comment-time,
.page-info {
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}
.discussion-layout {
  display: flex;
  flex-direction: column;
  gap: 24px;
}
.compose-card,
.comments-card {
  background: var(--surface-1);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-card);
  padding: 24px;
  box-shadow: var(--shadow-1);
}
.compose-header {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}
.compose-body {
  flex: 1;
  min-width: 0;
}
.compose-input {
  width: 100%;
  font-size: 1rem;
  line-height: 1.6;
}
.user-avatar,
.comment-avatar {
  width: 2.5rem;
  height: 2.5rem;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  border-radius: 50%;
  background: var(--surface-2);
  color: var(--text-primary);
}
.compose-footer,
.comments-toolbar,
.comment-meta,
.comment-actions-right,
.pagination {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}
.compose-footer {
  justify-content: space-between;
  margin-top: 16px;
}
.comments-toolbar {
  margin-bottom: 20px;
}
.search-wrap {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 160px;
}
.search-input {
  width: 100%;
  min-width: 0;
  font-size: 1rem;
}
.search-input :deep(input) {
  font-size: inherit;
  line-height: 1.6;
}
.comment-card {
  padding: 20px 0;
  border-bottom: 1px solid var(--border-light);
}
.comment-info {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.comment-actions-right {
  margin-left: auto;
}
.comment-body {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  line-height: 1.7;
}
.comment-author {
  font-weight: 600;
  overflow-wrap: anywhere;
}
.empty-state,
.loading-list {
  padding: 32px 0;
}
.starter-list {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}
.pagination {
  justify-content: center;
  margin-top: 20px;
}
button,
.back-btn {
  min-height: 44px;
  min-width: 44px;
  padding: 10px 16px;
  border: 1px solid var(--border-medium);
  border-radius: 10px;
  color: var(--primary);
  background: var(--surface-1);
  font: inherit;
  cursor: pointer;
  text-decoration: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  max-width: 100%;
  white-space: normal;
  overflow-wrap: anywhere;
}
.post-btn {
  background: var(--primary);
  color: var(--text-inverse);
  border-color: var(--primary);
}
button:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
button:focus-visible,
a:focus-visible {
  outline: 3px solid var(--primary);
  outline-offset: 3px;
}
.is-search-target {
  outline: 3px solid var(--primary);
  outline-offset: 3px;
}
/* Confirmation dialog is teleported; keep these rules tied to this page. */
:global(body:has(.discussion-page) .discussion-confirm-box .el-message-box__message) {
  font-size: 1.05rem;
  line-height: 1.5;
  overflow-wrap: anywhere;
}
:global(body:has(.discussion-page) .discussion-confirm-box .el-button) {
  height: auto;
  min-height: 44px;
  max-width: 100%;
  font-size: 1rem;
  line-height: 1.5;
  white-space: normal;
  overflow-wrap: anywhere;
}
:global(body:has(.discussion-page) .discussion-confirm-box .el-message-box__btns) {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 12px;
}
@media (max-width: 600px) {
  .compose-card,
  .comments-card {
    padding: 16px;
  }
  .user-avatar {
    display: none;
  }
  .hero-title {
    font-size: 1.5rem;
  }
}
@media (forced-colors: active) {
  .compose-card,
  .comments-card {
    border: 1px solid CanvasText;
  }
}
@media (prefers-reduced-motion: reduce) {
  *,
  *::before,
  *::after {
    animation: none !important;
    transition: none !important;
  }
}
</style>
