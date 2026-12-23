<template>
    <section class="workspace-panel path-control-panel">
      <div class="path-control-panel__main">
        <div class="course-selector">
          <div class="course-selector__header">
            <span class="course-selector__label">{{
              t("learningPathPage.filters.courseLabel")
            }}</span>
            <span v-if="pathData" class="course-selector__status">{{
              activePathStatus
            }}</span>
          </div>
          <el-select
            :key="courseSelectionVersion"
            :model-value="selectedCourse"
            class="course-selector__control"
            :disabled="savingEdit || preparingEdit"
            :placeholder="t('learningPathPage.filters.coursePlaceholder')"
            popper-class="course-selector-dropdown"
            @update:model-value="changeCourse"
          >
            <el-option
              v-for="course in courses"
              :key="course.id"
              :label="course.title"
              :value="course.id"
            >
              <div class="course-option">
                <div class="course-option__copy">
                  <span class="course-option__title">{{ course.title }}</span>
                  <small class="course-option__meta">
                    {{ getCourseOptionHint(course.id) }}
                  </small>
                </div>
                <span
                  class="course-option__status"
                  :class="{ 'is-current': isSelectedCourse(course.id) }"
                >
                  {{ getCourseOptionStatus(course.id) }}
                </span>
              </div>
            </el-option>
          </el-select>
          <p v-if="pathData" class="course-selector__hint">
            {{ activePathType }} · {{ activePathReason }}
          </p>

          <div
            v-if="myPaths.length"
            class="path-chip-list path-chip-list--embedded"
          >
            <button
              v-for="item in myPaths"
              :key="item.id"
              type="button"
              class="path-chip"
              :disabled="savingEdit || preparingEdit"
              :class="{
                active: Number(item.courseId) === Number(selectedCourse),
              }"
              @click="selectPath(item)"
            >
              <span>{{ resolveCourseTitle(item.courseId) }}</span>
              <small>{{ getPathStatusLabel(item.status) }}</small>
            </button>
          </div>
        </div>

        <div v-if="pathData" class="path-control-panel__summary">
          <div class="path-summary__header">
            <div class="path-summary__header-main">
              <div class="path-summary">
                <span class="status-pill">{{ activePathStatus }}</span>
                <span class="status-pill status-pill--soft">{{
                  activePathType
                }}</span>
                <span
                  v-if="activePathMeta?.aiConfidence != null"
                  class="status-pill status-pill--soft"
                >
                  {{
                    t("learningPathPage.summary.confidence", {
                      value: Math.round(activePathMeta.aiConfidence * 100),
                    })
                  }}
                </span>
              </div>
              <div class="path-summary__headline">
                <strong class="path-summary__course">{{
                  selectedCourseTitle
                }}</strong>
                <p class="path-summary__hint">{{ activePathReason }}</p>
              </div>
            </div>

            <div class="path-control-panel__actions">
              <router-link
                v-if="selectedCourse"
                :to="`/course/${selectedCourse}`"
                class="path-action"
              >
                {{ t("learningPathPage.summary.openCourse") }}
              </router-link>
              <button
                v-if="nextNode"
                type="button"
                class="path-action path-action--soft"
                @click="goToNode(nextNode)"
              >
                {{ t("learningPathPage.summary.continueNode") }}
              </button>
            </div>
          </div>

          <StudentMetricRail :items="pathRailItems" compact />

          <div class="path-summary__progress">
            <div class="path-summary__progress-meta">
              <span>{{ t("learningPathPage.summary.progressLabel") }}</span>
              <strong>{{
                pathProgressPercent == null
                  ? t("learningPathPage.summary.progressUnknown")
                  : `${pathProgressPercent}%`
              }}</strong>
            </div>
            <el-progress
              v-if="pathProgressPercent != null"
              class="path-summary__progress-bar"
              :class="{ 'is-zero': pathProgressPercent === 0 }"
              :percentage="pathProgressPercent ?? 0"
              :stroke-width="10"
              :color="progressColor"
            />
          </div>
        </div>

        <div v-if="selectedCourse" class="mastery-summary-card">
          <div class="mastery-summary-card__header">
            <div class="mastery-summary-card__title-group">
              <strong class="mastery-summary-card__title">
                {{ t("learningPathPage.mastery.title") }}
              </strong>
            </div>
            <span
              class="mastery-summary-card__status"
              :class="{
                'is-loading': masteryLoading,
                'is-ready':
                  !masteryLoading && !masteryLoadError && masterySummary,
              }"
            >
              {{
                masteryLoading
                  ? t("learningPathPage.mastery.loading")
                  : !masteryLoadError && masterySummary
                    ? t("learningPathPage.mastery.ready")
                    : t("learningPathPage.mastery.reserved")
              }}
            </span>
          </div>

          <div v-if="masteryLoading" class="mastery-summary-card__loading">
            <Loader2 class="spin" :size="16" />
            <span>{{ t("learningPathPage.mastery.loadingDescription") }}</span>
          </div>

          <p v-else-if="masteryLoadError" role="alert">
            {{ t("learningPathPage.contract.masteryFailed") }}
          </p>
          <div v-else-if="masterySummary" class="mastery-summary-card__body">
            <div class="mastery-summary-card__metric">
              <strong>{{ masteryPercentLabel }}</strong>
              <span>{{ t("learningPathPage.mastery.percentLabel") }}</span>
            </div>
            <div class="mastery-summary-card__copy">
              <p class="mastery-summary-card__headline">
                {{ masteryCountLabel }}
              </p>
              <p class="mastery-summary-card__hint">{{ masterySummaryHint }}</p>
              <div
                v-if="masteryMetaItems.length"
                class="mastery-summary-card__meta"
              >
                <span
                  v-for="item in masteryMetaItems"
                  :key="item"
                  class="mastery-summary-card__meta-chip"
                >
                  {{ item }}
                </span>
              </div>
            </div>
          </div>

          <div v-else class="mastery-summary-card__empty">
            <p class="mastery-summary-card__headline">
              {{ t("learningPathPage.mastery.emptyTitle") }}
            </p>
            <p class="mastery-summary-card__hint">
              {{ t("learningPathPage.mastery.emptyDescription") }}
            </p>
          </div>
        </div>
      </div>
    </section>
