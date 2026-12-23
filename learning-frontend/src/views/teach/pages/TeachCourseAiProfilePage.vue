<template>
  <div class="teach-course-workspace">
    <section class="workspace-hero">
      <div class="hero-copy">
        <span class="hero-kicker">{{
          t("teach.courseManager.workspace.aiKicker")
        }}</span>
        <h1 class="hero-title">
          {{ course?.title || t("teach.courseManager.workspace.aiTitle") }}
        </h1>
        <p class="hero-subtitle">
          {{
            course
              ? t("teach.courseManager.workspace.aiDescription")
              : t("teach.courseManager.workspace.courseMissingDescription")
          }}
        </p>
      </div>
      <div class="hero-side">
        <div
          v-if="course && !loadError && !workspaceLoading"
          class="hero-summary"
        >
          <span
            class="status-pill"
            :class="{ 'status-pill--active': aiForm.enabled }"
          >
            {{
              aiForm.enabled
                ? t("teach.courseManager.ai.enabled")
                : t("teach.courseManager.ai.disabled")
            }}
          </span>
          <span class="status-pill">{{ toneLabel }}</span>
        </div>
        <div class="hero-actions">
          <button
            type="button"
            class="ghost-btn"
            :disabled="!course"
            @click="router.push(`/teach/courses/${courseId}/sections`)"
          >
            {{ t("teach.courseManager.actions.openSectionsWorkspace") }}
          </button>
        </div>
        <div class="hero-links">
          <button
            type="button"
            class="utility-btn"
            @click="router.push('/teach/courses')"
          >
            {{ t("teach.courseManager.actions.backToCourses") }}
          </button>
          <button
            type="button"
            class="utility-btn"
            :disabled="aiLoading || dirty || aiSaving"
            @click="loadWorkspace"
          >
            {{ t("teach.courseManager.actions.refresh") }}
          </button>
        </div>
      </div>
    </section>

    <TaskStatePanel
      v-if="workspaceLoading"
      role="status"
      icon="clock"
      description=""
      :title="t('common.loading')"
    />
    <TaskStatePanel
      v-else-if="loadError"
      role="alert"
      tone="error"
      icon="alert"
      :title="t('teach.courseManager.workspace.loadErrorTitle')"
      :description="loadErrorMessage"
      :primary-label="t('teach.courseManager.actions.refresh')"
      :secondary-label="t('teach.courseManager.actions.backToCourses')"
      @primary="loadWorkspace"
      @secondary="router.push('/teach/courses')"
    />

    <TaskStatePanel
      v-else-if="!course"
      icon="search"
      :title="t('teach.courseManager.workspace.courseMissingTitle')"
      :description="t('teach.courseManager.workspace.courseMissingDescription')"
      :primary-label="t('teach.courseManager.actions.backToCourses')"
      @primary="router.push('/teach/courses')"
    />

    <section v-else class="workspace-panel">
      <p class="provider-state">
        {{ t("teach.resourcePreparation.providerUnknown") }}
      </p>
      <div v-if="aiWriteUncertain" role="alert">
        <p>
          {{
            t(
              aiReadbackFailed
                ? "teach.resourcePreparation.savedReadbackFailed"
                : "teach.resourcePreparation.unknownWrite",
            )
          }}
        </p>
        <pre v-if="aiReadback">{{
          JSON.stringify(aiReadback.profile, null, 2)
        }}</pre>
        <button type="button" class="ghost-btn" @click="inspectUnknown">
          {{ t("teach.resourcePreparation.refresh") }}
        </button>
      </div>
      <fieldset
        :disabled="aiSaving || aiWriteUncertain || aiLoading"
        class="ai-edit-boundary"
      >
        <div class="panel-head">
          <div>
            <span class="panel-kicker">{{
              t("teach.courseManager.workspace.aiQueueKicker")
            }}</span>
            <h2>{{ t("teach.courseManager.dialogs.aiProfile") }}</h2>
            <p>{{ t("teach.courseManager.ai.apiHint") }}</p>
          </div>
        </div>

        <div class="workspace-grid">
          <div class="workspace-main">
            <div v-loading="aiLoading" class="ai-form-shell">
              <div class="ai-form-stack">
                <section class="ai-form-group">
                  <header class="ai-form-group__head">
                    <div>
                      <span class="panel-kicker">{{
                        t("teach.courseManager.workspace.aiGroups.basics")
                      }}</span>
                      <h3>
                        {{ t("teach.courseManager.workspace.aiGroups.basics") }}
                      </h3>
                    </div>
                    <p>
                      {{
                        t("teach.courseManager.workspace.aiGroups.basicsHint")
                      }}
                    </p>
                  </header>

                  <el-form
                    :model="aiForm"
                    label-position="top"
                    class="ai-form-grid ai-form-grid--basics"
                  >
                    <el-form-item
                      :label="t('teach.courseManager.ai.enableLabel')"
                    >
                      <el-switch v-model="aiForm.enabled" />
                    </el-form-item>
                    <el-form-item
                      :label="t('teach.courseManager.ai.personaName')"
                    >
                      <el-input
                        v-model="aiForm.personaName"
                        :placeholder="
                          t('teach.courseManager.ai.personaNamePlaceholder')
                        "
                      />
                    </el-form-item>
                    <el-form-item :label="t('teach.courseManager.ai.tone')">
                      <el-select
                        v-model="aiForm.tone"
                        :placeholder="t('teach.courseManager.ai.selectTone')"
                      >
                        <el-option
                          :label="
                            t('teach.courseManager.ai.tones.professional')
                          "
                          value="professional"
                        />
                        <el-option
                          :label="t('teach.courseManager.ai.tones.friendly')"
                          value="friendly"
                        />
                        <el-option
                          :label="t('teach.courseManager.ai.tones.coaching')"
                          value="coaching"
                        />
                      </el-select>
                    </el-form-item>
                    <el-form-item
                      :label="t('teach.courseManager.ai.expertiseLevel')"
                    >
                      <el-input-number
                        v-model="aiForm.expertiseLevel"
                        :aria-label="t('teach.courseManager.ai.expertiseLevel')"
                        :precision="0"
                        class="rating-input"
                      />
                    </el-form-item>
                    <el-form-item
                      :label="t('teach.courseManager.ai.friendlinessLevel')"
                    >
                      <el-input-number
                        v-model="aiForm.friendlinessLevel"
                        :aria-label="
                          t('teach.courseManager.ai.friendlinessLevel')
                        "
                        :precision="0"
                        class="rating-input"
                      />
                    </el-form-item>
                    <el-form-item
                      :label="t('teach.courseManager.ai.citationPreference')"
                    >
                      <el-input-number
                        v-model="aiForm.citationPreference"
                        :aria-label="
                          t('teach.courseManager.ai.citationPreference')
                        "
                        :precision="0"
                        class="rating-input"
                      />
                    </el-form-item>
                    <el-form-item
                      :label="t('teach.courseManager.ai.personaDescription')"
                      class="span-3"
                    >
                      <el-input
                        v-model="aiForm.personaDescription"
                        type="textarea"
                        :rows="3"
                        :placeholder="
                          t(
                            'teach.courseManager.ai.personaDescriptionPlaceholder',
                          )
                        "
                      />
                    </el-form-item>
                  </el-form>
                </section>

                <section class="ai-form-group">
                  <header class="ai-form-group__head">
                    <div>
                      <span class="panel-kicker">{{
                        t("teach.courseManager.workspace.aiGroups.guidance")
                      }}</span>
                      <h3>
                        {{
                          t("teach.courseManager.workspace.aiGroups.guidance")
                        }}
                      </h3>
                    </div>
                    <p>
                      {{
                        t("teach.courseManager.workspace.aiGroups.guidanceHint")
                      }}
                    </p>
                  </header>

                  <el-form
                    :model="aiForm"
                    label-position="top"
                    class="ai-form-grid ai-form-grid--guidance"
                  >
                    <el-form-item
                      :label="t('teach.courseManager.ai.knowledgeOutline')"
                    >
                      <el-input
                        v-model="aiForm.knowledgeOutline"
                        type="textarea"
                        :autosize="{ minRows: 4, maxRows: 10 }"
                        :placeholder="
                          t(
                            'teach.courseManager.ai.knowledgeOutlinePlaceholder',
                          )
                        "
                      />
                    </el-form-item>
                    <el-form-item
                      :label="t('teach.courseManager.ai.responseGuidelines')"
                    >
                      <el-input
                        v-model="aiForm.responseGuidelines"
                        type="textarea"
                        :autosize="{ minRows: 4, maxRows: 10 }"
                        :placeholder="
                          t(
                            'teach.courseManager.ai.responseGuidelinesPlaceholder',
                          )
                        "
                      />
                    </el-form-item>
                    <el-form-item
                      :label="t('teach.courseManager.ai.sampleQuestions')"
                      class="span-2"
                    >
                      <el-input
                        v-model="aiForm.sampleQuestions"
                        type="textarea"
                        :autosize="{ minRows: 4, maxRows: 8 }"
                        :placeholder="
                          t('teach.courseManager.ai.sampleQuestionsPlaceholder')
                        "
                      />
                    </el-form-item>
                  </el-form>
                </section>
              </div>
            </div>
          </div>

          <aside class="workspace-side">
            <article class="side-card side-card--dense">
              <span class="panel-kicker">{{
                t("teach.courseManager.workspace.aiQueueKicker")
              }}</span>
              <strong class="side-card__title">
                {{
                  aiForm.personaName ||
                  course?.title ||
                  t("teach.courseManager.workspace.aiTitle")
                }}
              </strong>
              <p>{{ t("teach.courseManager.ai.apiHint") }}</p>
              <div class="side-stat-grid">
                <div
                  v-for="(item, index) in aiSummaryItems"
                  :key="item.label"
                  class="side-stat"
                  :class="{ 'is-full': index === aiSummaryItems.length - 1 }"
                >
                  <span>{{ item.label }}</span>
                  <strong>{{ item.value }}</strong>
                </div>
              </div>
              <div class="side-card__actions side-card__actions--split">
                <button
                  type="button"
                  class="ghost-btn"
                  :disabled="aiSaving || aiWriteUncertain || aiLoading"
                  @click="runSync"
                >
                  {{ t("teach.courseManager.workspace.aiWorkspaceSecondary") }}
                </button>
                <button
                  type="button"
                  class="ghost-btn danger-btn"
                  :disabled="aiSaving || aiWriteUncertain || aiLoading"
                  @click="runReset"
                >
                  {{ t("teach.courseManager.actions.resetConfig") }}
                </button>
                <button
                  type="button"
                  class="primary-btn side-card__primary"
                  :disabled="aiSaving || aiWriteUncertain || aiLoading"
                  @click="submitAiProfile"
                >
                  {{ t("teach.courseManager.workspace.aiWorkspacePrimary") }}
                </button>
              </div>
            </article>
          </aside>
        </div>
      </fieldset>
    </section>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import {
  useRoute,
  useRouter,
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
} from "vue-router";
import { useAuthStore } from "@/store/auth";
import { ElMessageBox } from "element-plus";
import TaskStatePanel from "@/components/ui/TaskStatePanel.vue";
import { useTeachCourseWorkspace } from "@/hooks/useTeachCourseWorkspace";

