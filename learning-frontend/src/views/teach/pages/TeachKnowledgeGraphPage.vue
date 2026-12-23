<template>
  <div class="knowledge-graph-page">
    <div class="page-header">
      <div class="header-content">
        <h1 class="page-title">
          <Share2 class="title-icon" :size="20" />
          {{ t("teach.knowledgeGraphPage.title") }}
        </h1>
        <p class="page-subtitle">
          {{ t("teach.knowledgeGraphPage.subtitle") }}
        </p>
        <div
          class="header-insights"
          :aria-label="t('teach.knowledgeGraphPage.aria.status')"
        >
          <span>{{
            t("teach.knowledgeGraphPage.metrics.courses", {
              count: coursesLoading || coursesError ? "—" : courseList.length,
            })
          }}</span>
          <span>{{
            t("teach.knowledgeGraphPage.metrics.nodes", {
              count: loading || graphError ? "—" : graphData.nodes.length,
            })
          }}</span>
          <span>{{
            selectedCourseId
              ? t("teach.knowledgeGraphPage.metrics.bound")
              : t("teach.knowledgeGraphPage.metrics.unselected")
          }}</span>
        </div>
      </div>
    </div>

    <div class="controls-card">
      <div class="panel-heading">
        <span class="panel-kicker">{{
          t("teach.knowledgeGraphPage.panels.controlKicker")
        }}</span>
        <h2>{{ t("teach.knowledgeGraphPage.panels.controlTitle") }}</h2>
        <p>{{ t("teach.knowledgeGraphPage.panels.controlDescription") }}</p>
      </div>
      <div class="controls-grid">
        <label class="control-field">
          <span>{{
            t("teach.knowledgeGraphPage.controls.coursePlaceholder")
          }}</span>
          <el-select
            :model-value="selectedCourseId"
            data-testid="knowledge-course-select"
            popper-class="graph-filter-popper"
            :aria-label="
              t('teach.knowledgeGraphPage.controls.coursePlaceholder')
            "
            :placeholder="
              t('teach.knowledgeGraphPage.controls.coursePlaceholder')
            "
            :disabled="saving"
            @update:model-value="changeCourse"
          >
            <el-option
              v-for="course in courseList"
              :key="course.id"
              :label="course.title"
              :value="course.id"
            />
          </el-select>
        </label>
        <label class="control-field control-field--search">
          <span>{{
            t("teach.knowledgeGraphPage.controls.searchPlaceholder")
          }}</span>
          <el-input
            v-model="searchQuery"
            :disabled="!selectedCourseId || loading || graphError"
            :aria-label="
              t('teach.knowledgeGraphPage.controls.searchPlaceholder')
            "
            :placeholder="
              t('teach.knowledgeGraphPage.controls.searchPlaceholder')
            "
            clearable
            @keyup.enter="handleSearch"
          >
            <template #prefix>
              <Search :size="20" />
            </template>
          </el-input>
        </label>
        <el-button
          class="extract-btn"
          data-testid="knowledge-extract-button"
          type="primary"
          :disabled="!selectedCourseId || saving || saveUnknown"
          @click="showExtractDialog = true"
        >
          <Plus :size="20" />
          {{ t("teach.knowledgeGraphPage.controls.extract") }}
        </el-button>
      </div>
      <div v-if="coursesError" class="contract-error" role="alert">
        <p>{{ t("teach.knowledgeGraphPage.contract.coursesFailed") }}</p>
        <el-button :disabled="coursesLoading" @click="loadCourses">{{
          t("common.retry")
        }}</el-button>
      </div>
    </div>

    <div class="graph-card">
      <div class="graph-card__heading">
        <div>
          <span class="panel-kicker">{{
            t("teach.knowledgeGraphPage.panels.canvasKicker")
          }}</span>
          <h2>{{ t("teach.knowledgeGraphPage.panels.canvasTitle") }}</h2>
        </div>
        <span class="graph-status">
          {{
            graphData.nodes.length
              ? t("teach.knowledgeGraphPage.graph.nodeCount", {
                  count: graphData.nodes.length,
                })
              : t("teach.knowledgeGraphPage.graph.waiting")
          }}
        </span>
      </div>
      <div v-if="loading" class="loading-state">
        <Loader2 class="spin" :size="20" />
        <p>{{ t("teach.knowledgeGraphPage.states.loading") }}</p>
      </div>

      <div
        v-else-if="graphError"
        class="empty-state contract-error"
        role="alert"
      >
        <p>{{ t("teach.knowledgeGraphPage.contract.graphFailed") }}</p>
        <el-button @click="loadGraphData">{{ t("common.retry") }}</el-button>
      </div>

      <div v-else-if="!selectedCourseId" class="empty-state">
        <LayoutDashboard :size="20" />
        <h3>{{ t("teach.knowledgeGraphPage.states.selectCourseTitle") }}</h3>
        <p>
          {{ t("teach.knowledgeGraphPage.states.selectCourseDescription") }}
        </p>
        <span class="empty-hint">{{
          t("teach.knowledgeGraphPage.states.selectCourseHint")
        }}</span>
      </div>

      <div v-else-if="graphData.nodes.length === 0" class="empty-state">
        <FilePlus :size="20" />
        <h3>{{ t("teach.knowledgeGraphPage.states.emptyTitle") }}</h3>
        <p>{{ t("teach.knowledgeGraphPage.states.emptyDescription") }}</p>
        <el-button
          type="primary"
          class="empty-action"
          @click="showExtractDialog = true"
        >
          {{ t("teach.knowledgeGraphPage.controls.extract") }}
        </el-button>
      </div>

      <div v-else ref="graphContainer" class="graph-container">
        <svg ref="graphSvg" class="graph-svg" aria-hidden="true"></svg>
      </div>

      <section v-if="graphNodeRows.length" class="graph-list">
        <div class="graph-list__head">
          <h3>{{ t("teach.knowledgeGraphPage.panels.canvasTitle") }}</h3>
          <span>
            {{
              t("teach.knowledgeGraphPage.graph.nodeCount", {
                count: graphNodeRows.length,
              })
            }}
          </span>
        </div>
        <div class="graph-list__body">
          <button
            v-for="node in filteredGraphNodeRows"
            :key="node.id"
            type="button"
            class="graph-list__item"
            :class="{
              'is-active':
                selectedNode && String(selectedNode.id) === String(node.id),
            }"
            :aria-label="
              t('teach.knowledgeGraphPage.search.locateAria', {
                name: node.name,
              })
            "
            @click="focusNode(node.id)"
          >
            <div class="graph-list__copy">
              <strong>{{ node.name }}</strong>
              <p>
                {{
                  node.description ||
                  t("teach.knowledgeGraphPage.search.emptyDescription")
                }}
              </p>
            </div>
            <div class="graph-list__meta">
              <el-tag :type="getTypeTagType(node.type)" size="small">
                {{ node.typeLabel }}
              </el-tag>
              <small v-if="node.sectionId">
                {{ t("teach.knowledgeGraphPage.detail.section") }}:
                {{ node.sectionId }}
              </small>
              <small v-else-if="node.resourceId">
                {{ t("teach.knowledgeGraphPage.detail.resource") }}:
                {{ node.resourceId }}
              </small>
            </div>
          </button>
        </div>
      </section>

      <div v-if="graphData.nodes.length" class="graph-legend" role="tablist">
        <button
          type="button"
          class="legend-chip"
          :class="{ 'is-active': activeTypeFilter === 'ALL' }"
          @click="activeTypeFilter = 'ALL'"
        >
          <span>{{ t("teach.knowledgeGraphPage.filters.all") }}</span>
          <small class="tabular-nums">{{ graphNodeRows.length }}</small>
        </button>
        <button
          type="button"
          class="legend-chip"
          :class="{ 'is-active': activeTypeFilter === 'CONCEPT' }"
          @click="activeTypeFilter = activeTypeFilter === 'CONCEPT' ? 'ALL' : 'CONCEPT'"
        >
          <span class="legend-dot concept"></span>
          <span>{{ t("teach.knowledgeGraphPage.legend.concept") }}</span>
        </button>
        <button
          type="button"
          class="legend-chip"
          :class="{ 'is-active': activeTypeFilter === 'SKILL' }"
          @click="activeTypeFilter = activeTypeFilter === 'SKILL' ? 'ALL' : 'SKILL'"
        >
          <span class="legend-dot skill"></span>
          <span>{{ t("teach.knowledgeGraphPage.legend.skill") }}</span>
        </button>
        <button
          type="button"
          class="legend-chip"
          :class="{ 'is-active': activeTypeFilter === 'TOPIC' }"
          @click="activeTypeFilter = activeTypeFilter === 'TOPIC' ? 'ALL' : 'TOPIC'"
        >
          <span class="legend-dot topic"></span>
          <span>{{ t("teach.knowledgeGraphPage.legend.topic") }}</span>
        </button>
      </div>
    </div>

    <div
      v-if="searchError"
      class="search-results-card contract-error"
      role="alert"
    >
      <p>{{ t("teach.knowledgeGraphPage.contract.searchFailed") }}</p>
      <el-button @click="handleSearch">{{ t("common.retry") }}</el-button>
    </div>
    <p v-else-if="searchDone && !searchResults.length" role="status">
      {{ t("teach.knowledgeGraphPage.contract.searchEmpty") }}
    </p>
    <div v-if="searchResults.length" class="search-results-card">
      <h3 class="section-title">
        {{ t("teach.knowledgeGraphPage.search.title") }}
      </h3>
      <div class="results-list">
        <button
          v-for="item in searchResults"
          :key="item.id"
          type="button"
          class="result-item"
          :aria-label="
            t('teach.knowledgeGraphPage.search.locateAria', { name: item.name })
          "
          @click="focusNode(item.id)"
        >
          <div class="result-icon">
            <Ticket :size="20" />
          </div>
          <div class="result-content">
            <h4>{{ item.name }}</h4>
            <p>
              {{
                item.description ||
                t("teach.knowledgeGraphPage.search.emptyDescription")
              }}
            </p>
          </div>
          <el-tag
            class="result-tag"
            :type="getTypeTagType(item.type)"
            size="small"
            >{{ item.type }}</el-tag
          >
        </button>
      </div>
    </div>

    <TeachKnowledgeBindDialog />

    <TeachKnowledgeExtractDialog />

    <TeachKnowledgeSideRail />
  </div>
