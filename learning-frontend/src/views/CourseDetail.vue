<template>
  <section class="course-detail-page" aria-labelledby="course-detail-title">
    <el-alert
      v-if="pageError"
      type="error"
      show-icon
      :closable="false"
      role="alert"
      :title="t(`courseDetailPage.workspace.${pageError}`)"
    >
      <template #default>
        <el-button size="small" @click="loadCourse">{{ t("common.retry") }}</el-button>
        <router-link to="/courses">{{
          t("courseDetailPage.hero.back")
        }}</router-link>
      </template>
    </el-alert>
    <el-alert
      v-if="detailSyncError"
      type="warning"
      show-icon
      :closable="false"
      :title="
        t(
          enrollmentWriteConfirmed
            ? 'courseDetailPage.workspace.syncFailed'
            : 'courseDetailPage.workspace.syncUnknown',
        )
      "
    >
      <template #default>
        <el-button size="small" @click="loadCourse">{{
          t("common.retry")
        }}</el-button>
      </template>
    </el-alert>
    <!-- Hero Section -->
    <section
      v-if="!pageError && !detailSyncError"
      class="course-hero"
      :style="{ '--hero-accent': heroGradient }"
    >
      <div class="hero-pattern"></div>
      <div class="hero-content">
        <router-link :to="backToCourses" class="back-link">
          <ChevronLeft :size="20" />
          {{ t("courseDetailPage.hero.back") }}
        </router-link>
        <div class="course-header">
          <template v-if="loading">
            <div class="course-info course-info--loading">
              <div class="course-skeleton course-skeleton--meta"></div>
              <div class="course-skeleton course-skeleton--title"></div>
              <div class="course-skeleton course-skeleton--desc"></div>
              <div
                class="course-skeleton course-skeleton--desc course-skeleton--desc-short"
              ></div>
              <div class="course-stats course-stats--loading">
                <div
                  v-for="index in 4"
                  :key="`hero-stat-${index}`"
                  class="stat-item stat-item--loading"
                >
                  <div class="course-skeleton course-skeleton--stat-icon"></div>
                  <div class="course-skeleton course-skeleton--stat-copy"></div>
                </div>
              </div>
            </div>
            <div class="teacher-card teacher-card--loading">
              <div class="teacher-card__body">
                <div
                  class="course-skeleton course-skeleton--teacher-avatar"
                ></div>
                <div class="teacher-info">
                  <div
                    class="course-skeleton course-skeleton--teacher-line"
                  ></div>
                  <div
                    class="course-skeleton course-skeleton--teacher-line course-skeleton--teacher-line-wide"
                  ></div>
                </div>
              </div>
              <div class="course-skeleton course-skeleton--teacher-note"></div>
              <div class="course-skeleton course-skeleton--teacher-note"></div>
            </div>
          </template>
          <template v-else>
            <div class="course-info">
              <div class="course-meta">
                <span class="category-tag">{{
                  course.category || t("courseDetailPage.hero.defaultCategory")
                }}</span>
                <span class="status-tag" :class="getStatusClass(course.status)">
                  {{ getStatusLabel(course.status) }}
                </span>
              </div>
              <h1 id="course-detail-title" class="course-title">
                {{ course.title }}
              </h1>
              <p class="course-desc">
                {{
                  course.description || t("courseDetailPage.hero.noDescription")
                }}
              </p>
              <div class="course-stats">
                <div class="stat-item">
                  <User :size="20" />
                  <span>{{
                    t("courseDetailPage.hero.stats.students", {
                      count: courseEnrollCount,
                    })
                  }}</span>
                </div>
                <div class="stat-item">
                  <FileText :size="20" />
                  <span>{{
                    t("courseDetailPage.hero.stats.sections", {
                      count: sections.length,
                    })
                  }}</span>
                </div>
                <div class="stat-item">
                  <Timer :size="20" />
                  <span>{{
                    t("courseDetailPage.hero.stats.resources", {
                      count: totalResources,
                    })
                  }}</span>
                </div>
                <div class="stat-item">
                  <CheckSquare :size="20" />
                  <span>{{
                    t("courseDetailPage.hero.stats.finishRate", {
                      rate: courseFinishRateText,
                    })
                  }}</span>
                </div>
              </div>
              <el-alert
                v-if="enrollmentError"
                type="warning"
                :closable="false"
                :title="t('courseDetailPage.workspace.enrollmentUnknown')"
              >
                <template #default>
                  <el-button
                    size="small"
                    @click="
                      loadEnrollmentStatus(Number(courseId), activeLoadId)
                    "
                  >{{
                    t("courseDetailPage.workspace.confirmEnrollment")
                  }}</el-button>
                </template>
              </el-alert>
              <div v-if="auth.hasRole('STUDENT')" class="enroll-actions">
                <el-tag :type="isEnrolled ? 'success' : 'info'">
                  {{
                    enrollmentLoaded
                      ? isEnrolled
                        ? t("courseDetailPage.hero.enrollment.enrolled")
                        : t("courseDetailPage.hero.enrollment.notEnrolled")
                      : t("courseDetailPage.hero.enrollment.loading")
                  }}
                </el-tag>
                <el-button
                  class="join-course-btn"
                  type="primary"
                  :loading="enrollmentLoading"
                  :disabled="isEnrolled || !enrollmentLoaded"
                  @click="handleEnrollCourse"
                >
                  {{
                    isEnrolled
                      ? t("courseDetailPage.hero.enrollment.joined")
                      : t("courseDetailPage.hero.enrollment.join")
                  }}
                </el-button>
              </div>
            </div>
            <div
              class="teacher-card"
              :class="{ 'teacher-card--muted': !teacherInfoReady }"
            >
              <div class="teacher-card__body">
                <div class="teacher-avatar">
                  {{ course.teacherName?.charAt(0) || "T" }}
                </div>
                <div class="teacher-info">
                  <span class="teacher-label">{{
                    t("courseDetailPage.teacher.label")
                  }}</span>
                  <span class="teacher-name">{{
                    course.teacherName || t("courseDetailPage.teacher.unknown")
                  }}</span>
                </div>
              </div>
              <div class="teacher-note">
                <span>{{ t("courseDetailPage.teacher.status") }}</span>
                <strong>{{ getStatusLabel(course.status) }}</strong>
              </div>
              <div class="teacher-note">
                <span>{{ t("courseDetailPage.teacher.resources") }}</span>
                <strong>{{
                  t("courseDetailPage.teacher.resourcesCount", {
                    count: totalResources,
                  })
                }}</strong>
              </div>
            </div>
          </template>
        </div>
      </div>
    </section>

    <!-- Main Content -->
    <div
      v-if="!pageError && !detailSyncError && !loading"
      class="content-wrapper"
    >
      <div class="content-main">
        <!-- Sections -->
        <div class="sections-container">
          <div class="sections-header">
            <div>
              <h2 class="section-title">
                <BookOpen :size="20" />
                {{ t("courseDetailPage.sections.title") }}
              </h2>
            </div>
            <span class="sections-summary">{{
              t("courseDetailPage.sections.summary", {
                sections: sections.length,
                resources: totalResources,
              })
            }}</span>
          </div>

          <div v-if="loading" class="loading-sections">
            <div v-for="i in 3" :key="i" class="skeleton-section"></div>
          </div>

          <div v-else-if="sections.length" class="sections-list">
            <div
              v-for="(section, sIndex) in sections"
              :key="section.id"
              class="section-card"
              :data-section-id="section.id"
              :style="{ animationDelay: `${sIndex * 0.1}s` }"
            >
              <button
                type="button"
                class="section-header"
                :aria-expanded="expandedSections.includes(section.id)"
                :aria-controls="`section-content-${section.id}`"
                @click="toggleSection(section.id)"
              >
                <div class="section-info">
                  <span class="section-number">{{ sIndex + 1 }}</span>
                  <h3 class="section-name">{{ section.title }}</h3>
                </div>
                <div class="section-actions">
                  <span class="resource-count">{{
                    t("courseDetailPage.sections.resourceCount", {
                      count: section.resources?.length || 0,
                    })
                  }}</span>
                  <ArrowDown
                    class="expand-icon"
                    :class="{ expanded: expandedSections.includes(section.id) }"
                    :size="20"
                  />
                </div>
              </button>

              <transition name="expand">
                <div
                  v-if="expandedSections.includes(section.id)"
                  :id="`section-content-${section.id}`"
                  class="section-content"
                >
                  <button
                    v-for="resource in section.resources"
                    :key="resource.id"
                    type="button"
                    class="resource-item"
                    :aria-label="
                      t('courseDetailPage.sections.openResource', {
                        title:
                          resource.title ||
                          t('courseDetailPage.sections.fallbackResourceName'),
                      })
                    "
                    @click="openResource(resource, section)"
                  >
                    <div
                      class="resource-icon"
                      :class="getResourceClass(resource.type)"
                    >
                      <span aria-hidden="true">
                        <component :is="getResourceIcon(resource.type)" />
                      </span>
                    </div>
                    <div class="resource-info">
                      <span class="resource-name">{{ resource.title }}</span>
                      <span class="resource-type">{{
                        getResourceLabel(resource.type)
                      }}</span>
                    </div>
                    <ChevronRight class="resource-arrow" :size="20" />
                  </button>
                  <div
                    v-if="!section.resources?.length"
                    class="empty-resources"
                  >
                    {{ t("courseDetailPage.sections.emptyResource") }}
                  </div>
                </div>
              </transition>
            </div>
          </div>

          <el-alert
            v-else-if="localErrors.sections"
            type="warning"
            :closable="false"
            :title="t('courseDetailPage.workspace.sectionError')"
          >
            <template #default>
              <el-button size="small" @click="retrySections">{{
                t("common.retry")
              }}</el-button>
            </template>
          </el-alert>
          <div v-else class="empty-sections">
            <FolderOpen :size="20" />
            <p>{{ t("courseDetailPage.sections.empty") }}</p>
          </div>
        </div>
      </div>


      <!-- Sidebar -->
      <div class="content-sidebar">
        <CourseDetailSidebarTop />
        <CourseDetailToolsCard />
        <CourseDetailSidebarBottom />
      </div>
    </div>

    <CourseDetailOverlays />
  </section>
