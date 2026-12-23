<template>
        <div v-if="showStudyTools" class="sidebar-card sidebar-tools-card">
          <button
            type="button"
            class="sidebar-tools-toggle"
            :aria-expanded="studyToolsOpen"
            @click="studyToolsOpen = !studyToolsOpen"
          >
            <div class="sidebar-tools-toggle__copy">
              <h3 class="sidebar-title">
                <Sparkles :size="20" />
                {{ t("courseDetailPage.tools.title") }}
              </h3>
              <p class="sidebar-tools-toggle__hint">{{ studyToolsHint }}</p>
              <span
                v-if="selectedSection"
                class="sidebar-tools-toggle__context"
                >{{ selectedSection.title }}</span
              >
            </div>
            <ChevronRight
              class="sidebar-tools-toggle__arrow"
              :class="{ 'is-open': studyToolsOpen }"
              :size="20"
            />
          </button>

          <div v-show="studyToolsOpen" class="sidebar-tools-body">
            <div
              v-if="availableStudyTools.length > 1"
              class="sidebar-tools-tabs"
              role="tablist"
              :aria-label="t('courseDetailPage.tools.title')"
            >
              <button
                v-for="item in availableStudyTools"
                :key="item.key"
                type="button"
                role="tab"
                class="sidebar-tools-tab"
                :class="{ 'is-active': activeStudyTool === item.key }"
                :aria-selected="activeStudyTool === item.key"
                @click="activeStudyTool = item.key"
              >
                {{ item.label }}
              </button>
            </div>

            <div
              v-if="activeStudyTool === 'guided' && auth.hasRole('STUDENT')"
              class="sidebar-tools-section guided-learning-shell"
            >
              <h3 class="sidebar-title">
                <Target :size="20" />
                {{ t("courseDetailPage.guidedLearning.title") }}
              </h3>
              <p class="guided-learning-desc">
                {{ t("courseDetailPage.guidedLearning.desc") }}
              </p>

              <div v-if="selectedSection" class="guided-learning-context">
                <span class="guided-learning-context__label">{{
                  t("courseDetailPage.sections.title")
                }}</span>
                <strong>{{ selectedSection.title }}</strong>
              </div>

              <div
                v-if="!selectedSection && firstGuidedSection"
                class="guided-learning-empty"
              >
                <strong>{{ firstGuidedSection.title }}</strong>
                <p>{{ t("courseDetailPage.guidedLearning.desc") }}</p>
                <el-button
                  type="primary"
                  class="guided-learning-start-btn"
                  @click="activateGuidedLearning(firstGuidedSection.id)"
                >
                  {{ t("courseDetailPage.guidedLearning.start") }}
                </el-button>
              </div>

              <div v-else-if="!selectedSection" class="guided-learning-empty">
                <strong>{{ t("courseDetailPage.sections.empty") }}</strong>
                <p>{{ t("courseDetailPage.guidedLearning.desc") }}</p>
              </div>

              <el-button
                v-else-if="!guidedLearningVisible"
                type="primary"
                class="guided-learning-start-btn"
                @click="guidedLearningVisible = true"
              >
                {{ t("courseDetailPage.guidedLearning.start") }}
              </el-button>
              <GuidedLearningPanel
                v-if="selectedSection && guidedLearningVisible"
                :section-id="selectedSection.id"
                :visible="guidedLearningVisible"
                class="guided-learning-panel"
                @close="guidedLearningVisible = false"
              />
            </div>

            <div
              v-else-if="activeStudyTool === 'path' && auth.hasRole('STUDENT')"
              class="sidebar-tools-section ai-path-card"
            >
              <h3 class="sidebar-title">
                <Sparkles :size="20" />
                {{ t("courseDetailPage.learningPath.title") }}
              </h3>

              <div v-if="learningPathLoading" class="ai-path-loading">
                {{ t("courseDetailPage.learningPath.loading") }}
              </div>

              <template v-else>
                <p v-if="learningPathReason" class="ai-path-reason">
                  <span class="ai-badge">{{
                    t("courseDetailPage.learningPath.badge")
                  }}</span>
                  {{ learningPathReason }}
                </p>

                <div v-if="learningPath" class="ai-path-progress">
                  <div class="ai-path-progress__head">
                    <span>{{
                      t("courseDetailPage.learningPath.progress")
                    }}</span>
                    <strong
                      >{{ learningPath.masteredCount || 0 }} /
                      {{ learningPath.totalCount || 0 }}</strong
                    >
                  </div>
                  <el-progress
                    :percentage="learningPath.progressPercent || 0"
                    :stroke-width="10"
                    :color="learningPathProgressColor"
                  />
                </div>

                <div v-if="nextPathNode" class="ai-path-next">
                  <div class="ai-path-next__label">
                    {{ t("courseDetailPage.learningPath.next") }}
                  </div>
                  <div class="ai-path-next__title">{{ nextPathNode.name }}</div>
                  <div class="ai-path-next__meta">
                    {{ nextPathNode.description }}
                  </div>
                  <div class="ai-path-actions">
                    <el-button
                      type="primary"
                      class="ai-path-btn ai-path-btn--primary"
                      @click="startNextPathNode"
                    >
                      {{ t("courseDetailPage.learningPath.start") }}
                    </el-button>
                    <el-button
                      plain
                      class="ai-path-btn ai-path-btn--secondary"
                      :loading="learningPathUpdating"
                      @click="markNextPathNodeMastered"
                    >
                      {{ t("courseDetailPage.learningPath.markMastered") }}
                    </el-button>
                  </div>
                </div>

                <div v-else class="ai-path-empty">
                  <p class="ai-path-desc">
                    {{
                      learningPath?.totalCount
                        ? t("courseDetailPage.learningPath.allDone")
                        : t("courseDetailPage.learningPath.empty")
                    }}
                  </p>
                </div>

                <el-button
                  type="primary"
                  plain
                  class="ai-path-btn ai-path-btn--open ai-path-open"
                  @click="goToLearningPath"
                >
                  {{ t("courseDetailPage.learningPath.open") }}
                </el-button>
              </template>
            </div>

            <div
              v-else-if="
                activeStudyTool === 'knowledge' && auth.hasRole('STUDENT')
              "
              class="sidebar-tools-section kg-card"
            >
              <h3 class="sidebar-title">
                <Share2 :size="20" />
                {{ t("courseDetailPage.knowledge.title") }}
              </h3>

              <div class="kg-controls">
                <div class="kg-search-shell">
                  <el-input
                    v-model="knowledgeSearchQuery"
                    class="kg-search-input"
                    :placeholder="
                      t('courseDetailPage.knowledge.searchPlaceholder')
                    "
                    clearable
                    @keyup.enter="handleKnowledgeSearch"
                  >
                    <template #prefix>
                      <Search :size="18" />
                    </template>
                  </el-input>
                </div>

                <div class="kg-actions">
                  <el-button
                    class="kg-action-btn kg-action-btn--secondary"
                    :loading="knowledgeSearchLoading"
                    @click="handleKnowledgeSearch"
                  >
                    {{ t("courseDetailPage.knowledge.search") }}
                  </el-button>
                  <el-button
                    class="kg-action-btn kg-action-btn--primary"
                    type="primary"
                    @click="openKnowledgeGraph"
                  >
                    {{ t("courseDetailPage.knowledge.open") }}
                  </el-button>
                </div>
              </div>

              <div v-if="knowledgeSearchLoading" class="kg-empty">
                <strong>{{ t("common.loading") }}</strong>
                <p>
                  {{ t("courseDetailPage.knowledge.searchPromptDescription") }}
                </p>
              </div>
              <div
                v-else-if="
                  knowledgeSearchState === 'done' &&
                  knowledgeSearchResults.length
                "
                class="kg-results"
              >
                <button
                  v-for="item in knowledgeSearchResults"
                  :key="item.id"
                  type="button"
                  class="kg-result"
                  :aria-label="
                    t('courseDetailPage.knowledge.focus', { name: item.name })
                  "
                  @click="focusKnowledgeResult(item)"
                >
                  <div class="kg-result__main">
                    <div class="kg-result__name">{{ item.name }}</div>
                    <div v-if="item.description" class="kg-result__desc">
                      {{ item.description }}
                    </div>
                  </div>
                  <el-tag size="small" type="info">{{
                    getKnowledgeTypeLabel(item.type)
                  }}</el-tag>
                </button>
              </div>
              <div
                v-else-if="knowledgeSearchState === 'empty'"
                class="kg-empty"
              >
                <strong>{{
                  t("courseDetailPage.knowledge.noResultTitle")
                }}</strong>
                <p>{{ t("courseDetailPage.knowledge.empty") }}</p>
              </div>
              <div
                v-else-if="knowledgeSearchState === 'error'"
                class="kg-empty"
              >
                <strong>{{
                  t("courseDetailPage.knowledge.searchErrorTitle")
                }}</strong>
                <p>{{ t("courseDetailPage.knowledge.searchFailed") }}</p>
              </div>
              <div v-else class="kg-empty">
                <strong>{{
                  t("courseDetailPage.knowledge.searchPromptTitle")
                }}</strong>
                <p>
                  {{ t("courseDetailPage.knowledge.searchPromptDescription") }}
                </p>
              </div>
            </div>

            <div
              v-else-if="
                activeStudyTool === 'audio' &&
                (auth.isStudent || auth.isTeacher)
              "
              class="sidebar-tools-section podcast-sidebar-card"
            >
              <h3 class="sidebar-title">
                <Headphones :size="20" />
                {{ t("courseDetailPage.audio.title") }}
              </h3>
              <p class="podcast-sidebar-card__description">
                {{ t("courseDetailPage.audio.description") }}
              </p>
              <div class="podcast-sidebar-card__meta">
                <span>{{
                  t("courseDetailPage.audio.meta.sections", {
                    count: sections.length,
                  })
                }}</span>
                <span>{{
                  t("courseDetailPage.audio.meta.resources", {
                    count: totalResources,
                  })
                }}</span>
              </div>
              <div
                v-if="podcastPreviewText"
                class="podcast-sidebar-card__preview"
              >
                {{ podcastPreviewText }}
              </div>
              <div class="podcast-sidebar-card__actions">
                <el-button
                  type="primary"
                  class="podcast-sidebar-card__btn podcast-sidebar-card__btn--primary"
                  @click="goToPodcastStudio(true)"
                >
                  {{ t("courseDetailPage.audio.generate") }}
                </el-button>
                <el-button
                  plain
                  class="podcast-sidebar-card__btn podcast-sidebar-card__btn--secondary"
                  @click="goToPodcastStudio(false)"
                >
                  {{ t("courseDetailPage.audio.open") }}
                </el-button>
              </div>
              <p class="podcast-sidebar-card__hint">
                {{ t("courseDetailPage.audio.hint") }}
              </p>
            </div>
          </div>
        </div>