const { t } = useI18n();
const route = useRoute();
const router = useRouter();
const {
  invalidateWorkspace,
  aiWriteUncertain,
  aiReadbackFailed,
  aiReadback,
  refreshAiWriteOutcome,
  aiForm,
  aiLoading,
  aiSaving,
  ensureCourse,
  loadAiProfile,
  saveAiProfile,
  syncAiProfile,
  removeAiProfile,
} = useTeachCourseWorkspace();

const auth = useAuthStore();
let epoch = 0,
  disposed = false;
const workspaceLoading = ref(true);
const baseline = ref("");
const dirty = computed(
  () => !!baseline.value && JSON.stringify(aiForm) !== baseline.value,
);
const current = (scope) => !disposed && scope === epoch && auth.isAuthenticated;
const courseId = computed(() => Number(route.params.id));
const course = ref(null);
const loadError = ref(false);
const loadErrorMessage = ref("");
const toneLabel = computed(() => {
  const tone = aiForm.tone;
  if (tone === "friendly") {
    return t("teach.courseManager.ai.tones.friendly");
  }
  if (tone === "coaching") {
    return t("teach.courseManager.ai.tones.coaching");
  }
  return t("teach.courseManager.ai.tones.professional");
});
const aiSummaryItems = computed(() => [
  {
    label: t("teach.courseManager.ai.personaName"),
    value:
      aiForm.personaName ||
      course.value?.title ||
      t("teach.courseManager.workspace.aiTitle"),
  },
  {
    label: t("teach.courseManager.ai.tone"),
    value: toneLabel.value,
  },
  {
    label: t("teach.courseManager.ai.expertiseLevel"),
    value: String(aiForm.expertiseLevel || 0),
  },
  {
    label: t("teach.courseManager.ai.friendlinessLevel"),
    value: String(aiForm.friendlinessLevel || 0),
  },
  {
    label: t("teach.courseManager.ai.citationPreference"),
    value: String(aiForm.citationPreference || 0),
  },
]);