</template>

<script setup>
import { provide } from "vue";
import { ElAlert, ElButton, ElTag } from "element-plus";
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
import CourseDetailSidebarTop from "./courseDetail/CourseDetailSidebarTop.vue";
import CourseDetailToolsCard from "./courseDetail/CourseDetailToolsCard.vue";
import CourseDetailSidebarBottom from "./courseDetail/CourseDetailSidebarBottom.vue";
import CourseDetailOverlays from "./courseDetail/CourseDetailOverlays.vue";
import { useCourseDetail, COURSEDETAIL_CONTEXT_KEY } from "./courseDetail/useCourseDetail";

const ctx = useCourseDetail();
provide(COURSEDETAIL_CONTEXT_KEY, ctx);
const {
  router,
  auth,
  t,
  courseId,
  loading,
  course,
  sections,
  expandedSections,
  isEnrolled,
  enrollmentLoaded,
  enrollmentLoading,
  pageError,
  detailSyncError,
  enrollmentWriteConfirmed,
  localErrors,
  enrollmentError,
  backToCourses,
  courseEnrollCount,
  courseFinishRateText,
  teacherInfoReady,
  activeLoadId,
  heroGradient,
  totalResources,
  getStatusLabel,
  getStatusClass,
  toggleSection,
  getResourceIcon,
  getResourceClass,
  getResourceLabel,
  loadEnrollmentStatus,
  handleEnrollCourse,
  retrySections,
  openResource,
  loadCourse,
} = ctx;
</script>

<style scoped src="./courseDetail/CourseDetail.part1.scoped.css"></style>

<style scoped src="./courseDetail/CourseDetail.part2.scoped.css"></style>

<style src="./courseDetail/CourseDetail.global.css"></style>