</template>

<script setup>
import { inject } from "vue";
import { ElAlert, ElButton, ElInput, ElProgress, ElTag } from "element-plus";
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
import GuidedLearningPanel from "@/components/GuidedLearningPanel.vue";
import { COURSEDETAIL_CONTEXT_KEY } from "./useCourseDetail";

const ctx = inject(COURSEDETAIL_CONTEXT_KEY);
const {
  auth,
  t,
  showStudyTools,
  availableStudyTools,
  loading,
  sections,
  progress,
  learningPath,
  learningPathLoading,
  learningPathUpdating,
  studyToolsOpen,
  activeStudyTool,
  knowledgeSearchQuery,
  knowledgeSearchLoading,
  knowledgeSearchResults,
  knowledgeSearchState,
  guidedLearningVisible,
  selectedSection,
  firstGuidedSection,
  studyToolsHint,
  podcastPreviewText,
  learningPathReason,
  nextPathNode,
  learningPathProgressColor,
  openKnowledgeGraph,
  getKnowledgeTypeLabel,
  handleKnowledgeSearch,
  focusKnowledgeResult,
  totalResources,
  goToPodcastStudio,
  goToLearningPath,
  activateGuidedLearning,
  startNextPathNode,
  markNextPathNodeMastered,
} = ctx;
</script>

<style scoped src="./CourseDetail.part1.scoped.css"></style>
<style scoped src="./CourseDetail.part2.scoped.css"></style>
