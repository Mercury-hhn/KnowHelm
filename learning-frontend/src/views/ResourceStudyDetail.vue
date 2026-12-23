<template>
  <div class="resource-study-page">
    <section class="workspace-hero">
      <div class="hero-copy">
        <router-link :to="backTarget" class="back-link">
          <ArrowLeft :size="18" />
          {{ t("resourceStudyPage.actions.back") }}
        </router-link>
        <h1 class="page-title">{{ resourceTitle }}</h1>
        <p class="page-subtitle">{{ resourceSubtitle }}</p>
        <div class="hero-tags">
          <span class="hero-tag">{{ categoryLabel }}</span>
          <span class="hero-tag">{{ resourceTypeLabel }}</span>
          <span class="hero-tag">{{
            estimatedMinutes
              ? t("resourceStudyPage.hero.minutes", { count: estimatedMinutes })
              : t("resourceStudyPage.evidence.unknownDuration")
          }}</span>
        </div>
      </div>

      <div class="hero-stats">
        <article class="stat-card">
          <Clock3 :size="18" />
          <div>
            <strong>{{ totalStudyTimeLabel }}</strong>
            <small>{{
              t("resourceStudyPage.evidence.confirmedDuration")
            }}</small>
          </div>
        </article>
        <article class="stat-card">
          <Gauge :size="18" />
          <div>
            <strong>{{ manualProgress }}%</strong>
            <small>{{ studyProgressText }}</small>
          </div>
        </article>
      </div>
    </section>

    <section class="study-layout">
      <div class="study-main">
        <article class="panel preview-panel">
          <header class="panel-header">
            <div>
              <h2>
                <component :is="resourceHeaderIcon" :size="18" />
                {{ t("resourceStudyPage.preview.title") }}
              </h2>
              <p class="panel-subtitle">
                {{ t("resourceStudyPage.evidence.previewHint") }}
              </p>
            </div>
            <div class="preview-header-actions">
              <el-button
                v-if="sessionCourseId"
                size="small"
                :type="companionOpen ? 'primary' : 'default'"
                @click="companionOpen = !companionOpen"
              >
                <Bot :size="15" style="margin-right: 4px" />
                {{
                  companionOpen
                    ? t("resourceStudyPage.companion.closeDrawer")
                    : t("resourceStudyPage.companion.openDrawer")
                }}
              </el-button>
              <span class="panel-status" :class="`is-${previewStatus}`">
                {{ previewStatusText }}
              </span>
            </div>
          </header>

          <div v-if="previewStatus === 'loading'" class="preview-empty">
            <div class="pulse-dot"></div>
            {{ t("resourceStudyPage.preview.loading") }}
          </div>

          <div
            v-else-if="previewStatus === 'ready'"
            class="preview-stage"
            :class="{ 'is-pdf': isPdf }"
            @mouseup="captureSelectedSnippet"
          >
            <video
              v-if="isVideo"
              ref="videoRef"
              class="resource-video"
              :src="previewUrl"
              controls
              preload="metadata"
              @timeupdate="handleVideoTimeUpdate"
              @play="startSession"
              @pause="pauseSession"
              @loadedmetadata="handleVideoMetadata"
              @error="handlePreviewMediaError"
              @ended="handleMediaEnded"
            ></video>
            <audio
              v-else-if="isAudio"
              ref="videoRef"
              :src="previewUrl"
              controls
              @play="startSession"
              @pause="pauseSession"
              @ended="handleMediaEnded"
              @loadedmetadata="handleVideoMetadata"
              @error="handlePreviewMediaError"
            />
            <pre v-else-if="isText" class="text-preview">{{ previewText }}</pre>
            <a
              v-else-if="isExternal"
              :href="safeExternalUrl"
              target="_blank"
              rel="noopener noreferrer"
              >{{ t("resourceStudyPage.evidence.openExternal") }}</a
            >
            <div v-else-if="isPdf" class="pdf-preview">
              <iframe
                class="resource-pdf"
                :src="pdfFrameSrc"
                :title="t('resourceStudyPage.preview.pdfTitle')"
                @error="handlePreviewMediaError"
              ></iframe>
              <div class="pdf-preview__fallback">
                <span>{{
                  t("resourceStudyPage.preview.pdfFallbackHint")
                }}</span>
                <a
                  class="pdf-preview__link"
                  :href="previewUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  {{ t("resourceStudyPage.preview.openPdf") }}
                </a>
              </div>
            </div>
            <div v-else class="preview-empty">
              {{ t("resourceStudyPage.preview.unsupported") }}
            </div>
          </div>

          <div v-else class="preview-empty preview-empty--warning">
            <p>{{ previewError }}</p>
            <div class="candidate-links">
              <el-button @click="resolvePreviewUrl">{{
                t("resourceStudyPage.evidence.retry")
              }}</el-button
              ><el-button @click="downloadResource">{{
                t("resourceStudyPage.evidence.download")
              }}</el-button>
            </div>
          </div>

          <ResourceSelectionPopover
            :visible="selectionPopoverVisible"
            :selected-text="selectedSnippet"
            @explain="handleSelectionAction('explain', $event)"
            @quiz="handleSelectionAction('quiz', $event)"
            @note="appendCompanionNote"
            @dismiss="dismissSelection"
          />

          <div
            v-if="previewStatus === 'ready' && !isExternal"
            class="preview-actions"
          >
            <el-button @click="downloadResource">{{
              t("resourceStudyPage.evidence.download")
            }}</el-button>
          </div>
          <div v-if="!isVideo && !isAudio" class="manual-progress">
            <div class="manual-progress__head">
              <span>{{ t("resourceStudyPage.evidence.selfReported") }}</span>
              <strong>{{ manualProgress }}%</strong>
            </div>
            <el-slider
              v-model="manualProgress"
              :disabled="
                completionPending ||
                manualSaving ||
                !sessionCourseId ||
                !sessionSectionId
              "
              :min="0"
              :max="100"
              :step="1"
              @change="saveManualProgress"
            />
          </div>
        </article>

        <article class="panel notes-panel">
          <header class="panel-header">
            <div>
              <h2>
                <NotebookPen :size="18" />
                {{ t("resourceStudyPage.notes.title") }}
              </h2>
              <p class="panel-subtitle">
                {{ t("resourceStudyPage.evidence.localNotes") }}
              </p>
            </div>
            <div class="notes-actions">
              <span class="panel-tip">{{ noteStatusText }}</span>
              <button
                type="button"
                class="note-save-btn"
                @click="manualSaveNote"
              >
                {{ t("resourceStudyPage.actions.saveNote") }}
              </button>
            </div>
          </header>
          <el-input
            v-model="noteText"
            :aria-label="t('resourceStudyPage.notes.title')"
            class="notes-input"
            type="textarea"
            :rows="8"
            :placeholder="t('resourceStudyPage.notes.placeholder')"
            @input="persistState"
            @focus="revealNotes"
          />
        </article>

        <article class="panel quiz-panel">
          <h2>{{ t("resourceStudyPage.evidence.quizTitle") }}</h2>
          <p>{{ t("resourceStudyPage.evidence.courseQuiz") }}</p>
          <p v-if="!sessionCourseId">
            {{ t("resourceStudyPage.evidence.noQuizContext") }}
          </p>
          <p v-else-if="quizError">
            {{ t("resourceStudyPage.evidence.quizFailed") }}
            <el-button @click="loadCourseQuizzes">{{
              t("resourceStudyPage.evidence.retry")
            }}</el-button>
          </p>
          <p v-else-if="quizLoading">
            {{ t("resourceStudyPage.preview.loading") }}
          </p>
          <ul v-else-if="courseQuizzes.length">
            <li v-for="quiz in courseQuizzes" :key="quiz.id">
              <router-link :to="`/quiz/${quiz.id}/attempt`">{{
                quiz.title
              }}</router-link>
            </li>
          </ul>
          <p v-else>{{ t("resourceStudyPage.evidence.noQuiz") }}</p>
        </article>
      </div>

      <aside class="study-rail">
        <ResourceCompanionDrawer
          :open="companionOpen"
          :course-id="sessionCourseId"
          :resource-id="sessionResourceId"
          :resource-type="isPdf ? 'PDF' : isVideo ? 'VIDEO' : isAudio ? 'AUDIO' : isText ? 'TEXT' : 'FILE'"
          :page-number="currentPdfPage"
          :timestamp-seconds="currentMediaSeconds"
          :selected-text="selectedSnippet"
          :pending-prompt="pendingCompanionPrompt"
          @update:page-number="handleManualPdfPageChange"
          @close="companionOpen = false"
          @clear-selection="dismissSelection"
          @jump-anchor="jumpToReadingAnchor"
          @append-note="appendCompanionNote"
          @prompt-consumed="pendingCompanionPrompt = ''"
        />
        <article v-if="resourceCatalog.length" class="panel side-panel">
          <h2>{{ t("resourceStudyPage.evidence.catalog") }}</h2>
          <nav :aria-label="t('resourceStudyPage.evidence.catalog')">
            <ul>
              <li v-for="item in resourceCatalog" :key="item.id">
                <router-link
                  :to="item.to"
                  :aria-current="
                    String(item.id) === String(sessionResourceId)
                      ? 'page'
                      : undefined
                  "
                  >{{ item.name }}</router-link
                >
              </li>
            </ul>
          </nav>
        </article>
        <article class="panel side-panel">
          <header class="panel-header">
            <div>
              <h2>
                <TimerReset :size="18" />
                {{ t("resourceStudyPage.session.title") }}
              </h2>
              <p class="panel-subtitle">
                {{ t("resourceStudyPage.session.subtitle") }}
              </p>
            </div>
          </header>
          <div class="session-block">
            <p class="session-label">
              {{ t("resourceStudyPage.evidence.localElapsed") }}
            </p>
            <strong class="session-value">{{ currentSessionLabel }}</strong>
            <div class="session-state">
              <span class="session-badge" :class="sessionBadgeClass">
                {{ sessionBadgeLabel }}
              </span>
              <p class="session-hint">{{ sessionHint }}</p>
            </div>
          </div>
          <div class="session-actions">
            <button
              type="button"
              class="action-btn action-btn--primary"
              @click="toggleSession"
            >
              {{
                sessionRunning
                  ? t("resourceStudyPage.actions.pauseSession")
                  : t("resourceStudyPage.actions.startSession")
              }}
            </button>
            <button
              type="button"
              class="action-btn action-btn--ghost"
              @click="resetSession"
            >
              {{ t("resourceStudyPage.actions.resetSession") }}
            </button>
          </div>
        </article>

        <article class="panel side-panel">
          <header class="panel-header">
            <div>
              <h2>
                <Gauge :size="18" />
                {{ t("resourceStudyPage.progress.title") }}
              </h2>
              <p class="panel-subtitle">
                {{ t("resourceStudyPage.evidence.progressHint") }}
              </p>
            </div>
          </header>
          <div class="progress-rail">
            <div
              class="progress-rail__fill"
              :style="{ width: `${studyProgress}%` }"
            ></div>
          </div>
          <div class="progress-caption">
            <span>{{ studyProgressText }}</span>
            <strong>{{ confirmedProgressLabel }}</strong>
          </div>
          <div class="session-actions">
            <button
              type="button"
              class="action-btn action-btn--ghost"
              :disabled="
                completionPending ||
                manualSaving ||
                !sessionCourseId ||
                !sessionSectionId
              "
              @click="markCompleted"
            >
              {{ t("resourceStudyPage.evidence.reportComplete") }}
            </button>
          </div>
        </article>

        <article class="panel side-panel">
          <header class="panel-header">
            <div>
              <h2>
                <CheckCircle2 :size="18" />
                {{ t("resourceStudyPage.checklist.title") }}
              </h2>
              <p class="panel-subtitle">
                {{ t("resourceStudyPage.evidence.selfReportCompletion") }}
              </p>
            </div>
          </header>
          <ul class="checkpoint-list">
            <li v-for="item in checkpoints" :key="item.label">
              <component :is="item.done ? CheckCircle2 : Circle" :size="16" />
              <span>{{ item.label }}</span>
            </li>
          </ul>
        </article>
      </aside>
    </section>
  </div>
