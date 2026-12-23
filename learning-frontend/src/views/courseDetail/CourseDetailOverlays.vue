<template>
    <el-drawer
      v-model="communityExpanded"
      :title="t('courseDetailPage.community.title')"
      size="min(560px, 100vw)"
      class="community-drawer course-discussion-drawer"
    >
      <div class="community-drawer__body">
        <div class="community-drawer__header">
          <div>
            <h2 class="section-title">
              <MessageSquare :size="20" />
              {{ t("courseDetailPage.community.title") }}
            </h2>
            <p class="community-subtitle">
              {{ t("courseDetailPage.community.subtitle") }}
            </p>
          </div>
          <el-tag type="info">{{
            t("courseDetailPage.community.total", { count: commentsTotal })
          }}</el-tag>
        </div>

        <div v-if="auth.isAuthenticated" class="comment-composer">
          <div class="comment-composer__field">
            <label class="comment-composer__label" for="course-comment-input">
              {{ t("courseDetailPage.community.fieldLabel") }}
            </label>
            <el-input
              id="course-comment-input"
              v-model="commentDraft"
              type="textarea"
              class="comment-composer__textarea"
              :rows="4"
              maxlength="500"
              aria-required="false"
              :aria-describedby="'course-comment-hint course-comment-count'"
              :placeholder="t('courseDetailPage.community.placeholder')"
            />
            <span id="course-comment-count" class="comment-composer__count"
              >{{ commentDraftLength }} / 500</span
            >
          </div>
          <div class="comment-composer__actions">
            <span id="course-comment-hint" class="community-tip">{{
              t("courseDetailPage.community.tip")
            }}</span>
            <el-button
              class="comment-submit-btn"
              type="primary"
              :loading="commentSubmitting"
              @click="submitComment"
            >
              {{ t("courseDetailPage.community.publish") }}
            </el-button>
          </div>
        </div>
        <div v-else class="comment-login-tip">
          {{ t("courseDetailPage.community.loginTip") }}
        </div>

        <el-alert
          v-if="localErrors.comments"
          type="warning"
          :closable="false"
          :title="t('courseDetailPage.workspace.commentsError')"
        >
          <template #default>
            <el-button size="small" @click="loadComments(Number(courseId))">{{
              t("common.retry")
            }}</el-button>
          </template>
        </el-alert>
        <div v-else-if="commentsLoading" class="community-loading">
          {{ t("courseDetailPage.community.loading") }}
        </div>
        <div v-else-if="comments.length" class="comment-list">
          <article v-for="item in comments" :key="item.id" class="comment-item">
            <div class="comment-avatar">{{ getCommentInitial(item) }}</div>
            <div class="comment-body">
              <div class="comment-head">
                <div class="comment-meta">
                  <strong>{{ getCommentAuthor(item) }}</strong>
                  <span>{{ formatCommentDate(item.createdAt) }}</span>
                </div>
                <button
                  v-if="canDeleteComment(item)"
                  type="button"
                  class="comment-delete"
                  @click="removeComment(item)"
                >
                  <Trash2 :size="14" />
                  {{ t("courseDetailPage.community.delete") }}
                </button>
              </div>
              <p class="comment-content">
                {{ item.content || t("courseDetailPage.community.noContent") }}
              </p>
            </div>
          </article>
        </div>
        <el-empty v-else :description="t('courseDetailPage.community.empty')" />

        <div v-if="commentsTotal > commentsPageSize" class="comment-pagination">
          <el-pagination
            layout="prev, pager, next"
            :page-size="commentsPageSize"
            :total="commentsTotal"
            :current-page="commentsPage"
            @current-change="handleCommentPageChange"
          />
        </div>
      </div>
    </el-drawer>

    <el-dialog
      v-model="knowledgeGraphVisible"
      :title="t('courseDetailPage.dialogs.knowledgeGraph')"
      width="96%"
      destroy-on-close
    >
      <KnowledgeGraph
        v-if="knowledgeGraphVisible"
        ref="knowledgeGraphRef"
        class="kg-dialog-graph"
        :course-id="resolvedCourseId"
        @jump="handleKnowledgeJump"
      />
    </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import {
  ElAlert,
  ElButton,
  ElDialog,
  ElDrawer,
  ElEmpty,
  ElInput,
  ElPagination,
  ElTag,
} from "element-plus";
import {
  ChevronLeft,
  User,
  FileText,
  Timer,
  BookOpen,
  ArrowDown,
  ChevronRight,
  Play,
  Headphones,
  ImageIcon,
  Link as LinkIcon,
  FolderOpen,
  Pencil,
  CheckSquare,
  Check,
  Clock,
  Bell,
  Sparkles,
  Share2,
  Search,
  MessageSquare,
  Star,
  Target,
  Trash2,
} from "lucide-vue-next";
import KnowledgeGraph from "@/components/KnowledgeGraph.vue";
import { COURSEDETAIL_CONTEXT_KEY } from "./useCourseDetail";

const ctx = inject(COURSEDETAIL_CONTEXT_KEY);
const {
  auth,
  t,
  courseId,
  resolvedCourseId,
  loading,
  course,
  knowledgeGraphVisible,
  knowledgeGraphRef,
  commentsLoading,
  commentSubmitting,
  comments,
  commentsTotal,
  commentsPage,
  commentsPageSize,
  commentDraft,
  communityExpanded,
  localErrors,
  commentDraftLength,
  handleKnowledgeJump,
  formatCommentDate,
  getCommentAuthor,
  getCommentInitial,
  canDeleteComment,
  loadComments,
  handleCommentPageChange,
  submitComment,
  removeComment,
} = ctx;
</script>

<style scoped src="./CourseDetail.part1.scoped.css"></style>
<style scoped src="./CourseDetail.part2.scoped.css"></style>