const loadWorkspace = async () => {
  if (aiSaving.value || (dirty.value && !aiWriteUncertain.value)) return;
  const scope = ++epoch,
    target = courseId.value;
  workspaceLoading.value = true;
  loadError.value = false;
  loadErrorMessage.value = "";
  if (!aiWriteUncertain.value) baseline.value = "";
  course.value = null;
  try {
    const loaded = await ensureCourse(target);
    if (!current(scope)) return;
    course.value = loaded;
    if (!loaded) return;
    if (aiWriteUncertain.value) await refreshAiWriteOutcome(target);
    else {
      await loadAiProfile(target);
      if (current(scope)) baseline.value = JSON.stringify(aiForm);
    }
  } catch (error) {
    if (current(scope)) {
      loadError.value = true;
      const status = error?.response?.data?.code || error?.response?.status;
      loadErrorMessage.value = t(
        status === 403
          ? "teach.resourcePreparation.forbidden"
          : "teach.courseManager.workspace.loadErrorDescription",
      );
    }
  } finally {
    if (current(scope)) workspaceLoading.value = false;
  }
};
const submitAiProfile = async () => {
  if (aiSaving.value || aiWriteUncertain.value || !course.value) return;
  const scope = epoch,
    target = courseId.value;
  try {
    if (await saveAiProfile(target)) {
      if (current(scope)) baseline.value = JSON.stringify(aiForm);
    }
  } catch {
    /* The hook retains unknown writes and reports failures. */
  }
};
const runSync = async () => {
  if (aiSaving.value || aiWriteUncertain.value || !course.value) return;
  const scope = epoch,
    target = courseId.value;
  if (dirty.value) {
    try {
      await ElMessageBox.confirm(t("teach.resourcePreparation.discardDraft"));
    } catch {
      return;
    }
  }
  if (!current(scope)) return;
  try {
    if (await syncAiProfile(target)) {
      if (current(scope)) baseline.value = JSON.stringify(aiForm);
    }
  } catch {
    /* Hook feedback. */
  }
};
const runReset = async () => {
  if (aiSaving.value || aiWriteUncertain.value || !course.value) return;
  const scope = epoch,
    target = courseId.value;
  try {
    if (await removeAiProfile(target)) {
      if (current(scope)) baseline.value = JSON.stringify(aiForm);
    }
  } catch {
    /* Hook feedback. */
  }
};
const inspectUnknown = async () => {
  const scope = epoch,
    target = courseId.value;
  try {
    const readback = await refreshAiWriteOutcome(target);
    if (!current(scope) || !readback) return;
    await ElMessageBox.confirm(t("teach.resourcePreparation.confirmReviewed"));
    if (!current(scope)) return;
    aiWriteUncertain.value = false;
    aiReadbackFailed.value = false;
  } catch {
    /* Keep draft and uncertainty until an authorized read succeeds. */
  }
};
const allowLeave = async () => {
  if (aiSaving.value) return false;
  if (!dirty.value && !aiWriteUncertain.value) return true;
  const scope = epoch;
  try {
    await ElMessageBox.confirm(t("teach.resourcePreparation.discardDraft"));
    return current(scope);
  } catch {
    return false;
  }
};
onBeforeRouteLeave(allowLeave);
onBeforeRouteUpdate(allowLeave);
const protectDraft = (event) => {
  if (dirty.value || aiSaving.value || aiWriteUncertain.value) {
    event.preventDefault();
    event.returnValue = "";
  }
};
window.addEventListener("beforeunload", protectDraft);
watch(
  () => [
    courseId.value,
    auth.accountRevision,
    auth.profile?.id,
    auth.isAuthenticated,
  ],
  () => {
    epoch++;
    baseline.value = "";
    course.value = null;
    invalidateWorkspace();
    if (auth.isAuthenticated) void loadWorkspace();
  },
  { immediate: true, flush: "sync" },
);
onBeforeUnmount(() => {
  disposed = true;
  epoch++;
  window.removeEventListener("beforeunload", protectDraft);
});
</script>

