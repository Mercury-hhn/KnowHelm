<template>
        <div v-if="studyToolsOpen" class="sidebar-card sidebar-glance-card">
          <div class="sidebar-glance-grid">
            <div class="sidebar-glance-item">
              <span class="sidebar-glance-item__label">{{
                t("courseDetailPage.rating.title")
              }}</span>
              <strong>{{ ratingDisplay }}</strong>
              <small>{{
                t("courseDetailPage.rating.count", {
                  count: ratingInfo.count || 0,
                })
              }}</small>
            </div>
            <div class="sidebar-glance-item">
              <span class="sidebar-glance-item__label">{{
                t("courseDetailPage.assignments.title")
              }}</span>
              <strong>{{ assignments.length }}</strong>
              <small>{{
                assignments.length
                  ? t("courseDetailPage.assignments.deadline", {
                      time: formatDate(assignments[0]?.deadline),
                    })
                  : t("courseDetailPage.assignments.empty")
              }}</small>
            </div>
            <div class="sidebar-glance-item">
              <span class="sidebar-glance-item__label">{{
                t("courseDetailPage.notices.title")
              }}</span>
              <strong>{{ notices.length }}</strong>
              <small>{{
                notices.length
                  ? formatDate(notices[0]?.createdAt)
                  : t("courseDetailPage.notices.empty")
              }}</small>
            </div>
          </div>
        </div>

        <!-- Notices -->
        <div v-show="!studyToolsOpen" class="sidebar-card">
          <h3 class="sidebar-title">
            <Bell :size="20" />
            {{ t("courseDetailPage.notices.title") }}
          </h3>
          <div v-if="notices.length" class="notices-list">
            <div
              v-for="notice in notices.slice(0, 3)"
              :key="notice.id"
              class="notice-item"
            >
              <span class="notice-title">{{ notice.title }}</span>
              <span class="notice-date">{{
                formatDate(notice.createdAt)
              }}</span>
            </div>
          </div>
          <div v-else class="empty-sidebar">
            {{ t("courseDetailPage.notices.empty") }}
          </div>
        </div>

        <div
          v-if="!pageError && !detailSyncError && !loading"
          class="community-inline"
        >
          <div class="community-rail">
            <div class="community-rail__copy">
              <div class="community-rail__headline">
                <MessageSquare :size="16" />
                <strong>{{ t("courseDetailPage.community.title") }}</strong>
                <span class="community-rail__count">{{
                  t("courseDetailPage.community.total", {
                    count: commentsTotal,
                  })
                }}</span>
              </div>
              <div v-if="commentsLoading" class="community-rail__state">
                {{ t("courseDetailPage.community.loading") }}
              </div>
              <template v-else-if="latestCommunityItem">
                <div class="community-rail__summary">
                  <div class="community-rail__meta">
                    <div class="comment-avatar">
                      {{ getCommentInitial(latestCommunityItem) }}
                    </div>
                    <div>
                      <strong>{{
                        getCommentAuthor(latestCommunityItem)
                      }}</strong>
                      <span>{{
                        formatCommentDate(latestCommunityItem.createdAt)
                      }}</span>
                    </div>
                  </div>
                  <p class="community-rail__excerpt">
                    {{ latestCommunityExcerpt }}
                  </p>
                </div>
              </template>
              <div v-else class="community-rail__state">
                {{
                  localErrors.comments
                    ? t("courseDetailPage.workspace.commentsError")
                    : auth.isAuthenticated
                      ? t("courseDetailPage.community.empty")
                      : t("courseDetailPage.community.loginTip")
                }}
              </div>
            </div>
            <button
              class="community-rail__action"
              type="button"
              aria-haspopup="dialog"
              @click="communityExpanded = true"
            >
              {{ communityToggleLabel }}
              <ChevronRight class="community-toggle__icon" :size="16" />
            </button>
          </div>
        </div>
</template>

<script setup>
import { inject } from "vue";
import { ElButton, ElTag } from "element-plus";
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
import { COURSEDETAIL_CONTEXT_KEY } from "./useCourseDetail";

const ctx = inject(COURSEDETAIL_CONTEXT_KEY);
const {
  auth,
  t,
  loading,
  assignments,
  notices,
  studyToolsOpen,
  commentsLoading,
  comments,
  commentsTotal,
  communityExpanded,
  ratingInfo,
  pageError,
  detailSyncError,
  localErrors,
  ratingDisplay,
  latestCommunityItem,
  communityToggleLabel,
  latestCommunityExcerpt,
  formatDate,
  formatCommentDate,
  getCommentAuthor,
  getCommentInitial,
} = ctx;
</script>

<style scoped src="./CourseDetail.part1.scoped.css"></style>
<style scoped src="./CourseDetail.part2.scoped.css"></style>
