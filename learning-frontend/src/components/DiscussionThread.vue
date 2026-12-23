<template>
  <div class="discussion-thread" v-if="comments.length > 0 || showInput">
    <!-- 评论输入框 -->
    <div v-if="showInput" class="comment-input-section">
      <div class="input-wrapper">
        <div class="avatar">
          {{ displayUser?.charAt(0) || "U" }}
        </div>
        <div class="input-container">
          <el-input
            v-model="newComment"
            :placeholder="commentPlaceholder"
            type="textarea"
            :rows="2"
            @keydown.ctrl.enter="submitComment"
          />
          <div class="input-actions">
            <button
              type="button"
              v-if="replyTo"
              class="cancel-reply"
              @click="cancelReply"
            >
              {{ t("sharedComponents.discussionThread.cancelReply") }}
            </button>
            <button
              type="button"
              class="btn btn-primary"
              :disabled="!newComment.trim()"
              @click="submitComment"
            >
              {{ t("sharedComponents.discussionThread.publish") }}
            </button>
          </div>
        </div>
      </div>
    </div>

    <!-- 评论列表 -->
    <div class="comments-list">
      <div
        v-for="comment in sortedComments"
        :key="comment.id"
        class="comment-item"
      >
        <!-- 主评论 -->
        <div class="comment-main">
          <div class="avatar">
            {{ comment.username?.charAt(0) || "U" }}
          </div>
          <div class="comment-body">
            <div class="comment-header">
              <span class="username">{{ comment.username }}</span>
              <span class="time">{{ formatTime(comment.createdAt) }}</span>
            </div>
            <div class="comment-content">{{ comment.content }}</div>
            <div class="comment-actions">
              <button
                type="button"
                class="action-btn"
                :class="{ liked: comment.isLiked }"
                @click="toggleLike(comment)"
              >
                <Heart
                  :size="16"
                  :fill="comment.isLiked ? 'currentColor' : 'none'"
                />
                <span v-if="comment.likes > 0">{{ comment.likes }}</span>
              </button>
              <button
                type="button"
                class="action-btn"
                @click="setReplyTo(comment)"
              >
                <MessageCircle :size="16" />
                {{ t("sharedComponents.discussionThread.reply") }}
              </button>
            </div>

            <!-- 回复列表 -->
            <div
              v-if="comment.replies && comment.replies.length > 0"
              class="replies-list"
            >
              <div
                v-for="reply in comment.replies"
                :key="reply.id"
                class="reply-item"
              >
                <div class="avatar small">
                  {{ reply.username?.charAt(0) || "U" }}
                </div>
                <div class="reply-body">
                  <div class="reply-header">
                    <span class="username">{{ reply.username }}</span>
                    <span v-if="reply.replyToUsername" class="reply-to">
                      {{
                        t("sharedComponents.discussionThread.replyTo", {
                          username: reply.replyToUsername,
                        })
                      }}
                    </span>
                    <span class="time">{{ formatTime(reply.createdAt) }}</span>
                  </div>
                  <div class="reply-content">{{ reply.content }}</div>
                  <div class="comment-actions">
                    <button
                      type="button"
                      class="action-btn"
                      :class="{ liked: reply.isLiked }"
                      @click="toggleLike(reply)"
                    >
                      <Heart
                        :size="14"
                        :fill="reply.isLiked ? 'currentColor' : 'none'"
                      />
                      <span v-if="reply.likes > 0">{{ reply.likes }}</span>
                    </button>
                    <button
                      type="button"
                      class="action-btn"
                      @click="setReplyTo(reply, comment)"
                    >
                      <MessageCircle :size="14" />
                      {{ t("sharedComponents.discussionThread.reply") }}
                    </button>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 加载更多 -->
    <div v-if="hasMore" class="load-more">
      <button
        type="button"
        class="btn btn-outline"
        @click="loadMore"
        :disabled="loading"
      >
        {{
          loading
            ? t("sharedComponents.discussionThread.loading")
            : t("sharedComponents.discussionThread.loadMore")
        }}
      </button>
    </div>
  </div>
</template>

<script setup>
import { ref, computed } from "vue";
import { Heart, MessageCircle } from "lucide-vue-next";
import { useI18n } from "vue-i18n";
import http from "@/api/http";
import notify from "@/utils/notify";

