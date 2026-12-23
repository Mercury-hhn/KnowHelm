<template>
        <div class="analytics-decision-grid">
          <article class="system-card analytics-panel analytics-priority-card">
            <header
              class="analytics-panel__head analytics-panel__head--stacked"
            >
              <div>
                <span class="analytics-panel__eyebrow">{{
                  t("analyticsPage.workspace.adviceEyebrow")
                }}</span>
                <h2>{{ nextActionTitle }}</h2>
              </div>
              <p>{{ nextActionDescription }}</p>
            </header>

            <div v-if="analyticsLoading" class="analytics-placeholder-list">
              <div
                v-for="index in 3"
                :key="`current-course-placeholder-${index}`"
                class="analytics-placeholder-card analytics-placeholder-card--tight"
              ></div>
            </div>
            <template v-else-if="courseProgress.length">
              <div class="analytics-priority-card__layout">
                <div class="analytics-priority-card__main">
                  <el-select
                    v-model="selectedCourseId"
                    class="analytics-course-select"
                    :placeholder="
                      t('analyticsPage.workspace.coursePlaceholder')
                    "
                  >
                    <el-option
                      v-for="course in courseProgress"
                      :key="course.id"
                      :label="course.name"
                      :value="course.id"
                    />
                  </el-select>

                  <div class="analytics-current-course">
                    <div class="analytics-current-course__head">
                      <span class="analytics-current-course__label">{{
                        t("analyticsPage.workspace.selectedCourseProgress")
                      }}</span>
                      <span class="analytics-current-course__value">{{
                        t("analyticsPage.workspace.courseProgress", {
                          value: formatCourseProgress(
                            selectedCourseProgress?.progress,
                          ),
                        })
                      }}</span>
                    </div>
                    <div class="course-queue__rail">
                      <span
                        class="course-queue__fill"
                        :style="{
                          width: `${selectedCourseProgress?.progress ?? 0}%`,
                          background: getProgressColor(
                            selectedCourseProgress?.progress || 0,
                          ),
                        }"
                      ></span>
                    </div>
                    <p class="analytics-current-course__hint">
                      {{
                        t("analyticsPage.workspace.currentCoursePeer", {
                          value: cohortProgressText,
                        })
                      }}
                    </p>
                  </div>

                  <ul v-if="actionItems.length" class="advice-list">
                    <li v-for="item in actionItems" :key="item">{{ item }}</li>
                  </ul>

                  <div class="decision-actions">
                    <router-link
                      :to="selectedCoursePathRoute"
                      class="decision-link"
                    >
                      {{ t("analyticsPage.workspace.nextStepPrimaryAction") }}
                    </router-link>
                    <router-link
                      :to="selectedCourseRoute"
                      class="decision-link decision-link--soft"
                    >
                      {{
                        t("analyticsPage.workspace.currentCourseDetailAction")
                      }}
                    </router-link>
                  </div>
                </div>

                <aside class="analytics-priority-card__side">
                  <div class="analytics-side-callout">
                    <strong>{{
                      attentionCourse?.name ||
                      weakestMastery?.label ||
                      t("analyticsPage.workspace.focusTitle")
                    }}</strong>
                    <small>{{
                      attentionCourse?.name
                        ? t(
                            "analyticsPage.workspace.signalAttentionCourseDescription",
                            {
                              value: attentionCourse.progress,
                            },
                          )
                        : t("analyticsPage.workspace.focusDescription")
                    }}</small>
                  </div>

                  <div
                    v-if="currentRiskSignals.length"
                    class="analytics-side-card__stack"
                  >
                    <article
                      v-for="item in currentRiskSignals"
                      :key="item.label"
                      class="analytics-side-metric"
                    >
                      <span>{{ item.label }}</span>
                      <strong>{{ item.value }}</strong>
                      <small>{{ item.description }}</small>
                    </article>
                  </div>
                </aside>
              </div>
            </template>
            <div v-else class="analytics-empty analytics-empty--guided">
              <strong>{{
                t("analyticsPage.workspace.adviceEmptyTitle")
              }}</strong>
              <p>{{ t("analyticsPage.workspace.adviceEmptyDescription") }}</p>
              <router-link to="/courses" class="analytics-empty__link">
                {{ t("analyticsPage.workspace.adviceEmptyAction") }}
              </router-link>
            </div>
          </article>
        </div>
</template>

<script setup>
import { inject } from "vue";
import { ANALYTICS_CONTEXT_KEY } from "./useAnalyticsWorkspace";

const ctx = inject(ANALYTICS_CONTEXT_KEY);
const {
  selectedCourseId,
  analyticsLoading,
  t,
  courseProgress,
  cohortProgressText,
  attentionCourse,
  selectedCourseProgress,
  formatCourseProgress,
  selectedCourseRoute,
  selectedCoursePathRoute,
  weakestMastery,
  currentRiskSignals,
  nextActionTitle,
  nextActionDescription,
  actionItems,
  getProgressColor,
} = ctx;
</script>

<style scoped src="./Analytics.part1.scoped.css"></style>
<style scoped src="./Analytics.part2.scoped.css"></style>
<style scoped src="./Analytics.part3.scoped.css"></style>
