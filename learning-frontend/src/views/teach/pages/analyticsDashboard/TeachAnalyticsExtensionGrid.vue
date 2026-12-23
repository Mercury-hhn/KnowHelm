<template>
      <section class="extension-grid">
        <article class="panel-card">
          <header class="panel-head">
            <div>
              <h2>
                {{ t("teachAnalyticsDashboard.extensionCharts.heatmap.title") }}
              </h2>
              <p>
                {{
                  t(
                    "teachAnalyticsDashboard.extensionCharts.heatmap.description",
                  )
                }}
              </p>
            </div>
            <div class="panel-actions">
              <el-input
                v-model.number="heatmapClassId"
                :placeholder="t('teachAnalyticsDashboard.extension.classId')"
                class="control-input control-input--compact"
                type="number"
              />
              <el-input
                v-model.number="heatmapCourseId"
                :placeholder="
                  t('teachAnalyticsDashboard.extension.optionalCourseId')
                "
                class="control-input"
                type="number"
              />
              <el-button
                size="small"
                :loading="loadingHeatmap"
                @click="loadHeatmap"
                >{{ t("teachAnalyticsDashboard.extension.load") }}</el-button
              >
            </div>
          </header>
          <p v-if="heatmapError" role="alert">
            {{ t("teachAnalyticsDashboard.contract.unavailable") }}
          </p>
          <div
            v-if="heatmapClassId"
            ref="heatmapExRef"
            class="chart-container chart-container--heatmap"
          ></div>
          <div v-else class="chart-empty chart-empty--compact">
            <strong>{{
              t("teachAnalyticsDashboard.chartEmpty.inputRequiredTitle")
            }}</strong>
            <span>{{
              t("teachAnalyticsDashboard.chartEmpty.heatmapInputDescription")
            }}</span>
          </div>
        </article>

        <article class="panel-card">
          <header class="panel-head">
            <div>
              <h2>
                {{
                  t("teachAnalyticsDashboard.extensionCharts.timeline.title")
                }}
              </h2>
              <p>
                {{
                  t(
                    "teachAnalyticsDashboard.extensionCharts.timeline.description",
                  )
                }}
              </p>
            </div>
            <div class="panel-actions">
              <el-input
                v-model.number="timelineStudentId"
                :placeholder="t('teachAnalyticsDashboard.extension.studentId')"
                class="control-input control-input--compact"
                type="number"
              />
              <el-select
                v-model="timelineDays"
                :placeholder="t('teachAnalyticsDashboard.period.label')"
                class="control-input control-input--compact"
              >
                <el-option
                  :label="
                    t('teachAnalyticsDashboard.extensionCharts.timeline.days7')
                  "
                  :value="7"
                />
                <el-option
                  :label="
                    t('teachAnalyticsDashboard.extensionCharts.timeline.days30')
                  "
                  :value="30"
                />
                <el-option
                  :label="
                    t('teachAnalyticsDashboard.extensionCharts.timeline.days90')
                  "
                  :value="90"
                />
              </el-select>
              <el-button
                size="small"
                :loading="loadingTimeline"
                @click="loadTimeline"
                >{{ t("teachAnalyticsDashboard.extension.load") }}</el-button
              >
            </div>
          </header>
          <p v-if="timelineError" role="alert">
            {{ t("teachAnalyticsDashboard.contract.unavailable") }}
          </p>
          <div
            v-if="timelineStudentId"
            ref="timelineChartRef"
            class="chart-container chart-container--compact"
          ></div>
          <div v-else class="chart-empty chart-empty--compact">
            <strong>{{
              t("teachAnalyticsDashboard.chartEmpty.inputRequiredTitle")
            }}</strong>
            <span>{{
              t("teachAnalyticsDashboard.chartEmpty.timelineInputDescription")
            }}</span>
          </div>
        </article>

        <article class="panel-card">
          <header class="panel-head">
            <div>
              <h2>
                {{ t("teachAnalyticsDashboard.extensionCharts.funnel.title") }}
              </h2>
              <p>
                {{
                  t(
                    "teachAnalyticsDashboard.extensionCharts.funnel.description",
                  )
                }}
              </p>
            </div>
            <div class="panel-actions">
              <el-input
                v-model.number="funnelCourseId"
                :placeholder="t('teachAnalyticsDashboard.extension.courseId')"
                class="control-input control-input--compact"
                type="number"
              />
              <el-button
                size="small"
                :loading="loadingFunnel"
                @click="loadFunnel"
                >{{ t("teachAnalyticsDashboard.extension.load") }}</el-button
              >
            </div>
          </header>
          <p v-if="funnelError" role="alert">
            {{ t("teachAnalyticsDashboard.contract.unavailable") }}
          </p>
          <div
            v-if="funnelCourseId"
            ref="funnelChartRef"
            class="chart-container chart-container--heatmap"
          ></div>
          <div v-else class="chart-empty chart-empty--compact">
            <strong>{{
              t("teachAnalyticsDashboard.chartEmpty.inputRequiredTitle")
            }}</strong>
            <span>{{
              t("teachAnalyticsDashboard.chartEmpty.funnelInputDescription")
            }}</span>
          </div>
        </article>
      </section>
</template>

<script setup>
import { inject } from "vue";
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import { TEACHANALYTICSDASHBOARD_CONTEXT_KEY } from "./useTeachAnalyticsDashboard";

const ctx = inject(TEACHANALYTICSDASHBOARD_CONTEXT_KEY);
const {
  t, heatmapError, timelineError, funnelError, period, loading, heatmapExRef,
  timelineChartRef, funnelChartRef, heatmapClassId, heatmapCourseId, timelineStudentId,
  timelineDays, funnelCourseId, loadingHeatmap, loadingTimeline, loadingFunnel,
  loadHeatmap, loadTimeline, loadFunnel,
} = ctx;
</script>

<style scoped src="./TeachAnalyticsDashboard.part1.scoped.css"></style>
<style scoped src="./TeachAnalyticsDashboard.part2.scoped.css"></style>
<style scoped src="./TeachAnalyticsDashboard.part3.scoped.css"></style>