const props = defineProps({
  courseId: { type: [String, Number], required: true },
  chapterId: { type: [String, Number], default: null },
  showInput: { type: Boolean, default: true },
  currentUser: { type: String, default: "" },
});

const emit = defineEmits(["comment-added"]);
const { t, locale } = useI18n();

const comments = ref([]);
const newComment = ref("");
const replyTo = ref(null);
const parentComment = ref(null);
const loading = ref(false);
const hasMore = ref(false);
const page = ref(1);
const displayUser = computed(
  () => props.currentUser || t("sharedComponents.discussionThread.defaultUser"),
);
const commentPlaceholder = computed(() =>
  replyTo.value
    ? t("sharedComponents.discussionThread.replyPlaceholder", {
        username: replyTo.value.username,
      })
    : t("sharedComponents.discussionThread.placeholder"),
);

const sortedComments = computed(() => {
  return [...comments.value].sort((a, b) => {
    // 先按点赞数，再按时间
    if (b.likes !== a.likes) return b.likes - a.likes;
    return new Date(b.createdAt) - new Date(a.createdAt);
  });
});

const normalizeComment = (comment, extra = {}) => ({
  ...comment,
  ...extra,
  likes: Number(comment?.likes) || 0,
  isLiked: Boolean(comment?.isLiked),
  replies: Array.isArray(comment?.replies)
    ? comment.replies.map((reply) => normalizeComment(reply))
    : extra.replies || [],
});

const formatTime = (dateStr) => {
  if (!dateStr) return "";
  const date = new Date(dateStr);
  const now = new Date();
  const diff = (now - date) / 1000;

  if (diff < 60) return t("sharedComponents.discussionThread.justNow");
  if (diff < 3600)
    return t("sharedComponents.discussionThread.minutesAgo", {
      count: Math.floor(diff / 60),
    });
  if (diff < 86400)
    return t("sharedComponents.discussionThread.hoursAgo", {
      count: Math.floor(diff / 3600),
    });
  if (diff < 604800)
    return t("sharedComponents.discussionThread.daysAgo", {
      count: Math.floor(diff / 86400),
    });
  return date.toLocaleDateString(locale.value === "zh-CN" ? "zh-CN" : "en-US");
};

const setReplyTo = (comment, parent = null) => {
  replyTo.value = comment;
  parentComment.value = parent || comment;
  // 聚焦输入框
};

const cancelReply = () => {
  replyTo.value = null;
  parentComment.value = null;
};

const submitComment = async () => {
  if (!newComment.value.trim()) return;

  try {
    const payload = {
      content: newComment.value,
      courseId: props.courseId,
      chapterId: props.chapterId,
      parentId: parentComment.value?.id || null,
    };

    const { data } = await http.post(
      `/api/cms/courses/${props.courseId}/comments`,
      payload,
    );
    const createdComment = normalizeComment(data.data);

    if (parentComment.value) {
      // 添加为回复
      const parent = comments.value.find(
        (c) => c.id === parentComment.value.id,
      );
      if (parent) {
        if (!parent.replies) parent.replies = [];
        parent.replies.push(
          normalizeComment(createdComment, {
            replyToUsername: replyTo.value?.username,
          }),
        );
      }
    } else {
      // 添加为主评论
      comments.value.unshift(normalizeComment(createdComment));
    }

    emit("comment-added", createdComment);
    newComment.value = "";
    cancelReply();
  } catch (err) {
    console.error("[DiscussionThread] submit failed:", err);
    notify.error(t("sharedComponents.discussionThread.submitFailed"));
  }
};

const toggleLike = async (comment) => {
  try {
    if (comment.isLiked) {
      const { data } = await http.delete(`/api/comments/${comment.id}/like`);
      comment.likes = Number(data.data?.likes) || 0;
      comment.isLiked = Boolean(data.data?.liked);
    } else {
      const { data } = await http.post(`/api/comments/${comment.id}/like`);
      comment.likes = Number(data.data?.likes) || 0;
      comment.isLiked = Boolean(data.data?.liked);
    }
  } catch (err) {
    console.error("[DiscussionThread] like failed:", err);
    notify.error(t("sharedComponents.discussionThread.likeFailed"));
  }
};

