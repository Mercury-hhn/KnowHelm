<template>
        <el-alert
          v-if="localErrors.sidebar"
          type="warning"
          :closable="false"
          :title="t('courseDetailPage.workspace.sidebarError')"
        >
          <template #default>
            <el-button
              size="small"
              @click="loadSidebarData(Number(courseId), activeLoadId)"
              >{{ t("common.retry") }}</el-button
            >
          </template>
        </el-alert>
        <div v-show="!studyToolsOpen" class="sidebar-card rating-card">
          <h3 class="sidebar-title">
            <Star :size="20" />
            {{ t("courseDetailPage.rating.title") }}
          </h3>

          <el-alert
            v-if="localErrors.rating"
            type="warning"
            :closable="false"
            :title="t('courseDetailPage.workspace.ratingError')"
          >
            <template #default>
              <el-button size="small" @click="loadRating(Number(courseId))">{{
                t("common.retry")
              }}</el-button>
            </template>
          </el-alert>
          <div v-else class="rating-summary">
            <strong>{{ ratingDisplay }}</strong>
            <span>{{
              t("courseDetailPage.rating.count", {
                count: ratingInfo.count || 0,
              })
            }}</span>
          </div>

          <el-rate
            v-model="ratingScore"
            :max="5"
            :disabled="
              !auth.isAuthenticated || ratingSubmitting || ratingLoading
            "
          />
          <div class="rating-caption">
            <span class="rating-helper">{{ ratingHint }}</span>
            <el-button
              class="rating-submit-btn"
              type="primary"
              :loading="ratingSubmitting"
              :disabled="!auth.isAuthenticated || !ratingScore"
              @click="submitRating"
            >
              {{ t("courseDetailPage.rating.submit") }}
            </el-button>
          </div>
        </div>

        <!-- Assignments -->
        <div v-show="!studyToolsOpen" class="sidebar-card">
          <h3 class="sidebar-title">
            <Pencil :size="20" />
            {{ t("courseDetailPage.assignments.title") }}
          </h3>
          <div v-if="assignments.length" class="assignments-list">
            <router-link
              v-for="item in assignments"
              :key="item.id"
              class="assignment-item"
              :to="assignmentLink(item)"
            >
              <div class="assignment-status" :class="getAssignmentClass(item)">
                <component :is="getAssignmentIcon(item)" :size="18" />
              </div>
              <div class="assignment-info">
                <span class="assignment-title">{{ item.title }}</span>
                <span class="assignment-deadline">{{
                  t("courseDetailPage.assignments.deadline", {
                    time: formatDate(item.deadline),
                  })
                }}</span>
              </div>
            </router-link>
          </div>
          <div v-else class="empty-sidebar">
            {{ t("courseDetailPage.assignments.empty") }}
          </div>
        </div>

        <div v-show="!studyToolsOpen" class="sidebar-card">
          <h3 class="sidebar-title">
            <CheckSquare :size="20" />
            课程测验
          </h3>
          <div v-if="courseQuizzes.length" class="assignment-list">
            <router-link
              v-for="quiz in courseQuizzes"
              :key="quiz.id"
              :to="quizLink(quiz)"
              class="assignment-item"
            >
              <div class="assignment-status pending">
                <CheckSquare :size="18" />
              </div>
              <div class="assignment-info">
                <span class="assignment-title">{{ quiz.title }}</span>
                <span class="assignment-deadline">
                  {{
                    quiz.durationMinutes
                      ? `限时 ${quiz.durationMinutes} 分钟`
                      : "不限时"
                  }}
                  ·
                  {{
                    auth.isStudent ? "点击开始 / 查看测验" : "查看测验与成绩"
                  }}
                </span>
              </div>
            </router-link>
          </div>
          <div v-else class="empty-sidebar">
            {{
              auth.isStudent && enrollmentLoaded && !isEnrolled
                ? "选修课程后即可参与本课程的在线测验"
                : "暂无已发布的在线测验"
            }}
          </div>
        </div>

        <div v-show="!studyToolsOpen" class="sidebar-card">
          <h3 class="sidebar-title">
            <MessageSquare :size="20" />
            {{ t("courseDetailPage.community.sidebarTitle") }}
          </h3>
          <p class="discussion-entry-desc">
            {{ t("courseDetailPage.community.sidebarDescription") }}
          </p>
          <router-link
            :to="`/course/${course.id}/discussion`"
            class="discussion-entry-btn"
            >{{ t("courseDetailPage.community.enter") }}</router-link
          >
        </div>
</template>

<script setup>
import { inject } from "vue";
import { ElAlert, ElButton, ElRate } from "element-plus";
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
  router,
  auth,
  t,
  courseId,
  loading,
  course,
  assignments,
  courseQuizzes,
  isEnrolled,
  enrollmentLoaded,
  studyToolsOpen,
  ratingLoading,
  ratingSubmitting,
  ratingScore,
  ratingInfo,
  localErrors,
  ratingDisplay,
  ratingHint,
  activeLoadId,
  assignmentLink,
  quizLink,
  formatDate,
  getAssignmentClass,
  getAssignmentIcon,
  loadSidebarData,
  loadRating,
  submitRating,
} = ctx;
</script>

<style scoped src="./CourseDetail.part1.scoped.css"></style>
<style scoped src="./CourseDetail.part2.scoped.css"></style>