</template>

<script>
export * from "./resourceStudy/resourceStudyHelpers";
</script>

<script setup>
import { computed, ref, watch } from "vue";
import { ElButton, ElInput, ElSlider } from "element-plus";
import { ArrowLeft, BookOpenText, Bot, CheckCircle2, Circle, Clock3, FileText, Gauge, NotebookPen, PlayCircle, TimerReset } from "lucide-vue-next";
import { useResourceStudyDetail } from "./resourceStudy/useResourceStudyDetail";
import ResourceCompanionDrawer from "./resourceStudy/ResourceCompanionDrawer.vue";
import ResourceSelectionPopover from "./resourceStudy/ResourceSelectionPopover.vue";

const {
  videoRef,
  previewStatus,
  previewUrl,
  previewError,
  studyProgress,
  sessionRunning,
  noteText,
  courseQuizzes,
  quizError,
  quizLoading,
  manualProgress,
  previewText,
  completionPending,
  manualSaving,
  resourceCatalog,
  safeExternalUrl,
  isExternal,
  isAudio,
  isText,
  isVideo,
  isPdf,
  categoryLabel,
  estimatedMinutes,
  resourceTypeLabel,
  resourceTitle,
  resourceSubtitle,
  backTarget,
  sessionCourseId,
  sessionSectionId,
  sessionResourceId,
  confirmedProgressLabel,
  studyProgressText,
  resourceHeaderIcon,
  previewStatusText,
  noteStatusText,
  currentSessionLabel,
  totalStudyTimeLabel,
  sessionBadgeLabel,
  sessionBadgeClass,
  sessionHint,
  checkpoints,
  t,
  loadCourseQuizzes,
  startSession,
  pauseSession,
  toggleSession,
  resetSession,
  markCompleted,
  saveManualProgress,
  handleMediaEnded,
  downloadResource,
  handleVideoTimeUpdate,
  handleVideoMetadata,
  persistState,
  revealNotes,
  manualSaveNote,
  handlePreviewMediaError,
  resolvePreviewUrl,
} = useResourceStudyDetail();