const loadMore = async () => {
  page.value++;
  await loadComments(true);
};

const loadComments = async (append = false) => {
  loading.value = true;
  try {
    const params = {
      page: page.value,
      size: 10,
    };
    if (props.chapterId) params.chapterId = props.chapterId;

    const { data } = await http.get(
      `/api/cms/courses/${props.courseId}/comments`,
      { params },
    );

    const items = (data.data?.items || []).map((comment) =>
      normalizeComment(comment),
    );

    if (append) {
      comments.value.push(...items);
    } else {
      comments.value = items;
    }

    hasMore.value = items.length >= 10;
  } catch (err) {
    console.error("[DiscussionThread] load failed:", err);
    notify.error(t("sharedComponents.discussionThread.loadFailed"));
  } finally {
    loading.value = false;
  }
};

// 初始加载
loadComments();
</script>

<style scoped>
.discussion-thread {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* 输入区域 */
.comment-input-section {
  background: var(--surface-1);
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.05);
}

.input-wrapper {
  display: flex;
  gap: 12px;
}

.avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: var(--gradient-hero);
  display: grid;
  place-items: center;
  color: white;
  font-weight: 600;
  flex-shrink: 0;
}

.avatar.small {
  width: 32px;
  height: 32px;
  font-size: 0.85rem;
}

.input-container {
  flex: 1;
}

.input-container :deep(.el-textarea__inner),
.input-container :deep(.ep-textarea__inner) {
  width: 100%;
  padding: 12px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  resize: none;
  font-size: 0.9rem;
  font-family: inherit;
  box-shadow: none;
}

.input-container :deep(.el-textarea__inner:focus),
.input-container :deep(.ep-textarea__inner:focus) {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px rgba(var(--color-primary-rgb), 0.08);
}

.input-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 8px;
}

.cancel-reply {
  background: none;
  border: none;
  color: var(--color-muted);
  cursor: pointer;
  font-size: 0.85rem;
}

/* 评论列表 */
.comment-item {
  background: var(--surface-1);
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.05);
}

.comment-main {
  display: flex;
  gap: 12px;
}

.comment-body {
  flex: 1;
  min-width: 0;
}

.comment-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.username {
  font-weight: 600;
  font-size: 0.9rem;
}

.time {
  font-size: 0.8rem;
  color: var(--color-muted);
}

.comment-content {
  font-size: 0.95rem;
  line-height: 1.6;
  color: var(--color-text);
  margin-bottom: 8px;
}

.comment-actions {
  display: flex;
  gap: 16px;
}

.action-btn {
  display: flex;
  align-items: center;
  gap: 4px;
  background: none;
  border: none;
  color: var(--color-muted);
  cursor: pointer;
  font-size: 0.85rem;
  padding: 4px 8px;
  border-radius: 6px;
  transition:
    background 0.2s,
    color 0.2s;
}

.action-btn:hover {
  background: var(--surface-2);
  color: var(--color-text);
}

.action-btn.liked {
  color: #ef4444;
}

/* 回复列表 */
.replies-list {
  margin-top: 16px;
  padding-left: 16px;
  border-left: 2px solid #e5e7eb;
}

.reply-item {
  display: flex;
  gap: 10px;
  padding: 12px 0;
}

.reply-item:not(:last-child) {
  border-bottom: 1px solid #f3f4f6;
}

.reply-body {
  flex: 1;
  min-width: 0;
}

.reply-header {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
  flex-wrap: wrap;
}

.reply-to {
  font-size: 0.8rem;
  color: var(--color-primary);
}

.reply-content {
  font-size: 0.9rem;
  line-height: 1.5;
  margin-bottom: 6px;
}

/* 加载更多 */
.load-more {
  text-align: center;
}

/* 按钮 */
.btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 16px;
  border: none;
  border-radius: 8px;
  font-size: 0.85rem;
  cursor: pointer;
  transition:
    opacity 0.2s,
    background 0.2s,
    color 0.2s;
}

.btn-primary {
  background: var(--gradient-primary);
  color: white;
}

.btn-primary:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.btn-outline {
  background: transparent;
  border: 1px solid #e5e7eb;
  color: var(--color-text);
}

.btn:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
}
</style>