<style scoped>
.teach-course-workspace {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.workspace-hero,
.workspace-panel {
  border-radius: var(--radius-card);
  border: var(--glass-border);
  background: var(--color-bg-surface, #fff);
  box-shadow: var(--shadow-card);
}

.workspace-hero {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 16px;
  background: var(--surface-1);
}

.hero-copy {
  max-width: 720px;
}

.hero-side {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  min-width: 220px;
  max-width: 100%;
}

.hero-kicker,
.panel-kicker {
  display: inline-flex;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
  color: rgba(var(--color-primary-rgb), 0.7);
}

.hero-title {
  margin: 7px 0 5px;
  font-size: 1.75rem;
  color: var(--text-primary);
  text-wrap: balance;
  overflow-wrap: anywhere;
}

.hero-subtitle,
.panel-head p {
  margin: 0;
  color: var(--text-secondary);
  line-height: 1.65;
}

.hero-actions,
.action-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  align-content: flex-start;
}

.hero-links {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 12px;
}

.ghost-btn,
.primary-btn,
.utility-btn {
  min-height: 42px;
  padding: 0 16px;
  border-radius: 14px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--surface-1);
  color: var(--text-primary);
  font: inherit;
  font-size: 0.875rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    transform var(--transition-fast),
    border-color var(--transition-fast),
    box-shadow var(--transition-fast);
}

