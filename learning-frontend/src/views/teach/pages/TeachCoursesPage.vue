<template>
  <div class="teach-courses-page">
    <section class="page-header">
      <div class="header-shell">
        <div class="header-content">
          <div class="header-copy">
            <div class="header-headline">
              <div class="header-title-group">
                <span class="page-kicker">{{
                  t("teach.courseManager.workspace.kicker")
                }}</span>
                <h1 class="page-title">{{ t("teach.courseManager.title") }}</h1>
              </div>
              <span class="page-count">
                {{
                  t("teach.courseManager.workspace.totalCourses", {
                    count:
                      coursesLoading || loadError ? "—" : displayCourses.length,
                  })
                }}
              </span>
            </div>
            <p class="page-subtitle">
              {{ t("teach.courseManager.workspace.listDescription") }}
            </p>
            <div class="header-support">
              <p class="header-note">
                {{ t("teach.courseManager.workspace.listHint") }}
              </p>
            </div>
          </div>
          <div class="course-header-actions">
            <div class="header-action-panel">
              <div class="header-action-panel__top">
                <button
                  type="button"
                  class="create-btn"
                  @click="openCourseDialog()"
                >
                  <Plus :size="18" />
                  {{ t("teach.courseManager.actions.createCourse") }}
                </button>
              </div>
              <div class="header-stats" aria-hidden="true">
                <article class="header-stat">
                  <span>{{ t("teach.courseManager.status.active") }}</span>
                  <strong>{{
                    coursesLoading || loadError ? "—" : activeCourseCount
                  }}</strong>
                </article>
                <article class="header-stat">
                  <span>{{ t("teach.courseManager.status.draft") }}</span>
                  <strong>{{
                    coursesLoading || loadError ? "—" : draftCourseCount
                  }}</strong>
                </article>
                <article class="header-stat">
                  <span>{{ t("teach.courseManager.status.completed") }}</span>
                  <strong>{{
                    coursesLoading || loadError ? "—" : completedCourseCount
                  }}</strong>
                </article>
              </div>
            </div>
          </div>
        </div>
      </div>
      <div
        class="course-toolbar"
        role="region"
        :aria-label="t('teach.courseManager.workspace.filterLabel')"
      >
        <label class="course-search">
          <span>{{ t("teach.courseManager.workspace.searchLabel") }}</span>
          <input
            v-model="searchQuery"
            type="search"
            :placeholder="t('teach.courseManager.workspace.searchPlaceholder')"
          />
        </label>
        <div class="course-tabs">
          <button
            v-for="filter in statusFilters"
            :key="filter.value"
            type="button"
            class="course-tab"
            :class="{ 'is-active': statusFilter === filter.value }"
            @click="statusFilter = filter.value"
          >
            <span>{{ filter.label }}</span>
            <strong>{{
              coursesLoading || loadError ? "—" : filter.count
            }}</strong>
          </button>
        </div>
      </div>
    </section>

    <div class="content-container">
      <TeachingWriteRecovery
        :operations="[
          'COURSE_CREATE',
          'COURSE_CREATE_WITH_COVER',
          'COURSE_CLONE',
        ]"
        @changed="teachingWritesChanged"
        @recovered="teachingWriteRecovered"
      />
      <p v-if="cloneUnknown" role="alert">
        {{ t("teach.courseManager.messages.writeUnknown") }}
      </p>
      <TaskStatePanel
        v-if="loadError"
        tone="error"
        icon="alert"
        :title="t('teach.courseManager.workspace.loadErrorTitle')"
        :description="t('teach.courseManager.workspace.loadErrorDescription')"
        :primary-label="t('teach.courseManager.actions.refresh')"
        :secondary-label="t('teach.courseManager.actions.createCourse')"
        @primary="loadData"
        @secondary="openCourseDialog()"
      />

      <div v-else-if="coursesLoading" class="loading-stack">
        <div class="lead-skeleton"></div>
        <div v-for="i in 4" :key="i" class="row-skeleton"></div>
      </div>

      <section
        v-else-if="displayCourses.length"
        class="workbench-shell"
        :class="{ 'workbench-shell--compact': isCompactWorkbench }"
      >
        <div class="course-table__head" aria-hidden="true">
          <span>{{ t("teach.courseManager.workspace.tableCourse") }}</span>
          <span>{{ t("teach.courseManager.workspace.tableStatus") }}</span>
          <span>{{ t("teach.courseManager.workspace.tableMetrics") }}</span>
          <span>{{ t("teach.courseManager.workspace.tableActions") }}</span>
        </div>

        <div
          class="course-list"
          :class="{ 'course-list--compact': isCompactWorkbench }"
        >
          <article
            v-for="course in pagedCourses"
            :key="course.id"
            class="course-row"
            :class="{ 'course-row--compact': isCompactWorkbench }"
          >
            <div
              class="course-row__header"
              :style="{ '--row-accent': getCourseGradient(course.id) }"
              role="button"
              tabindex="0"
              @click="openSectionsWorkspace(course.id)"
              @keyup.enter="openSectionsWorkspace(course.id)"
              @keyup.space.prevent="openSectionsWorkspace(course.id)"
            >
              <div class="course-row__badge">
                <BookOpen :size="18" />
              </div>
              <div class="course-row__copy">
                <h3 class="course-row__title">{{ course.title }}</h3>
                <p class="course-row__desc">
                  {{
                    course.description ||
                    t("teach.courseManager.fallbackDescription")
                  }}
                </p>
                <div class="course-row__subline">
                  <span>{{
                    course.teacherName ||
                    t("teach.courseManager.ownerLabel", {
                      id: course.teacherId || "-",
                    })
                  }}</span>
                  <span v-if="course.tags || course.category">{{
                    course.tags || course.category
                  }}</span>
                </div>
              </div>
            </div>

            <div class="course-row__status">
              <span class="course-status" :class="course.status?.toLowerCase()">
                {{ getStatusLabel(course.status) }}
              </span>
            </div>

            <div class="course-row__metrics">
              <span class="course-row__meta-item">
                {{
                  t("teach.courseManager.stats.students", {
                    count: course.enrollCount || 0,
                  })
                }}
              </span>
              <span class="course-row__meta-item">
                {{
                  t("teach.courseManager.stats.sections", {
                    count: course.sectionCount || 0,
                  })
                }}
              </span>
            </div>

            <div class="course-row__actions">
              <button
                class="row-action row-action--primary"
                type="button"
                @click="openSectionsWorkspace(course.id)"
              >
                <Layers3 :size="16" />
                <span>{{
                  t("teach.courseManager.actions.openSectionsWorkspace")
                }}</span>
              </button>
              <el-dropdown
                trigger="click"
                popper-class="teach-course-actions-popper"
                @command="handleCommand($event, course)"
              >
                <button
                  class="more-btn"
                  type="button"
                  :aria-label="`${course.title || t('teach.courseManager.title')} · ${t('teach.courseManager.workspace.tableActions')}`"
                  @click.stop
                >
                  <MoreHorizontal :size="18" />
                </button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="edit">{{
                      t("teach.courseManager.dropdown.editCourse")
                    }}</el-dropdown-item>
                    <el-dropdown-item command="sections">{{
                      t("teach.courseManager.dropdown.openSectionsWorkspace")
                    }}</el-dropdown-item>
                    <el-dropdown-item command="ai">{{
                      t("teach.courseManager.dropdown.openAiWorkspace")
                    }}</el-dropdown-item>
                    <el-dropdown-item
                      command="clone"
                      :disabled="cloneBusy || cloneUnknown"
                      >{{
                        t("teach.courseManager.dropdown.cloneCourse")
                      }}</el-dropdown-item
                    >
                    <el-dropdown-item command="delete" divided>{{
                      t("teach.courseManager.dropdown.deleteCourse")
                    }}</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </article>
        </div>
      </section>

      <TaskStatePanel
        v-else-if="courses.length && (searchQuery || statusFilter !== 'all')"
        icon="search"
        :title="t('teach.courseManager.workspace.noMatches')"
        :description="t('teach.courseManager.workspace.searchPlaceholder')"
        :primary-label="t('teach.courseManager.workspace.clearSearch')"
        @primary="clearFilters"
      />
      <TaskStatePanel
        v-else
        icon="list"
        :title="t('teach.courseManager.empty.title')"
        :description="t('teach.courseManager.empty.description')"
        :primary-label="t('teach.courseManager.actions.createCourse')"
        @primary="openCourseDialog()"
      />
      <nav
        v-if="!coursesLoading && !loadError && displayCourses.length"
        class="course-pagination"
        :aria-label="
          t('teach.courseManager.workspace.pageSummary', {
            page: currentPage,
            pages: pageCount,
            count: displayCourses.length,
          })
        "
      >
        <button
          type="button"
          :disabled="currentPage <= 1"
          @click="currentPage--"
        >
          {{ t("teach.courseManager.workspace.previousPage") }}
        </button>
        <span role="status">{{
          t("teach.courseManager.workspace.pageSummary", {
            page: currentPage,
            pages: pageCount,
            count: displayCourses.length,
          })
        }}</span>
        <button
          type="button"
          :disabled="currentPage >= pageCount"
          @click="currentPage++"
        >
          {{ t("teach.courseManager.workspace.nextPage") }}
        </button>
      </nav>
    </div>

    <el-dialog
      v-model="showCreateDialog"
      class="course-save-dialog"
      :title="
        editingCourse
          ? t('teach.courseManager.dialogs.editCourse')
          : t('teach.courseManager.dialogs.createCourse')
      "
      width="min(600px, calc(100vw - 32px))"
      :close-on-click-modal="false"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      :before-close="closeCourseDialog"
    >
      <el-form :disabled="saving" :model="courseForm" label-position="top">
        <el-form-item :label="t('teach.courseManager.cover.label')">
          <CourseCoverPicker
            v-if="showCreateDialog"
            v-model:file="coverFile"
            :cover="editingCourse?.cover || ''"
            :disabled="saving"
          />
        </el-form-item>
        <el-form-item
          :label="t('teach.courseManager.form.courseName')"
          required
        >
          <el-input
            v-model="courseForm.title"
            :placeholder="t('teach.courseManager.form.courseNamePlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('teach.courseManager.form.courseDescription')">
          <el-input
            v-model="courseForm.description"
            type="textarea"
            :rows="4"
            :placeholder="
              t('teach.courseManager.form.courseDescriptionPlaceholder')
            "
          />
        </el-form-item>
        <el-form-item :label="t('teach.courseManager.form.category')">
          <el-input
            v-model="courseForm.category"
            :placeholder="t('teach.courseManager.form.categoryPlaceholder')"
          />
        </el-form-item>
      </el-form>
      <p v-if="saveUnknown" role="alert">
        {{ t("teach.courseManager.messages.writeUnknown") }}
      </p>
      <p v-if="saveError" class="course-save-error" role="alert">
        {{ saveError }}
      </p>
      <template #footer>
        <el-button :disabled="saving" @click="closeCourseDialog()">{{
          t("teach.courseManager.actions.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :disabled="saveUnknown"
          :loading="saving"
          @click="submitCourse"
          >{{ t("teach.courseManager.actions.save") }}</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { BookOpen, Layers3, MoreHorizontal, Plus } from "lucide-vue-next";
import TaskStatePanel from "@/components/ui/TaskStatePanel.vue";
import CourseCoverPicker from "@/views/teach/components/CourseCoverPicker.vue";
import TeachingWriteRecovery from "@/components/teach/TeachingWriteRecovery.vue";
import { useTeachCoursesPage } from "./teachCourses/useTeachCoursesPage";

const {
  t, router, auth, epoch, loadVersion, dialogVersion, current, courses, coursesLoading,
  loadCourses, saveCourse, removeCourse, showCreateDialog, editingCourse, saving,
  coverFile, saveError, saveUnknown, cloneBusy, cloneUnknown, formBaseline, active,
  loadError, statusFilter, searchQuery, currentPage, pageSize, clearFilters,
  courseForm, courseGradients, activeCourseCount, draftCourseCount,
  completedCourseCount, statusFilters, getCourseGradient, getStatusLabel,
  statusPriority, displayCourses, pageCount, pagedCourses, isCompactWorkbench,
  resetCourseForm, loadData, openCourseDialog, closeCourseDialog,
  openSectionsWorkspace, openAiWorkspace, handleCommand, cloneCourseAction,
  submitCourse, teachingWritesChanged, teachingWriteRecovered, deleteCourse,
  allowNavigation, warnBeforeUnload,
} = useTeachCoursesPage();
</script>

<style scoped src="./teachCourses/TeachCoursesPage.part1.scoped.css"></style>

<style scoped src="./teachCourses/TeachCoursesPage.part2.scoped.css"></style>

<style scoped src="./teachCourses/TeachCoursesPage.part3.scoped.css"></style>
