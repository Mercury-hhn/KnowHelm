<template>
  <div class="learning-path-page">
    <StudentCourseContext
      :eyebrow="t('studentCourseContext.eyebrow')"
      :title="t('learningPathPage.hero.title')"
      :description="t('learningPathPage.hero.subtitle')"
      :course-label="t('common.currentCourse')"
      :course-name="selectedCourseTitle"
      :course-hint="learningPathCourseHint"
      :primary-label="t('common.returnCourse')"
      :primary-to="selectedCourseCourseDetailTo"
      :secondary-label="t('learningPathPage.summary.continueNode')"
      :secondary-to="nextNodeTo"
      compact
    />

    <LearningPathControlPanel />

    <section
      v-if="loading && !sortedNodes.length"
      class="workspace-panel loading-state"
    >
      <Loader2 class="spin" :size="20" />
      <p>{{ t("learningPathPage.states.loading") }}</p>
    </section>

    <section
      v-if="loadError"
      class="workspace-panel path-error-state"
      role="alert"
      aria-live="polite"
    >
      <TaskStatePanel
        tone="error"
        icon="alert"
        :title="t('learningPathPage.messages.loadFailed')"
        :description="t('learningPathPage.states.loadErrorDescription')"
        :primary-label="t('common.retry')"
        @primary="retryLoad"
      />
    </section>

    <section v-if="pathData" class="workspace-panel path-panel">
      <div class="panel-title">
        <span>{{ t("learningPathPage.sections.nodesTitle") }}</span>
        <div class="edit-actions">
          <button
            type="button"
            class="mini-btn"
            :disabled="loading || !selectedCourse"
            @click="diffDrawerOpen = true"
          >
            <Sparkles :size="14" /> {{ t("learningPathPage.proposal.trigger") }}
          </button>
          <button
            v-if="!editMode"
            type="button"
            class="mini-btn"
            :disabled="loading || pathLoadError || preparingEdit"
            @click="enterEditMode"
          >
            <Pencil :size="14" /> {{ t("learningPathPage.editor.editPath") }}
          </button>
          <template v-else>
            <button
              type="button"
              class="mini-btn"
              :disabled="savingEdit"
              @click="cancelEdit"
            >
              {{ t("common.cancel") }}
            </button>
            <button
              type="button"
              class="mini-btn mini-btn--primary"
              :disabled="savingEdit || saveUnknown || !editDirty"
              @click="saveEdit"
            >
              {{
                savingEdit
                  ? t("learningPathPage.editor.saving")
                  : t("common.save")
              }}
            </button>
          </template>
        </div>
      </div>

      <p v-if="editError" class="editor-notice" role="alert">{{ editError }}</p>
      <p v-if="saveNotice" class="editor-notice" role="status">
        {{ saveNotice }}
      </p>
      <div v-if="saveUnknown" class="editor-notice" role="alert">
        <p>{{ t("learningPathPage.contract.saveUnknown") }}</p>
        <button
          type="button"
          class="mini-btn"
          :disabled="savingEdit"
          @click="recoverSave"
        >
          {{ t("learningPathPage.contract.recheck") }}
        </button>
      </div>
      <p v-if="pathLoadError" class="editor-notice">
        {{ t("learningPathPage.contract.stale") }}
      </p>
      <div v-if="editMode" class="edit-hint">
        <Info :size="14" /> {{ t("learningPathPage.editor.hint") }}
        {{ t("learningPathPage.contract.estimatePolicy") }}
      </div>

      <div v-if="editMode" class="editable-list">
        <div
          v-for="(node, index) in editingNodes"
          :key="node.sectionId || node.knowledgePointId || index"
          class="edit-node"
        >
          <span class="edit-order">#{{ index + 1 }}</span>
          <div class="edit-node-info">
            <strong>{{ node.title }}</strong>
            <span class="edit-node-meta"
              >{{ getTypeLabel(node.type) }} ·
              {{
                t("learningPathPage.nodes.durationValue", {
                  value: node.estimatedMinutes,
                })
              }}</span
            >
          </div>
          <div class="edit-node-actions">
            <button
              type="button"
              class="icon-btn"
              :disabled="savingEdit || saveUnknown || index === 0"
              @click="moveNode(index, -1)"
              :title="t('learningPathPage.editor.moveUp')"
            >
              <ArrowUp :size="14" />
            </button>
            <button
              type="button"
              class="icon-btn"
              :disabled="
                savingEdit || saveUnknown || index === editingNodes.length - 1
              "
              @click="moveNode(index, 1)"
              :title="t('learningPathPage.editor.moveDown')"
            >
              <ArrowDown :size="14" />
            </button>
            <button
              type="button"
              class="icon-btn danger"
              :disabled="savingEdit || saveUnknown"
              @click="removeNode(index)"
              :title="t('learningPathPage.editor.remove')"
            >
              <Trash2 :size="14" />
            </button>
          </div>
        </div>

        <div v-if="availableSectionsToAdd.length" class="add-node-row">
          <el-select
            v-model="nodeToAdd"
            :disabled="savingEdit || saveUnknown"
            :placeholder="t('learningPathPage.editor.addSectionPlaceholder')"
            size="small"
            class="add-node-select"
          >
            <el-option
              v-for="sec in availableSectionsToAdd"
              :key="sec.id"
              :label="sec.title"
              :value="sec.id"
            />
          </el-select>
          <button
            type="button"
            class="mini-btn"
            :disabled="!nodeToAdd || savingEdit || saveUnknown"
            @click="addNode"
          >
            <Plus :size="14" /> {{ t("learningPathPage.editor.addNode") }}
          </button>
        </div>
      </div>

      <div v-else class="path-container">
        <div
          v-for="(node, index) in sortedNodes"
          :key="node.id"
          class="path-node"
          :class="[node.status, `importance-${node.importance || 0}`]"
        >
          <div v-if="index > 0" class="node-connector"></div>
          <button type="button" class="node-content" @click="goToNode(node)">
            <span class="node-header">
              <span class="node-chip-row">
                <span class="node-order">#{{ node.order }}</span>
                <span class="node-type">{{ getTypeLabel(node.type) }}</span>
                <span
                  class="node-status-pill"
                  :class="`is-${normalizeNodeStatus(node.status)}`"
                >
                  {{ getNodeStatusLabel(node.status) }}
                </span>
              </span>
              <Check
                v-if="normalizeNodeStatus(node.status) === 'mastered'"
                class="status-icon mastered"
                :size="18"
              />
              <Loader2
                v-else-if="normalizeNodeStatus(node.status) === 'in-progress'"
                class="status-icon in-progress spin"
                :size="18"
              />
              <Clock v-else class="status-icon pending" :size="18" />
            </span>

            <span class="node-copy">
              <span class="node-name">{{ node.name }}</span>
              <span class="node-desc">
                {{
                  node.description || t("learningPathPage.states.noDescription")
                }}
              </span>
            </span>

            <span class="node-footer">
              <span class="node-metrics">
                <span
                  v-if="Number.isFinite(node.importance)"
                  class="node-meta-chip node-meta-chip--primary"
                >
                  {{
                    t("learningPathPage.nodes.importance", {
                      value: node.importance,
                    })
                  }}
                </span>
                <span class="node-meta-chip">{{
                  getNodeDurationLabel(node)
                }}</span>
                <span class="node-meta-chip">{{
                  getNodeAccessHint(node)
                }}</span>
              </span>
              <span class="node-action"
                >{{ getNodeActionLabel(node.status) }} →</span
              >
            </span>
          </button>
        </div>
      </div>
    </section>

    <section
      v-else-if="!loading && !loadError"
      class="workspace-panel empty-state"
    >
      <BookOpen :size="20" />
      <h3>{{ t("learningPathPage.empty.title") }}</h3>
      <p>{{ t("learningPathPage.empty.description") }}</p>
      <div class="empty-state__actions">
        <router-link to="/courses" class="path-action">
          {{ t("learningPathPage.empty.actionCourses") }}
        </router-link>
        <router-link to="/analytics" class="path-action path-action--soft">
          {{ t("learningPathPage.empty.actionAnalytics") }}
        </router-link>
      </div>
    </section>
    <LearningPathDiffDrawer
      :open="diffDrawerOpen"
      :course-id="selectedCourse"
      @close="diffDrawerOpen = false"
      @applied="loadPath(selectedCourse)"
      @refresh-path="loadPath(selectedCourse)"
    />
  </div>