.ghost-btn:hover,
.primary-btn:hover {
  transform: translateY(-1px);
  border-color: rgba(var(--color-primary-rgb), 0.22);
  box-shadow: 0 10px 18px rgba(15, 23, 34, 0.06);
}

.primary-btn {
  background: var(--color-primary);
  border-color: transparent;
  color: var(--text-inverse);
}

.utility-btn {
  min-height: auto;
  padding: 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  color: var(--text-secondary);
  font-size: 0.8125rem;
  box-shadow: none;
}

.utility-btn:hover {
  transform: none;
  box-shadow: none;
  color: var(--color-primary);
}

.danger-btn {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.18);
}

.workspace-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px 16px 16px;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 6px;
}

.panel-head h2 {
  margin: 10px 0 8px;
  font-size: 2rem;
  color: var(--text-primary);
}

.hero-summary {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  min-height: 34px;
  padding: 0 12px;
  border-radius: 999px;
  background: rgba(99, 125, 149, 0.1);
  color: var(--text-secondary);
  font-size: 0.8125rem;
  font-weight: 700;
}

.status-pill--active {
  background: rgba(20, 184, 166, 0.12);
  color: #0f766e;
}

.workspace-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(240px, clamp(260px, 24vw, 320px));
  gap: 12px;
}

.workspace-grid,
.workspace-main,
.workspace-side,
.ai-form-shell,
.ai-form-stack,
.ai-form-group {
  min-width: 0;
  max-width: 100%;
}

.workspace-main {
  min-width: 0;
}

.workspace-side {
  display: grid;
  align-content: start;
  gap: 12px;
}

.side-card {
  display: grid;
  gap: 8px;
  padding: 12px;
  border-radius: var(--radius-card);
  border: 1px solid rgba(99, 125, 149, 0.12);
  background: var(--surface-1);
}

.side-card--dense {
  align-content: start;
}

.side-card__title {
  color: var(--text-primary);
  font-size: 1.02rem;
  font-weight: 700;
}

.side-stat-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.side-stat {
  display: grid;
  gap: 4px;
  padding: 8px 12px;
  border-radius: var(--radius-card);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  background: var(--surface-1);
}