</template>

<script setup>
import { provide } from "vue";
import { ref, onMounted, onUnmounted, watch, nextTick, computed } from "vue";
import {
  Share2,
  Search,
  Plus,
  Loader2,
  LayoutDashboard,
  FilePlus,
  Ticket,
} from "lucide-vue-next";
import TeachKnowledgeBindDialog from "./knowledgeGraph/TeachKnowledgeBindDialog.vue";
import TeachKnowledgeExtractDialog from "./knowledgeGraph/TeachKnowledgeExtractDialog.vue";
import TeachKnowledgeSideRail from "./knowledgeGraph/TeachKnowledgeSideRail.vue";
import { useTeachKnowledgeGraph, TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY } from "./knowledgeGraph/useTeachKnowledgeGraph";

const ctx = useTeachKnowledgeGraph();
provide(TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY, ctx);
const {
  t, auth, disposed, accountEpoch, scopeEpoch, graphEpoch, searchEpoch, extractEpoch,
  qaEpoch, coursesEpoch, renderEpoch, extractController, qaController, authorized,
  snapshot, current, coursesLoading, coursesError, graphError, searchError, searchDone,
  bindError, extractError, saveError, saveUnknown, loading, selectedCourseId,
  courseList, graphData, searchQuery, qaInput, qaAsking, qaHistory, qaHistoryRef,
  searchResults, graphContainer, graphSvg, selectedNode, showExtractDialog,
  extractContent, extracting, extractedEntities, extractedRelations, extractedMeta,
  bindOptionsLoading, sectionOptions, resourceOptions, bindSectionId, bindResourceId,
  filteredResourceOptions, resolveNodeId, selectedNodeRelations, graphNodeRows,
  getResourceLabel, normalizeListPayload, loadBindOptions, resetExtractedState,
  resetExtractDialogState, showPreviewDialog, saving, getTypeTagType, loadCourses,
  loadGraphData, handleSearch, handleExtract, stopExtract, removeEntity, handleSave,
  closePreview, hasDraft, changeCourse, simulation, svgSelection, zoomBehavior, d3Lib,
  focusResetTimeoutId, focusMotionRunId, REDUCED_MOTION_QUERY, prefersReducedMotion,
  ensureD3, clearFocusResetTimeout, interruptGraphMotion, resetFocusedNodeVisuals,
  applyFocusedNodeVisuals, cancelFocusMotion, cleanupGraphMotion, focusNode,
  resolveThemeColor, renderGraph, getNodeColor, resetAccount, protectUnload, stopQa,
  askQuestion,
} = ctx;

const activeTypeFilter = ref("ALL");
const filteredGraphNodeRows = computed(() => {
  if (activeTypeFilter.value === "ALL") return graphNodeRows.value;
  return graphNodeRows.value.filter(
    (node) => String(node.type || "").toUpperCase() === activeTypeFilter.value,
  );
});
</script>

<style scoped src="./knowledgeGraph/TeachKnowledgeGraphPage.part1.scoped.css"></style>

<style scoped src="./knowledgeGraph/TeachKnowledgeGraphPage.part2.scoped.css"></style>

<style scoped src="./knowledgeGraph/TeachKnowledgeGraphPage.part3.scoped.css"></style>