const companionOpen = ref(false);
const currentPdfPage = ref(1);
const pdfPageAnchored = ref(false);
const selectedSnippet = ref("");
const selectionPopoverVisible = ref(false);
const pendingCompanionPrompt = ref("");

watch(
  () => sessionResourceId.value,
  () => {
    currentPdfPage.value = 1;
    pdfPageAnchored.value = false;
  },
);

const currentMediaSeconds = computed(() => {
  if (!isVideo.value && !isAudio.value) return null;
  const media = videoRef.value;
  return media && Number.isFinite(media.currentTime) ? Math.floor(media.currentTime) : 0;
});

const pdfFrameSrc = computed(() => {
  if (!previewUrl.value) return "";
  if (!isPdf.value || !pdfPageAnchored.value) return previewUrl.value;
  const base = previewUrl.value.split("#")[0];
  return `${base}#page=${Math.max(1, currentPdfPage.value || 1)}`;
});

const captureSelectedSnippet = () => {
  const text = window.getSelection?.()?.toString?.().trim() || "";
  if (text.length >= 2) {
    selectedSnippet.value = text.slice(0, 1200);
    selectionPopoverVisible.value = true;
  }
};

const dismissSelection = () => {
  selectedSnippet.value = "";
  selectionPopoverVisible.value = false;
};

