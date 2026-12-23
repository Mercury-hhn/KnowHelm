<template>
  <div class="analytics-page system-page">
    <section class="system-hero analytics-hero">
      <div class="system-hero__grid analytics-hero__grid">
        <div>
          <StudentCourseContext
            :eyebrow="t('studentCourseContext.eyebrow')"
            :title="t('analyticsPage.hero.title')"
            :description="t('analyticsPage.hero.subtitle')"
            :course-label="t('common.currentCourse')"
            :course-name="selectedCourseName"
            :course-hint="analyticsCourseHint"
            :primary-label="t('common.returnCourse')"
            :primary-to="selectedCourseRoute"
            :secondary-label="t('common.viewPath')"
            :secondary-to="selectedCoursePathRoute"
            compact
          />
          <div class="analytics-export-actions analytics-export-actions--top">
            <el-button
              type="primary"
              :loading="exportReportLoading"
              @click="handleExportReport"
            >
              {{ t("analyticsPage.export.report") }}
            </el-button>
            <el-button
              plain
              :loading="exportCsvLoading"
              @click="handleExportCSV"
            >
              {{ t("analyticsPage.export.csv") }}
            </el-button>
            <el-button plain @click="handleExportPdf">
              {{ t("analyticsPage.export.pdf") }}
            </el-button>
          </div>
        </div>
      </div>

      <StudentMetricRail :items="analyticsRailItems" compact />
    </section>

    <p v-if="analyticsError" role="alert">
      {{ t("analyticsPage.messages.loadFailed") }}
      <button type="button" @click="resetAndLoad">
        {{ t("common.retry") }}
      </button>
    </p>
    <div class="analytics-layout">
      <section class="analytics-main">
        <AnalyticsDecisionGrid />

        <div class="analytics-row analytics-row--knowledge">
          <article class="system-card analytics-panel analytics-panel--queue">
            <header class="analytics-panel__head">
              <div>
                <span class="analytics-panel__eyebrow">{{
                  t("analyticsPage.workspace.courseQueueEyebrow")
                }}</span>
                <h2>{{ t("analyticsPage.workspace.courseQueueTitle") }}</h2>
              </div>
              <p>{{ t("analyticsPage.workspace.courseQueueDescription") }}</p>
            </header>

            <div v-if="analyticsLoading" class="analytics-placeholder-list">
              <div
                v-for="index in 4"
                :key="`course-placeholder-${index}`"
                class="analytics-placeholder-card"
              ></div>
            </div>
            <div v-else-if="courseProgress.length" class="course-queue">
              <button
                v-for="course in courseProgress"
                :key="course.id"
                type="button"
                class="course-queue__item"
                :class="{ 'is-active': selectedCourseId === course.id }"
                @click="selectCourse(course.id)"
              >
                <div>
                  <strong>{{ course.name }}</strong>
                  <span>{{
                    t("analyticsPage.workspace.courseProgress", {
                      value: formatCourseProgress(course.progress),
                    })
                  }}</span>
                </div>
                <div class="course-queue__rail">
                  <span
                    class="course-queue__fill"
                    :style="{
                      width: `${course.progress ?? 0}%`,
                      background: getProgressColor(course.progress),
                    }"
                  ></span>
                </div>
              </button>
            </div>
            <div v-else class="analytics-empty analytics-empty--guided">
              <strong>{{
                t("analyticsPage.workspace.currentCourseEmptyTitle")
              }}</strong>
              <p>
                {{ t("analyticsPage.workspace.currentCourseEmptyDescription") }}
              </p>
              <router-link to="/courses" class="analytics-empty__link">
                {{ t("analyticsPage.workspace.currentCourseEmptyAction") }}
              </router-link>
            </div>
          </article>

          <article class="system-card analytics-panel">
            <header class="analytics-panel__head">
              <div>
                <span class="analytics-panel__eyebrow">{{
                  t("analyticsPage.workspace.radarEyebrow")
                }}</span>
                <h2>{{ t("analyticsPage.workspace.radarTitle") }}</h2>
              </div>
              <span class="analytics-panel__context">{{
                selectedCourseName
              }}</span>
            </header>
            <div v-if="radarLoading" class="analytics-placeholder-list">
              <div
                v-for="index in 4"
                :key="`radar-placeholder-${index}`"
                class="analytics-placeholder-card analytics-placeholder-card--tight"
              ></div>
            </div>
            <p v-else-if="radarError" role="alert">
              {{ t("analyticsPage.messages.loadFailed") }}
            </p>
            <div v-else-if="hasMasteryActivity" class="mastery-list">
              <article
                v-for="item in masteryRows"
                :key="item.label"
                class="mastery-item"
              >
                <div class="mastery-item__head">
                  <strong>{{ item.label }}</strong>
                  <span>{{ formatCourseProgress(item.mine) }}</span>
                </div>
                <div class="mastery-item__rails">
                  <div class="mastery-item__rail mastery-item__rail--mine">
                    <span :style="{ width: `${item.mine ?? 0}%` }"></span>
                  </div>
                  <div class="mastery-item__rail mastery-item__rail--avg">
                    <span :style="{ width: `${item.average ?? 0}%` }"></span>
                  </div>
                </div>
                <div class="mastery-item__meta">
                  <small>{{ t("knowledgeRadar.legend.mine") }}</small>
                  <small>{{ t("knowledgeRadar.legend.average") }}</small>
                </div>
              </article>
            </div>
            <div v-else class="analytics-empty analytics-empty--stack">
              <strong>{{
                t("analyticsPage.workspace.radarEmptyTitle")
              }}</strong>
              <p>{{ t("analyticsPage.workspace.radarEmptyDescription") }}</p>
            </div>
          </article>
        </div>

        <div class="analytics-row">
          <article class="system-card analytics-panel">
            <header class="analytics-panel__head">
              <div>
                <span class="analytics-panel__eyebrow">{{
                  t("analyticsPage.cards.sevenDays")
                }}</span>
                <h2>{{ t("analyticsPage.cards.trendTitle") }}</h2>
              </div>
              <p>{{ t("analyticsPage.workspace.trendDescription") }}</p>
            </header>

            <div
              v-if="hasTrendActivity"
              class="time-chart"
              :aria-label="t('analyticsPage.cards.trendTitle')"
            >
              <div
                v-for="(hour, index) in timeDistribution"
                :key="index"
                class="time-bar"
                :style="{ height: `${hour.percentage}%` }"
                :title="`${hour.label}: ${formatCourseProgress(hour.value)}`"
              >
                <span class="time-bar__value">{{
                  formatCourseProgress(hour.value)
                }}</span>
                <span class="time-bar__label">{{ hour.label }}</span>
              </div>
            </div>
            <div v-else class="analytics-empty">
              {{ t("analyticsPage.workspace.emptyTrend") }}
            </div>

            <div class="analytics-insights">
              <div class="analytics-insight">
                <Sun :size="18" />
                <span
                  >{{ t("analyticsPage.cards.bestDay") }}
                  <strong>{{ peakDay }}</strong></span
                >
              </div>
              <div class="analytics-insight">
                <TrendingUp :size="18" />
                <span
                  >{{ t("analyticsPage.cards.peerAverage") }}
                  <strong>{{ cohortProgressText }}</strong></span
                >
              </div>
            </div>
          </article>

          <article class="system-card analytics-panel analytics-panel--heatmap">
            <header class="analytics-panel__head">
              <div>
                <span class="analytics-panel__eyebrow">{{
                  t("analyticsPage.workspace.heatmapEyebrow")
                }}</span>
                <h2>{{ t("analyticsPage.workspace.heatmapTitle") }}</h2>
              </div>
              <p>{{ t("analyticsPage.workspace.heatmapDescription") }}</p>
            </header>
            <div v-if="hasHeatmapActivity" class="analytics-heatmap-grid">
              <div
                v-for="cell in heatmapCells"
                :key="cell.id"
                class="analytics-heatmap-cell"
                :class="`is-level-${cell.level}`"
                :title="`${cell.label} · ${cell.count}`"
              >
                <span class="analytics-heatmap-cell__swatch"></span>
                <small>{{ cell.label }}</small>
              </div>
            </div>
            <div v-else class="analytics-empty">
              {{ t("analyticsPage.workspace.emptyTrend") }}
            </div>
          </article>
        </div>

        <article class="system-card analytics-panel">
          <header class="analytics-panel__head">
            <div>
              <span class="analytics-panel__eyebrow">{{
                t("analyticsPage.workspace.leaderboardEyebrow")
              }}</span>
              <h2>{{ t("analyticsPage.cards.leaderboardTitle") }}</h2>
            </div>
            <p>{{ t("analyticsPage.workspace.leaderboardDescription") }}</p>
          </header>
          <p v-if="leaderboardError" role="alert">
            {{ t("analyticsPage.messages.loadFailed") }}
          </p>
          <div v-else-if="leaderboardRows.length" class="analytics-leaderboard">
            <article
              v-for="item in leaderboardRows"
              :key="`${item.rank}-${item.name}`"
              class="analytics-leaderboard__row"
            >
              <span class="analytics-leaderboard__rank">{{
                formatRank(item.rank)
              }}</span>
              <div class="analytics-leaderboard__body">
                <strong>{{ item.name }}</strong>
                <small>{{
                  item.rank === 1
                    ? t("analyticsPage.hero.bestPerformance", { day: "Top" })
                    : t("analyticsPage.cards.peerAverage")
                }}</small>
              </div>
              <span class="analytics-leaderboard__score">{{ item.score }}</span>
            </article>
            <article
              v-if="
                currentLeaderboardUser &&
                !leaderboardRows.some(
                  (item) =>
                    item.rank === Number(currentLeaderboardUser.rank || 0),
                )
              "
              class="analytics-leaderboard__row analytics-leaderboard__row--self"
            >
              <span class="analytics-leaderboard__rank">{{
                formatRank(currentLeaderboardUser.rank)
              }}</span>
              <div class="analytics-leaderboard__body">
                <strong>{{
                  auth.profile?.nickname || auth.profile?.username || "You"
                }}</strong>
                <small>{{ t("analyticsPage.cards.leaderboardTitle") }}</small>
              </div>
              <span class="analytics-leaderboard__score">{{
                formatCourseProgress(currentLeaderboardUser.value)
              }}</span>
            </article>
          </div>
          <div v-else class="analytics-empty analytics-empty--leaderboard">
            <Award :size="20" />
            <strong>{{
              t("analyticsPage.workspace.leaderboardEmptyTitle")
            }}</strong>
            <p>
              {{ t("analyticsPage.workspace.leaderboardEmptyDescription") }}
            </p>
            <small v-if="currentLeaderboardUser" class="analytics-empty__meta">
              {{
                t("analyticsPage.workspace.leaderboardEmptyRank", {
                  rank: currentLeaderboardUser.rank,
                })
              }}
            </small>
            <router-link to="/leaderboard" class="analytics-empty__link">
              {{ t("analyticsPage.workspace.leaderboardEmptyAction") }}
            </router-link>
          </div>
        </article>
      </section>
    </div>
  </div>
