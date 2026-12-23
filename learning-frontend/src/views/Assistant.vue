<template>
  <div class="assistant-page system-page">
    <StudentCourseContext
      :eyebrow="t('studentCourseContext.eyebrow')"
      :title="t('assistant.hero.title')"
      :description="t('assistant.hero.description')"
      :course-label="t('common.currentCourse')"
      :course-name="currentCourseName"
      :course-hint="assistantCourseHint"
      :primary-label="t('common.returnCourse')"
      :primary-to="courseDetailTo"
      :secondary-label="t('layout.nav.assignments')"
      :secondary-to="{ path: '/assignments' }"
      compact
    />

    <div class="assistant-layout">
      <section class="system-card assistant-main">
        <header class="assistant-toolbar">
          <div class="assistant-toolbar__left">
            <div
              class="course-dropdown"
              :class="{ 'is-open': showCourseDropdown }"
              @focusout="handleCourseDropdownFocusout"
            >
              <button
                ref="courseDropdownTriggerRef"
                type="button"
                class="dropdown-trigger"
                aria-haspopup="listbox"
                :aria-expanded="showCourseDropdown"
                aria-controls="assistant-course-menu"
                @click.stop="toggleCourseDropdown"
                @keydown="handleCourseTriggerKeydown"
              >
                <BookOpen :size="15" class="dropdown-icon" />
                <span class="dropdown-label">{{ currentCourseName }}</span>
                <ChevronDown :size="15" class="dropdown-arrow" />
              </button>
              <transition name="dropdown-fade">
                <div
                  v-if="showCourseDropdown"
                  id="assistant-course-menu"
                  ref="courseDropdownMenuRef"
                  class="dropdown-menu"
                  role="listbox"
                  :aria-label="t('common.currentCourse')"
                  @click.stop
                  @keydown="handleCourseMenuKeydown"
                >
                  <button
                    v-for="(course, courseIndex) in courses"
                    :key="course.id"
                    type="button"
                    class="dropdown-item"
                    role="option"
                    :class="{ 'is-active': selectedCourseId === course.id }"
                    :aria-selected="selectedCourseId === course.id"
                    :tabindex="
                      selectedCourseId === course.id ||
                      (!selectedCourseId && courseIndex === 0)
                        ? 0
                        : -1
                    "
                    @click="selectCourse(course.id)"
                  >
                    <div class="item-copy">
                      <span class="item-title">{{ course.title }}</span>
                      <span
                        v-if="selectedCourseId === course.id"
                        class="item-meta"
                      >
                        {{ t("common.currentCourse") }}
                      </span>
                    </div>
                    <span
                      class="item-state"
                      :class="{ 'is-active': selectedCourseId === course.id }"
                    >
                      <Check
                        v-if="selectedCourseId === course.id"
                        :size="14"
                        class="item-check"
                      />
                    </span>
                  </button>
                </div>
              </transition>
            </div>
            <span class="assistant-toolbar__status">{{
              t("assistant.workspace.header.title")
            }}</span>
          </div>
          <div class="assistant-toolbar__actions">
            <button type="button" class="toolbar-btn" @click="clearHistory">
              <Trash2 :size="15" />
              <span>{{ t("assistant.workspace.actions.clearHistory") }}</span>
            </button>
          </div>
        </header>

        <div
          v-if="coursesUnavailable"
          class="assistant-course-error"
          role="alert"
        >
          <p>{{ t("assistant.workspace.courses.unavailable") }}</p>
          <button
            type="button"
            :disabled="coursesLoading"
            @click="retryCourses"
          >
            {{ t("assistant.workspace.courses.retry") }}
          </button>
        </div>
        <details v-if="messages.length" class="assistant-meta-drawer">
          <summary class="assistant-meta-drawer__summary">
            <span class="assistant-meta-drawer__title">
              {{ t("assistant.workspace.insights.title") }}
            </span>
            <span class="assistant-meta-drawer__meta">{{
              assistantInsightSummary
            }}</span>
          </summary>
          <div class="assistant-meta-drawer__body">
            <section class="assistant-workflow">
              <div class="assistant-workflow__header">
                <div>
                  <h3>{{ t("assistant.workspace.workflow.title") }}</h3>
                </div>
                <p>{{ workflowSummary }}</p>
              </div>
              <div class="assistant-workflow__steps">
                <article
                  v-for="(step, index) in workflowStages"
                  :key="step.key"
                  class="workflow-step"
                  :class="{ 'is-active': step.active }"
                >
                  <div class="workflow-step__index">{{ index + 1 }}</div>
                  <div class="workflow-step__copy">
                    <strong>{{ step.label }}</strong>
                    <p>{{ step.summary }}</p>
                  </div>
                </article>
              </div>
            </section>

            <section
              class="assistant-insights"
              aria-label="Assistant session summary"
            >
              <div class="assistant-insights__grid">
                <article class="assistant-insight-card">
                  <span class="assistant-insight-card__label">{{
                    t("assistant.workspace.insights.currentFocus")
                  }}</span>
                  <strong>{{ assistantCurrentFocus }}</strong>
                  <p>{{ assistantCurrentFocusHint }}</p>
                </article>
                <article class="assistant-insight-card">
                  <span class="assistant-insight-card__label">{{
                    t("assistant.workspace.insights.evidenceCount")
                  }}</span>
                  <strong>{{ assistantEvidenceCount }}</strong>
                  <p>{{ assistantEvidenceHint }}</p>
                </article>
                <article class="assistant-insight-card">
                  <span class="assistant-insight-card__label">{{
                    t("assistant.workspace.insights.nextAction")
                  }}</span>
                  <strong>{{ assistantNextAction }}</strong>
                  <p>{{ assistantNextActionHint }}</p>
                </article>
              </div>
            </section>
          </div>
        </details>

        <div
          ref="messagesContainer"
          class="assistant-chat"
          aria-live="polite"
          :aria-busy="isTyping"
        >
          <div v-if="!messages.length" class="assistant-empty">
            <div class="assistant-empty__icon"><Wand2 :size="20" /></div>
            <h3>{{ t("assistant.workspace.welcome.title") }}</h3>
            <p>{{ t("assistant.workspace.welcome.description") }}</p>
            <div class="assistant-prompts">
              <button
                v-for="prompt in quickPrompts"
                :key="prompt"
                type="button"
                class="prompt-btn"
                @click="sendQuickPrompt(prompt)"
              >
                {{ prompt }}
              </button>
            </div>
          </div>

          <div v-else class="assistant-messages">
            <article
              v-for="(msg, index) in messages"
              :key="index"
              class="message"
              :class="msg.role"
              :data-message-index="index"
            >
              <div class="message-avatar">
                <Bot v-if="msg.role === 'assistant'" :size="18" />
                <span v-else>{{ userInitial }}</span>
              </div>
              <div class="message-body">
                <span
                  v-if="msg.role === 'assistant'"
                  class="message-section-label"
                >
                  {{ t("assistant.workspace.message.answerLabel") }}
                </span>
                <div class="message-bubble">
                  <div
                    class="message-text"
                    v-html="formatMessage(msg.content)"
                  ></div>
                  <div v-if="msg.truncated || msg.finishReason === 'length'" class="message-truncation-bar">
                    <span>{{ t("assistant.workspace.stream.truncatedNotice") }}</span>
                    <button
                      type="button"
                      class="message-action-btn"
                      :disabled="continuingTurnId === msg.turnRequestId || isTyping"
                      @click="continueTruncatedMessage(msg)"
                    >
                      {{ t("assistant.workspace.stream.continueAction") }}
                    </button>
                  </div>
                </div>
                <section
                  v-if="msg.draft"
                  class="assistant-quiz-draft"
                  data-quiz-draft
                >
                  <header class="assistant-quiz-draft__header">
                    <strong>{{ t("assistant.workspace.draft.title") }}</strong>
                    <span>{{ t("assistant.workspace.draft.reviewOnly") }}</span>
                  </header>
                  <article
                    v-for="(question, questionIndex) in msg.draft.questions"
                    :key="`${questionIndex}-${question.stem}`"
                    class="assistant-quiz-draft__question"
                  >
                    <strong
                      >{{ questionIndex + 1 }}. {{ question.stem }}</strong
                    >
                    <ul v-if="question.options?.length">
                      <li v-for="option in question.options" :key="option">
                        {{ option }}
                      </li>
                    </ul>
                    <p>
                      <b>{{ t("assistant.workspace.draft.answer") }}</b>
                      {{ question.answer }}
                    </p>
                    <p>
                      <b>{{ t("assistant.workspace.draft.explanation") }}</b>
                      {{ question.explanation }}
                    </p>
                    <EvidenceCards
                      :items="
                        msg.draft.evidence.filter((item) =>
                          question.citationIds.includes(item.evidenceId),
                        )
                      "
                      :title="t('assistant.workspace.evidence.title')"
                      :fallback-title="
                        t('assistant.workspace.evidence.fallbackTitle')
                      "
                      :fallback-snippet="
                        t('assistant.workspace.evidence.fallbackSnippet')
                      "
                      :invalid-label="t('assistant.workspace.evidence.invalid')"
                      :show-empty="false"
                      variant="compact"
                      @open="openEvidence"
                    />
                  </article>
                </section>
                <EvidenceCards
                  v-if="msg.role === 'assistant'"
                  :items="assistantEvidence(msg)"
                  :title="t('assistant.workspace.evidence.title')"
                  :fallback-title="
                    t('assistant.workspace.evidence.fallbackTitle')
                  "
                  :fallback-snippet="
                    t('assistant.workspace.evidence.fallbackSnippet')
                  "
                  :invalid-label="t('assistant.workspace.evidence.invalid')"
                  :empty-title="t('assistant.workspace.evidence.emptyTitle')"
                  :empty-description="
                    t('assistant.workspace.evidence.emptyDescription')
                  "
                  variant="compact"
                  @open="openEvidence"
                />
                <div
                  v-if="canSaveAssistantMessage(msg, index)"
                  class="message-actions"
                >
                  <button
                    type="button"
                    class="message-action-btn"
                    data-save-asset-trigger="true"
                    :disabled="saveAssetBusy"
                    @click="saveLatestAssistantAsset"
                  >
                    <BookmarkPlus :size="15" />
                    <span>{{
                      saveAssetBusy
                        ? t("assistant.workspace.savedAssets.saving")
                        : t("assistant.workspace.savedAssets.saveLatest")
                    }}</span>
                  </button>
                </div>
                <span class="message-time">{{
                  formatTime(msg.timestamp)
                }}</span>
              </div>
            </article>
            <article v-if="isTyping" class="message assistant">
              <div class="message-avatar"><Bot :size="18" /></div>
              <div class="message-body">
                <div class="message-bubble message-bubble--typing">
                  <span class="dot"></span><span class="dot"></span
                  ><span class="dot"></span>
                  <div class="stream-inline-controls">
                    <button
                      type="button"
                      class="message-action-btn"
                      @click="answerNowMessage"
                    >
                      {{ t("assistant.workspace.stream.answerNow") }}
                    </button>
                    <button
                      type="button"
                      class="message-action-btn"
                      @click="stopMessage"
                    >
                      {{ t("assistant.workspace.stream.stop") }}
                    </button>
                  </div>
                </div>
              </div>
            </article>
          </div>
        </div>

        <footer class="assistant-composer">
          <div class="composer-quick-actions">
            <button
              type="button"
              class="quick-chip"
              @click="
                sendQuickPrompt(
                  t('assistant.workspace.quickActions.prompts.explainPrompt'),
                )
              "
            >
              <HelpCircle :size="13" /><span>{{
                t("assistant.workspace.quickActions.explain")
              }}</span>
            </button>
            <button
              type="button"
              class="quick-chip"
              @click="
                sendQuickPrompt(
                  t('assistant.workspace.quickActions.prompts.summarizePrompt'),
                )
              "
            >
              <FileText :size="13" /><span>{{
                t("assistant.workspace.quickActions.summarize")
              }}</span>
            </button>
            <button
              type="button"
              class="quick-chip"
              @click="
                sendQuickPrompt(
                  t('assistant.workspace.quickActions.prompts.exercisePrompt'),
                )
              "
            >
              <Edit :size="13" /><span>{{
                t("assistant.workspace.quickActions.exercise")
              }}</span>
            </button>
            <button
              type="button"
              class="quick-chip"
              @click="
                sendQuickPrompt(
                  t('assistant.workspace.quickActions.prompts.solvePrompt'),
                )
              "
            >
              <CheckCircle :size="13" /><span>{{
                t("assistant.workspace.quickActions.solve")
              }}</span>
            </button>
          </div>
          <div
            ref="composerShellRef"
            class="composer-shell"
            :class="{ 'has-draft': inputText.trim(), 'is-sending': isTyping }"
            @focusin="trackComposerViewport"
            @focusout="resetComposerViewport"
          >
            <el-input
              ref="inputRef"
              v-model="inputText"
              class="composer-input"
              type="textarea"
              :autosize="{ minRows: 2, maxRows: 5 }"
              resize="none"
              :placeholder="t('assistant.workspace.input.placeholder')"
              @keydown.enter.exact.prevent="sendMessage"
              @keydown.ctrl.enter.prevent="sendMessage"
              @keydown.meta.enter.prevent="sendMessage"
            />
            <div class="composer-bar">
              <div class="composer-bar__tools">
                <AssistantReferencePicker
                  :course-id="selectedCourseId"
                  :pinned-refs="pinnedRefs"
                  :turn-refs="turnRefs"
                  :disabled="isTyping || preparingMessage || coursesUnavailable"
                  @attach="attachReference"
                  @toggle-pin="togglePinReference"
                  @remove="removeReference"
                />
                <div class="assistant-draft-controls">
                  <button
                    type="button"
                    class="composer-tool-btn"
                    :class="{ 'is-active': draftMode }"
                    :aria-pressed="draftMode"
                    :disabled="
                      isTyping ||
                      preparingMessage ||
                      !selectedCourseId ||
                      coursesUnavailable
                    "
                    @click="draftMode = !draftMode"
                  >
                    <Edit :size="14" />
                    <span>{{
                      draftMode
                        ? t("assistant.workspace.draft.exit")
                        : t("assistant.workspace.draft.start")
                    }}</span>
                  </button>
                  <label v-if="draftMode" class="assistant-draft-count">
                    {{ t("assistant.workspace.draft.count") }}
                    <select
                      v-model.number="draftCount"
                      :disabled="isTyping || preparingMessage"
                    >
                      <option
                        v-for="count in [1, 2, 3, 4, 5]"
                        :key="count"
                        :value="count"
                      >
                        {{ count }}
                      </option>
                    </select>
                  </label>
                </div>
              </div>
              <div class="composer-bar__submit">
                <span class="composer-hint">{{
                  t("assistant.workspace.input.hint")
                }}</span>
                <VoiceInput v-model="inputText" :append="true" />
                <button
                  type="button"
                  class="composer-send"
                  :class="{ 'composer-stop': isTyping }"
                  :aria-label="
                    isTyping
                      ? t('assistant.workspace.input.stopAria')
                      : t('assistant.workspace.input.placeholder')
                  "
                  :disabled="
                    !isTyping &&
                    (!inputText.trim() ||
                      !selectedCourseId ||
                      coursesUnavailable)
                  "
                  :aria-disabled="preparingMessage || undefined"
                  :aria-busy="preparingMessage || isTyping"
                  @click="isTyping ? stopMessage() : sendMessage()"
                >
                  <Square v-if="isTyping" :size="14" />
                  <Send v-else :size="15" />
                </button>
              </div>
            </div>
          </div>
        </footer>
      </section>

      <AssistantSideRail />
    </div>
  </div>