.side-stat span {
  color: var(--text-secondary);
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.side-stat strong {
  color: var(--text-primary);
  font-size: 0.96rem;
  line-height: 1.4;
}

.side-stat.is-full {
  grid-column: 1 / -1;
}

.side-card__actions {
  display: grid;
  gap: 8px;
}

.side-card__actions--split {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.side-card__actions .ghost-btn,
.side-card__actions .primary-btn {
  width: 100%;
}

.side-card__primary {
  grid-column: 1 / -1;
}

.ai-form-shell {
  min-height: 0;
}

.ai-form-stack {
  display: grid;
  gap: 12px;
}

.ai-form-group {
  display: grid;
  gap: 10px;
  padding: 12px;
  border-radius: var(--radius-card);
  border: 1px solid rgba(99, 125, 149, 0.12);
  background: var(--surface-1);
}

.ai-form-group__head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
}

.ai-form-group__head > div {
  min-width: 0;
}

.ai-form-group__head h3 {
  margin: 8px 0 0;
  color: var(--text-primary);
  font-size: 1.04rem;
}

.ai-form-group__head p {
  margin: 0;
  max-width: 34ch;
  color: var(--text-secondary);
  font-size: 0.82rem;
  line-height: 1.55;
}

.ai-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 10px;
  min-width: 0;
}