const handleSelectionAction = (kind, snippet) => {
  selectedSnippet.value = snippet;
  selectionPopoverVisible.value = false;
  companionOpen.value = true;
  pendingCompanionPrompt.value =
    kind === "quiz"
      ? t("resourceStudyPage.companion.prompts.quiz")
      : t("resourceStudyPage.companion.prompts.explain");
};

const appendCompanionNote = (content) => {
  const text = String(content || "").trim();
  if (!text) return;
  noteText.value = noteText.value ? `${noteText.value}\n\n${text}` : text;
  persistState();
  manualSaveNote();
  selectionPopoverVisible.value = false;
};

const handleManualPdfPageChange = (page) => {
  currentPdfPage.value = Math.max(1, Number(page) || 1);
  pdfPageAnchored.value = true;
};

const jumpToReadingAnchor = ({ pageNumber, timestampSeconds }) => {
  if (isPdf.value && pageNumber && pageNumber > 0) {
    currentPdfPage.value = Number(pageNumber);
    pdfPageAnchored.value = true;
  } else if ((isVideo.value || isAudio.value) && timestampSeconds != null && videoRef.value) {
    videoRef.value.currentTime = Math.max(0, Number(timestampSeconds) || 0);
  }
};
</script>

<style scoped src="./resourceStudy/ResourceStudyDetail.scoped.css"></style>
