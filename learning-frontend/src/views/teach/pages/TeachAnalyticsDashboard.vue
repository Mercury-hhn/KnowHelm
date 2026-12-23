<template>
  <div class="analytics-dashboard">
    <section class="page-header">
      <div class="header-content">
        <div class="header-copy">
          <h1 class="page-title">
            <BarChart3 class="title-icon" :size="20" aria-hidden="true" />
            {{ t("teachAnalyticsDashboard.hero.title") }}
          </h1>
          <p class="page-subtitle">
            {{ t("teachAnalyticsDashboard.hero.subtitle") }}
          </p>
        </div>
      </div>

      <div class="header-toolbar">
        <div class="period-selector">
          <span class="period-label">{{
            t("teachAnalyticsDashboard.period.label")
          }}</span>
          <div
            class="period-pills"
            role="tablist"
            :aria-label="t('teachAnalyticsDashboard.period.aria')"
          >
            <button
              v-for="option in PERIOD_OPTIONS"
              :key="option.value"
              type="button"
              role="tab"
              class="period-pill"
              :class="{ 'is-active': period === option.value }"
              :aria-selected="period === option.value"
              @click="setPeriod(option.value)"
            >
              {{ option.label }}
            </button>
          </div>
        </div>

        <el-button
          class="export-button"
          :loading="exporting"
          :disabled="!exportReady || exporting"
          @click="exportExcel"
        >
          <Download :size="18" />
          {{ t("teachAnalyticsDashboard.actions.export") }}
        </el-button>
        <el-button
          class="export-button"
          :loading="exportingPdf"
          :disabled="!pdfReady"
          @click="exportPdf"
        >
          <Download :size="18" />
          {{ t("teachAnalyticsDashboard.actions.exportPdf") }}
        </el-button>
      </div>
    </section>

    <p class="contract-hint">
      {{
        rangeSnapshot
          ? t("teachAnalyticsDashboard.contract.range", rangeSnapshot)
          : t("common.loading")
      }}
      {{ t("teachAnalyticsDashboard.contract.sectionRange") }}
    </p>
    <p v-if="!pdfReady" class="contract-hint">
      PDF ·
      {{ t("teachAnalyticsDashboard.contract.exportUnavailable") }}
    </p>
    <div
      v-if="dashboardError"
      class="dashboard-state dashboard-state--error"
      role="alert"
    >
      <AlertTriangle :size="24" aria-hidden="true" />
      <div>
        <strong>{{ t("teachAnalyticsDashboard.messages.loadFailed") }}</strong>
        <p>{{ t("teachAnalyticsDashboard.messages.loadFailedHint") }}</p>
      </div>
      <el-button type="primary" @click="loadDashboard">
        {{ t("teachAnalyticsDashboard.actions.retry") }}
      </el-button>
    </div>

    <template v-else>
      <div
        v-if="dashboardPartialFailure"
        class="dashboard-state dashboard-state--warning"
        role="status"
      >
        <AlertTriangle :size="20" aria-hidden="true" />
        <span>{{
          t("teachAnalyticsDashboard.messages.partialLoadFailed")
        }}</span>
        <el-button text type="warning" @click="loadDashboard">
          {{ t("teachAnalyticsDashboard.actions.retry") }}
        </el-button>
      </div>

      <p v-if="!sourceKnown.report" role="alert">
        {{ t("teachAnalyticsDashboard.contract.unavailable") }}
      </p>
      <section class="summary-cards">
        <article class="summary-card">
          <div class="card-icon students"><User :size="18" /></div>
          <div class="card-content">
            <span class="card-value">{{ stats.totalStudents ?? "—" }}</span>
            <span class="card-label">{{
              t("teachAnalyticsDashboard.summary.students.label")
            }}</span>
            <small class="card-note">{{
              t("teachAnalyticsDashboard.summary.students.note")
            }}</small>
          </div>
        </article>
        <article class="summary-card">
          <div class="card-icon active"><TrendingUp :size="18" /></div>
          <div class="card-content">
            <span class="card-value">{{
              formatPercent(stats.activeRate)
            }}</span>
            <span class="card-label">{{
              t("teachAnalyticsDashboard.summary.activeRate.label")
            }}</span>
            <small class="card-note">{{
              t("teachAnalyticsDashboard.summary.activeRate.note")
            }}</small>
          </div>
        </article>
        <article class="summary-card">
          <div class="card-icon completion"><CheckCircle :size="18" /></div>
          <div class="card-content">
            <span class="card-value">{{
              formatPercent(stats.completionRate)
            }}</span>
            <span class="card-label">{{
              t("teachAnalyticsDashboard.summary.completionRate.label")
            }}</span>
            <small class="card-note">{{
              t("teachAnalyticsDashboard.summary.completionRate.note")
            }}</small>
          </div>
        </article>
        <article class="summary-card">
          <div class="card-icon risk"><AlertTriangle :size="18" /></div>
          <div class="card-content">
            <span class="card-value">{{ stats.riskCount ?? "—" }}</span>
            <span class="card-label">{{
              t("teachAnalyticsDashboard.summary.risk.label")
            }}</span>
            <small class="card-note">{{
              t("teachAnalyticsDashboard.summary.risk.note")
            }}</small>
          </div>
        </article>
      </section>

      <TeachAnalyticsEvaluationGrid />

      <section class="insight-grid">
        <article class="panel-card panel-card--trend">
          <header class="panel-head">
            <div>
              <h2>{{ t("teachAnalyticsDashboard.contract.trendsRaw") }}</h2>
              <p>{{ t("teachAnalyticsDashboard.contract.trendsRaw") }}</p>
            </div>
          </header>
          <div
            v-if="hasTrendChartData"
            ref="trendChartRef"
            class="chart-container chart-container--trend"
          ></div>
          <div v-else class="chart-empty">
            <strong>{{
              t("teachAnalyticsDashboard.chartEmpty.trendTitle")
            }}</strong>
            <span>{{
              t("teachAnalyticsDashboard.chartEmpty.trendDescription")
            }}</span>
          </div>
        </article>

        <article class="panel-card panel-card--focus">
          <header class="panel-head">
            <div>
              <h2>{{ t("teachAnalyticsDashboard.focus.title") }}</h2>
              <p>{{ t("teachAnalyticsDashboard.focus.description") }}</p>
            </div>
          </header>

          <ul class="focus-list">
            <li v-for="note in focusNotes" :key="note" class="focus-item">
              <span class="focus-dot"></span>
              <span>{{ note }}</span>
            </li>
          </ul>

          <div class="focus-metrics">
            <article class="focus-metric">
              <span class="focus-metric__label">{{
                t("teachAnalyticsDashboard.focus.stable")
              }}</span>
              <strong>{{ "—" }}</strong>
            </article>
            <article class="focus-metric">
              <span class="focus-metric__label">{{
                t("teachAnalyticsDashboard.focus.difficult")
              }}</span>
              <strong>{{
                sourceKnown.sections ? difficultSections.length : "—"
              }}</strong>
            </article>
            <article class="focus-metric">
              <span class="focus-metric__label">{{
                t("teachAnalyticsDashboard.focus.risk")
              }}</span>
              <strong>{{ sourceKnown.report ? riskRows.length : "—" }}</strong>
            </article>
          </div>
        </article>
      </section>

      <section class="analysis-grid">
        <article class="panel-card">
          <header class="panel-head">
            <div>
              <h2>
                {{ t("teachAnalyticsDashboard.analysis.difficulty.title") }}
              </h2>
              <p>
                {{
                  t("teachAnalyticsDashboard.analysis.difficulty.description")
                }}
              </p>
            </div>
          </header>
          <div
            v-if="hasSectionChartData"
            ref="difficultyChartRef"
            class="chart-container"
          ></div>
          <div v-else class="chart-empty">
            <strong>{{
              t("teachAnalyticsDashboard.chartEmpty.sectionTitle")
            }}</strong>
            <span>{{
              t("teachAnalyticsDashboard.chartEmpty.sectionDescription")
            }}</span>
          </div>
        </article>

        <article class="panel-card">
          <header class="panel-head">
            <div>
              <h2>{{ t("teachAnalyticsDashboard.analysis.heatmap.title") }}</h2>
              <p>
                {{ t("teachAnalyticsDashboard.analysis.heatmap.description") }}
              </p>
            </div>
          </header>
          <div
            v-if="hasTrendChartData"
            class="chart-shell chart-shell--heatmap"
          >
            <div
              ref="heatmapRef"
              class="chart-container chart-container--heatmap"
            ></div>
            <div
              class="heatmap-legend"
              role="img"
              :aria-label="
                t('teachAnalyticsDashboard.analysis.heatmap.description')
              "
            >
              <span>0</span>
              <span class="heatmap-legend__swatch" aria-hidden="true"></span>
              <span>{{ heatmapLegendMax }}</span>
            </div>
          </div>
          <div v-else class="chart-empty chart-empty--compact">
            <strong>{{
              t("teachAnalyticsDashboard.chartEmpty.heatmapTitle")
            }}</strong>
            <span>{{
              t("teachAnalyticsDashboard.chartEmpty.heatmapDescription")
            }}</span>
          </div>
        </article>
      </section>

      <TeachAnalyticsRosterGrid />

      <section class="panel-card panel-card--table">
        <header class="panel-head">
          <div>
            <h2>{{ t("teachAnalyticsDashboard.table.title") }}</h2>
            <p>{{ t("teachAnalyticsDashboard.table.description") }}</p>
          </div>
        </header>

        <p>
          {{ t("teachAnalyticsDashboard.contract.classSummary") }} ·
          {{ t("teachAnalyticsDashboard.contract.derivedUnavailable") }}
        </p>
        <div class="table-shell">
          <el-table
            v-loading="loading"
            :data="studentDetails"
            stripe
            max-height="420"
          >
            <el-table-column
              prop="name"
              :label="t('teachAnalyticsDashboard.contract.className')"
              min-width="160"
            />
            <el-table-column
              prop="activities"
              :label="t('teachAnalyticsDashboard.contract.activityCount')"
              width="140"
              ><template #default="{ row }">{{
                textValue(row.activities)
              }}</template></el-table-column
            >
            <el-table-column
              prop="submissionRate"
              :label="t('teachAnalyticsDashboard.contract.completionRate')"
              width="120"
            >
              <template #default="{ row }">{{
                formatPercent(row.submissionRate)
              }}</template>
            </el-table-column>
            <el-table-column
              :label="t('teachAnalyticsDashboard.table.status')"
              width="110"
            >
              <template #default="{ row }">
                <el-tag
                  :type="
                    row.risk == null ? 'info' : row.risk ? 'danger' : 'success'
                  "
                  size="small"
                >
                  {{
                    row.risk == null
                      ? "—"
                      : row.risk
                        ? t("teachAnalyticsDashboard.table.risk")
                        : t("teachAnalyticsDashboard.table.normal")
                  }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>

      <p class="contract-hint">
        {{ t("teachAnalyticsDashboard.contract.scopeRequired") }}
      </p>
      <TeachAnalyticsExtensionGrid />
      <section
        class="data-tables"
        :aria-label="t('teachAnalyticsDashboard.contract.dataTable')"
      >
        <details
          v-for="dataset in dataTables"
          :key="dataset.key"
          class="panel-card"
          open
        >
          <summary>
            {{ dataset.title }} ·
            {{ t("teachAnalyticsDashboard.contract.dataTable") }}
          </summary>
          <p v-if="!dataset.known">
            {{ t("teachAnalyticsDashboard.contract.unavailable") }}
          </p>
          <p v-else-if="!dataset.rows.length">
            {{ t("teachAnalyticsDashboard.contract.noSamples") }}
          </p>
          <div v-else class="table-shell" tabindex="0">
            <table>
              <caption>
                {{
                  dataset.scope
                }}
              </caption>
              <thead>
                <tr>
                  <th v-for="column in dataset.columns" :key="column">
                    {{ column }}
                  </th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(row, index) in dataset.rows" :key="index">
                  <td v-for="(value, cell) in row" :key="cell">
                    {{ value ?? "—" }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </details>
      </section>
    </template>
  </div>
</template>

<script setup>
import { provide } from "vue";
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import {
  AlertTriangle,
  BarChart3,
  CheckCircle,
  Download,
  TrendingUp,
  User,
} from "lucide-vue-next";
import TeachAnalyticsEvaluationGrid from "./analyticsDashboard/TeachAnalyticsEvaluationGrid.vue";
import TeachAnalyticsRosterGrid from "./analyticsDashboard/TeachAnalyticsRosterGrid.vue";
import TeachAnalyticsExtensionGrid from "./analyticsDashboard/TeachAnalyticsExtensionGrid.vue";
import { useTeachAnalyticsDashboard, TEACHANALYTICSDASHBOARD_CONTEXT_KEY } from "./analyticsDashboard/useTeachAnalyticsDashboard";

const ctx = useTeachAnalyticsDashboard();
provide(TEACHANALYTICSDASHBOARD_CONTEXT_KEY, ctx);
const {
  t, router, auth, epoch, dashboardRequest, disposed, heatmapRequest, timelineRequest,
  funnelRequest, current, known, numeric, textValue, validDataset, sourceKnown,
  heatmapData, timelineData, funnelData, heatmapError, timelineError, funnelError,
  rangeSnapshot, exportReady, pdfReady, period, loading, dashboardError,
  dashboardPartialFailure, exporting, exportingPdf, stats, studentDetails, riskRoster,
  trendsPayload, sectionStats, copilotItems, evaluationData, trendChartRef,
  difficultyChartRef, heatmapRef, heatmapLegendMax, heatmapExRef, timelineChartRef,
  funnelChartRef, heatmapClassId, heatmapCourseId, timelineStudentId, timelineDays,
  funnelCourseId, loadingHeatmap, loadingTimeline, loadingFunnel, heatmapExChart,
  timelineChart, funnelChart, trendChart, difficultyChart, heatmapChart, echartsLib,
  transparencyMediaQuery, reducedTransparencyQuery, getTransparencyMediaQuery,
  prefersReducedTransparency, chartTooltipSurface, reduceMotion, applyChartTheme,
  extensionScopes, dataTables, PERIOD_OPTIONS, setPeriod, riskRows, stableRows,
  difficultSections, evaluationSummary, evaluationComparison, evaluationFeatures,
  evaluationCourses, hasTrendChartData, hasSectionChartData, openEvidence,
  difficultyLabel, difficultyPercent, formatPercent, formatHours, formatSigned,
  featureLabel, eventLabel, focusNotes, ensureEcharts, resolveRange, formatShortDate,
  normalizeTrendSeries, buildStudentRows, loadDashboard, updateCharts, exportExcel,
  exportPdf, ensureNewCharts, loadHeatmap, loadTimeline, loadFunnel, initCharts,
  handleResize, handleTransparencyPreferenceChange, themeObserver, clearCharts,
} = ctx;
</script>

<style scoped src="./analyticsDashboard/TeachAnalyticsDashboard.part1.scoped.css"></style>

<style scoped src="./analyticsDashboard/TeachAnalyticsDashboard.part2.scoped.css"></style>

<style scoped src="./analyticsDashboard/TeachAnalyticsDashboard.part3.scoped.css"></style>