</template>

<script setup>
import { inject } from "vue";
import StudentMetricRail from "@/components/student/StudentMetricRail.vue";
import {
  BookOpen,
  Check,
  Clock,
  Loader2,
  Pencil,
  ArrowUp,
  ArrowDown,
  Trash2,
  Plus,
  Info,
} from "lucide-vue-next";
import { LEARNINGPATH_CONTEXT_KEY } from "./useLearningPath";

const ctx = inject(LEARNINGPATH_CONTEXT_KEY);
const {
  router, t, courses, selectedCourse, courseSelectionVersion, pathData, loading,
  myPaths, masteryLoading, masterySummary, masteryLoadError, savingEdit, preparingEdit,
  pathProgressPercent, progressColor, activePathMeta, resolveCourseTitle,
  isSelectedCourse, getCourseOptionStatus, getCourseOptionHint, getPathStatusLabel,
  activePathType, activePathStatus, selectedCourseTitle, nextNode, activePathReason,
  pathRailItems, masteryPercentLabel, masteryCountLabel, masterySummaryHint,
  masteryMetaItems, goToNode, changeCourse, selectPath,
} = ctx;
</script>

<style scoped src="./LearningPath.part1.scoped.css"></style>
<style scoped src="./LearningPath.part2.scoped.css"></style>
<style scoped src="./LearningPath.part3.scoped.css"></style>
<style scoped src="./LearningPath.part4.scoped.css"></style>
<style scoped src="./LearningPath.part5.scoped.css"></style>