</template>

<script setup>
import { provide } from "vue";
import StudentCourseContext from "@/components/student/StudentCourseContext.vue";
import StudentMetricRail from "@/components/student/StudentMetricRail.vue";
import { Flame, Timer, Target, Award, Sun, TrendingUp } from "lucide-vue-next";
import AnalyticsDecisionGrid from "./analytics/AnalyticsDecisionGrid.vue";
import { useAnalyticsWorkspace, ANALYTICS_CONTEXT_KEY } from "./analytics/useAnalyticsWorkspace";

const ctx = useAnalyticsWorkspace();
provide(ANALYTICS_CONTEXT_KEY, ctx);
const {
  selectedCourseId,
  analyticsLoading,
  t,
  auth,
  analyticsError,
  radarError,
  leaderboardError,
  exportReportLoading,
  exportCsvLoading,
  handleExportReport,
  handleExportCSV,
  handleExportPdf,
  analyticsRailItems,
  timeDistribution,
  courseProgress,
  currentLeaderboardUser,
  radarLoading,
  hasTrendActivity,
  hasHeatmapActivity,
  peakDay,
  cohortProgressText,
  selectedCourseName,
  formatCourseProgress,
  selectedCourseRoute,
  selectedCoursePathRoute,
  analyticsCourseHint,
  heatmapCells,
  masteryRows,
  hasMasteryActivity,
  formatRank,
  leaderboardRows,
  getProgressColor,
  selectCourse,
  resetAndLoad,
} = ctx;
</script>

<style scoped src="./analytics/Analytics.part1.scoped.css"></style>

<style scoped src="./analytics/Analytics.part2.scoped.css"></style>

<style scoped src="./analytics/Analytics.part3.scoped.css"></style>