</template>

<script setup>
import { provide, ref } from "vue";
import StudentCourseContext from "@/components/student/StudentCourseContext.vue";
import TaskStatePanel from "@/components/ui/TaskStatePanel.vue";
import LearningPathDiffDrawer from "./learningPath/LearningPathDiffDrawer.vue";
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
  Sparkles,
} from "lucide-vue-next";
import LearningPathControlPanel from "./learningPath/LearningPathControlPanel.vue";
import { useLearningPath, LEARNINGPATH_CONTEXT_KEY } from "./learningPath/useLearningPath";

const ctx = useLearningPath();
provide(LEARNINGPATH_CONTEXT_KEY, ctx);
const diffDrawerOpen = ref(false);
const {
  route, router, t, te, auth, courses, selectedCourse, courseSelectionVersion,
  selectionRequest, pathData, loading, myPaths, masteryLoading, masterySummary,
  initLoadError, pathLoadError, masteryLoadError, loadedCourseId, editMode,
  editingNodes, savingEdit, courseSections, nodeToAdd, preparingEdit, saveUnknown,
  editError, saveNotice, originalNodes, editDirty, pendingSave, disposed, pathRequest,
  editorRequest, scopeValid, hasDraft, allowDiscard, protectUnload, unwrap, readNodes,
  nodeFields, nodesMatch, resetEdit, loadError, sortedNodes, pathProgressPercent,
  progressColor, activePathMeta, normalizeLocaleKey, resolveLocaleLabel,
  normalizeNodeStatus, resolveCourseTitle, findCoursePathMeta, isSelectedCourse,
  getCourseOptionStatus, getCourseOptionHint, getTypeLabel, getPathStatusLabel,
  getPathTypeLabel, getNodeStatusLabel, parseNodeMinutes, getNodeDurationLabel,
  getNodeAccessHint, getNodeActionLabel, activePathType, activePathStatus,
  selectedCourseTitle, selectedCourseCourseDetailTo, remainingNodes, nextNode,
  nextNodeTitle, nextNodeHint, remainingMinutes, remainingMinutesLabel,
  highPriorityCount, activePathReason, pathRailItems, learningPathCourseHint,
  normalizePathMastery, masteryPercentLabel, masteryCountLabel, masterySummaryHint,
  masteryMetaItems, nextNodeTo, goToNode, enterEditMode, cancelEdit, moveNode,
  removeNode, availableSectionsToAdd, addNode, verifySave, saveEdit, recoverSave,
  changeCourse, selectPath, loadScope, loadCourses, loadPath, retryLoad,
} = ctx;
</script>

<style scoped src="./learningPath/LearningPath.part1.scoped.css"></style>

<style scoped src="./learningPath/LearningPath.part2.scoped.css"></style>

<style scoped src="./learningPath/LearningPath.part3.scoped.css"></style>

<style scoped src="./learningPath/LearningPath.part4.scoped.css"></style>

<style scoped src="./learningPath/LearningPath.part5.scoped.css"></style>