</template>

<script setup>
import { provide } from "vue";
import {
  computed,
  nextTick,
  onMounted,
  onUnmounted,
  ref,
  shallowRef,
  watch,
} from "vue";
import StudentCourseContext from "@/components/student/StudentCourseContext.vue";
import EvidenceCards from "@/components/ui/EvidenceCards.vue";
import VoiceInput from "@/components/VoiceInput.vue";
import {
  Bot,
  Trash2,
  Pencil,
  Wand2,
  Send,
  Plus,
  HelpCircle,
  FileText,
  Edit,
  CheckCircle,
  BookOpen,
  BookmarkPlus,
  ChevronDown,
  Check,
  Square,
} from "lucide-vue-next";
import AssistantSideRail from "./assistant/AssistantSideRail.vue";
import AssistantReferencePicker from "./assistant/AssistantReferencePicker.vue";
import { useAssistantWorkspace, ASSISTANT_CONTEXT_KEY } from "./assistant/useAssistantWorkspace";

const ctx = useAssistantWorkspace();
provide(ASSISTANT_CONTEXT_KEY, ctx);
const {
  t,
  userInitial,
  messages,
  inputText,
  isTyping,
  inputRef,
  messagesContainer,
  courses,
  selectedCourseId,
  showCourseDropdown,
  savedAssets,
  saveAssetBusy,
  draftMode,
  draftCount,
  pinnedRefs,
  turnRefs,
  attachReference,
  togglePinReference,
  removeReference,
  courseDropdownTriggerRef,
  courseDropdownMenuRef,
  composerShellRef,
  resetComposerViewport,
  trackComposerViewport,
  currentCourseName,
  courseDetailTo,
  assistantCourseHint,
  workflowSummary,
  workflowStages,
  assistantEvidenceCount,
  assistantCurrentFocus,
  assistantCurrentFocusHint,
  assistantEvidenceHint,
  assistantNextAction,
  assistantNextActionHint,
  assistantInsightSummary,
  quickPrompts,
  formatTime,
  formatMessage,
  assistantEvidence,
  openEvidence,
  canSaveAssistantMessage,
  saveLatestAssistantAsset,
  toggleCourseDropdown,
  handleCourseTriggerKeydown,
  handleCourseMenuKeydown,
  handleCourseDropdownFocusout,
  selectCourse,
  preparingMessage,
  sendMessage,
  stopMessage,
  answerNowMessage,
  continueTruncatedMessage,
  continuingTurnId,
  sendQuickPrompt,
  clearHistory,
  coursesUnavailable,
  coursesLoading,
  retryCourses,
} = ctx;
</script>

<style scoped src="./assistant/Assistant.part1.scoped.css"></style>

<style scoped src="./assistant/Assistant.part2.scoped.css"></style>

<style scoped src="./assistant/Assistant.part3.scoped.css"></style>