.ai-form-grid--basics {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.ai-form-grid--guidance {
  grid-template-columns: minmax(0, 1fr);
}

.ai-form-grid--guidance :deep(.el-form-item),
.ai-form-grid--guidance :deep(.ep-form-item) {
  grid-column: 1 / -1;
}

.ai-form-grid :deep(.el-form-item) {
  min-width: 0;
  margin-bottom: 12px;
}

.ai-form-grid :deep(.el-form-item__label),
.ai-form-grid :deep(.ep-form-item__label) {
  overflow-wrap: anywhere;
  text-wrap: balance;
}

.ai-form-grid :deep(.el-form-item__content),
.ai-form-grid :deep(.ep-form-item__content) {
  min-width: 0;
  width: 100%;
}

.rating-input {
  width: 100%;
}

.ai-form-grid :deep(.el-input),
.ai-form-grid :deep(.ep-input),
.ai-form-grid :deep(.el-select),
.ai-form-grid :deep(.ep-select),
.ai-form-grid :deep(.el-input-number),
.ai-form-grid :deep(.ep-input-number),
.ai-form-grid :deep(.el-textarea),
.ai-form-grid :deep(.ep-textarea) {
  width: 100%;
}

.ai-form-grid :deep(.span-2) {
  grid-column: span 2;
}

.ai-form-grid :deep(.span-3) {
  grid-column: span 3;
}

.action-row {
  justify-content: flex-end;
}

@media (max-width: 900px) {
  .workspace-hero,
  .ai-form-group__head,
  .panel-head {
    flex-direction: column;
    align-items: flex-start;
  }

  .hero-side,
  .hero-actions,
  .hero-links,
  .action-row,
  .workspace-grid {
    width: 100%;
  }

  .hero-side {
    justify-content: flex-start;
  }

  .hero-summary,
  .hero-actions,
  .hero-links,
  .action-row {
    justify-content: flex-start;
  }

  .ai-form-grid,
  .ai-form-grid--basics,
  .ai-form-grid--guidance {
    grid-template-columns: 1fr;
  }

  .ai-form-grid :deep(.span-2) {
    grid-column: 1 / -1;
  }

  .ai-form-grid :deep(.span-3) {
    grid-column: 1 / -1;
  }

  .workspace-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .workspace-hero,
  .workspace-panel {
    padding: 16px;
  }

  .hero-actions,
  .hero-links,
  .action-row {
    flex-direction: column;
  }

  .ghost-btn,
  .primary-btn {
    width: 100%;
    justify-content: center;
  }

  .utility-btn {
    width: auto;
    justify-content: flex-start;
  }

  .ai-form-grid,
  .ai-form-grid--basics,
  .ai-form-grid--guidance {
    grid-template-columns: 1fr;
  }

  .ai-form-grid :deep(.span-2),
  .ai-form-grid :deep(.span-3) {
    grid-column: 1 / -1;
  }
}

.teach-course-workspace {
  gap: 16px;
}

.workspace-hero,
.workspace-panel,
.ai-form-group,
.side-card {
  border-radius: var(--radius-md);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  background: var(--surface-1);
  box-shadow: var(--shadow-sm);
}

.workspace-hero {
  padding: 16px 20px;
  background: var(--surface-1);
}

.hero-title {
  font-size: 1.7rem;
  line-height: 1.2;
}

.hero-subtitle,
.panel-head p,
.ai-form-group__head p {
  text-wrap: pretty;
}

.status-pill,
.ghost-btn,
.primary-btn,
.utility-btn {
  min-height: 44px;
}

.ghost-btn,
.primary-btn {
  border-radius: var(--radius-base);
}

.primary-btn {
  background: var(--color-primary);
  box-shadow: none;
}

.ghost-btn:hover,
.primary-btn:hover {
  transform: translateY(-1px);
}

.workspace-panel {
  padding: 16px;
}

.ai-form-group {
  padding: 16px;
}

.ai-form-group__head h3,
.side-card__title {
  color: var(--text-primary);
}

.side-stat strong {
  font-variant-numeric: tabular-nums;
}

.ai-form-grid :deep(.el-select__wrapper),
.ai-form-grid :deep(.ep-select__wrapper),
.ai-form-grid :deep(.el-input__wrapper),
.ai-form-grid :deep(.ep-input__wrapper),
.ai-form-grid :deep(.el-input-number__wrapper),
.ai-form-grid :deep(.ep-input-number__wrapper),
.ai-form-grid :deep(.el-textarea__inner),
.ai-form-grid :deep(.ep-textarea__inner) {
  width: 100%;
  box-sizing: border-box;
  max-width: 100%;
  min-height: 44px;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.ai-form-grid :deep(.el-input),
.ai-form-grid :deep(.ep-input),
.ai-form-grid :deep(.el-select),
.ai-form-grid :deep(.ep-select),
.ai-form-grid :deep(.el-input-number),
.ai-form-grid :deep(.ep-input-number),
.ai-form-grid :deep(.el-textarea),
.ai-form-grid :deep(.ep-textarea) {
  min-width: 0;
  max-width: 100%;
}

@media (max-width: 700px) {
  .hero-side,
  .hero-summary,
  .hero-actions,
  .hero-links,
  .action-row {
    width: 100%;
  }

  .hero-side {
    align-items: stretch;
  }

  .side-card__actions--split {
    grid-template-columns: 1fr;
  }

  .ai-form-grid--basics {
    grid-template-columns: 1fr;
  }

  .ai-form-grid :deep(.span-3) {
    grid-column: 1 / -1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .ghost-btn,
  .primary-btn,
  .utility-btn {
    transition: none;
  }
}

@media (forced-colors: active) {
  .workspace-hero,
  .workspace-panel,
  .ai-form-group,
  .side-card {
    forced-color-adjust: auto;
    background: Canvas;
    color: CanvasText;
    border: 1px solid CanvasText;
    box-shadow: none;
  }

  .ghost-btn,
  .primary-btn,
  .utility-btn {
    forced-color-adjust: auto;
    border: 1px solid CanvasText;
    background: Canvas;
    color: CanvasText;
  }
}
.teach-course-workspace {
  color: var(--text-primary);
  font-size: 1rem;
}
.workspace-hero,
.workspace-panel,
.side-card,
.ai-form-group {
  background: var(--surface-1);
  border-color: var(--border-light);
}
.ai-edit-boundary {
  border: 0;
  padding: 0;
  margin: 0;
  min-width: 0;
}
.provider-state {
  color: var(--text-secondary);
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
button:focus-visible {
  outline: 3px solid var(--primary);
  outline-offset: 3px;
}
@media (prefers-reduced-motion: reduce) {
  *,
  *::before,
  *::after {
    animation: none !important;
    transition: none !important;
  }
}

.ai-edit-boundary :deep(.el-select__wrapper) {
  background: var(--surface-2) !important;
  border: 1px solid var(--border-light);
}
.ai-edit-boundary :deep(.el-select__selected-item) {
  color: var(--text-primary) !important;
}

.hero-kicker,
.panel-kicker,
.ai-edit-boundary :deep(.el-form-item__label) {
  color: var(--text-secondary);
}

.ai-edit-boundary :deep(.el-form-item__label),
.ai-edit-boundary :deep(.el-select__wrapper) {
  font-size: 0.875rem;
  line-height: 1.5;
}

.ai-edit-boundary :deep(.el-form-item__label) {
  height: auto;
}

.ai-edit-boundary :deep(.el-textarea__inner) {
  font-size: 0.875rem;
}
</style>
