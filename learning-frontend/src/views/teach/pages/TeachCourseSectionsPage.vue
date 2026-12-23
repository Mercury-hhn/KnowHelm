<template>
  <div class="teach-course-workspace">
    <section class="workspace-hero">
      <div class="hero-copy">
        <span class="hero-kicker">{{
          t("teach.courseManager.workspace.sectionsKicker")
        }}</span>
        <h1 class="hero-title">
          {{
            course?.title || t("teach.courseManager.workspace.sectionsTitle")
          }}
        </h1>
        <p class="hero-subtitle">
          {{
            course
              ? t("teach.courseManager.workspace.sectionsDescription")
              : t("teach.courseManager.workspace.courseMissingDescription")
          }}
        </p>
      </div>
      <div class="hero-side">
        <div class="hero-actions">
          <button
            type="button"
            class="primary-btn"
            :disabled="!course"
            @click="openSectionForm()"
          >
            {{ t("teach.courseManager.sections.add") }}
          </button>
          <button
            type="button"
            class="ghost-btn"
            :disabled="!course"
            @click="router.push(`/teach/courses/${courseId}/assistant`)"
          >
            {{ t("teach.courseManager.actions.openAiWorkspace") }}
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
            :disabled="sectionsLoading"
            @click="loadWorkspace"
          >
            {{ t("teach.courseManager.actions.refresh") }}
          </button>
        </div>
      </div>
    </section>

    <TeachingWriteRecovery
      :operations="['SECTION_CREATE']"
      :course-id="courseId"
      @changed="teachingWritesChanged"
      @recovered="teachingWriteRecovered"
    />

    <TaskStatePanel
      v-if="workspaceLoading"
      :title="t('common.loading')"
      :description="t('common.loading')"
    />
    <TaskStatePanel
      v-else-if="loadError"
      tone="error"
      icon="alert"
      :title="t('teach.courseManager.workspace.loadErrorTitle')"
      :description="t('teach.courseManager.workspace.loadErrorDescription')"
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
      <div class="panel-head">
        <div>
          <span class="panel-kicker">{{
            t("teach.courseManager.workspace.sectionsQueueKicker")
          }}</span>
          <h2>{{ t("teach.courseManager.dialogs.manageSections") }}</h2>
          <p>{{ t("teach.courseManager.sections.apiHint") }}</p>
        </div>
        <div class="panel-meta">
          <span class="panel-badge">{{
            t("teach.courseManager.sections.count", { count: sections.length })
          }}</span>
          <span class="panel-badge panel-badge--soft">{{
            getStatusLabel(course.status)
          }}</span>
        </div>
      </div>

      <div class="workspace-grid">
        <div class="workspace-main">
          <div v-loading="sectionsLoading" class="section-list">
            <div v-if="sections.length" class="section-stack">
              <div class="section-table__head" aria-hidden="true">
                <span>{{ t("teach.courseManager.sections.title") }}</span>
                <span>{{ t("teach.courseManager.sections.sort") }}</span>
                <span>{{
                  t("teach.courseManager.workspace.tableActions")
                }}</span>
              </div>
              <article
                v-for="section in sections"
                :key="section.id"
                class="section-item"
              >
                <div class="section-copy">
                  <h3>{{ section.title }}</h3>
                </div>
                <div class="section-table__meta">
                  <span class="section-order">{{
                    t("teach.courseManager.sections.order", {
                      sort: section.sort || 0,
                    })
                  }}</span>
                </div>
                <div class="section-actions">
                  <router-link
                    :to="{
                      path: '/teach/resources',
                      query: {
                        courseId: String(section.courseId || selectedCourseId || ''),
                        sectionId: String(section.id),
                      },
                    }"
                    class="row-btn"
                  >
                    资源管理
                  </router-link>
                  <button
                    type="button"
                    class="row-btn"
                    @click="openSectionForm(section)"
                  >
                    {{ t("teach.courseManager.actions.edit") }}
                  </button>
                  <button
                    type="button"
                    class="row-btn row-btn-danger"
                    @click="deleteSection(section)"
                  >
                    {{ t("teach.courseManager.actions.delete") }}
                  </button>
                </div>
              </article>
            </div>

            <TaskStatePanel
              v-else
              icon="list"
              :title="t('teach.courseManager.workspace.emptySectionsTitle')"
              :description="t('teach.courseManager.sections.empty')"
              :primary-label="t('teach.courseManager.sections.add')"
              @primary="openSectionForm()"
            />
          </div>
        </div>

        <aside
          class="workspace-side"
          :aria-label="t('teach.courseManager.workspace.sectionsSideLabel')"
        >
          <article class="side-card side-card--accent">
            <span class="side-card__eyebrow">{{
              t("teach.courseManager.workspace.sectionsWorkspaceTitle")
            }}</span>
            <strong class="side-card__title">{{
              t("teach.courseManager.sections.count", {
                count: sections.length,
              })
            }}</strong>
            <p>
              {{ t("teach.courseManager.workspace.sectionsWorkspaceHint") }}
            </p>
            <div class="side-card__actions">
              <button
                type="button"
                class="primary-btn"
                :disabled="!course"
                @click="openSectionForm()"
              >
                {{
                  t("teach.courseManager.workspace.sectionsWorkspacePrimary")
                }}
              </button>
              <button
                type="button"
                class="ghost-btn"
                :disabled="!course"
                @click="router.push(`/teach/courses/${courseId}/assistant`)"
              >
                {{
                  t("teach.courseManager.workspace.sectionsWorkspaceSecondary")
                }}
              </button>
            </div>
          </article>

          <article class="side-card side-card--dense">
            <span class="side-card__eyebrow">{{
              t("teach.courseManager.workspace.tableMetrics")
            }}</span>
            <div class="side-card__chips">
              <span>{{
                t("teach.courseManager.stats.sections", {
                  count: sections.length,
                })
              }}</span>
              <span>{{ getStatusLabel(course.status) }}</span>
            </div>
          </article>
        </aside>
      </div>
    </section>

    <el-dialog
      v-model="showSectionDialog"
      class="section-save-dialog"
      :title="
        editingSection
          ? t('teach.courseManager.dialogs.editSection')
          : t('teach.courseManager.dialogs.createSection')
      "
      width="min(460px, calc(100vw - 32px))"
      :before-close="closeSectionDialog"
    >
      <el-form
        :disabled="sectionSaving"
        :model="sectionForm"
        label-position="top"
      >
        <el-form-item :label="t('teach.courseManager.sections.title')" required>
          <el-input
            v-model="sectionForm.title"
            :placeholder="t('teach.courseManager.sections.titlePlaceholder')"
          />
        </el-form-item>
        <el-form-item :label="t('teach.courseManager.sections.sort')">
          <el-input-number
            v-model="sectionForm.sort"
            :aria-label="t('teach.courseManager.sections.sort')"
            :min="1"
            :max="999"
            class="sort-input"
          />
        </el-form-item>
      </el-form>
      <p v-if="saveUnknown" role="alert">
        {{ t("teach.courseManager.messages.writeUnknown") }}
      </p>
      <template #footer>
        <el-button :disabled="sectionSaving" @click="closeSectionDialog()">{{
          t("teach.courseManager.actions.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :disabled="saveUnknown"
          :loading="sectionSaving"
          @click="submitSection"
          >{{ t("teach.courseManager.actions.save") }}</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onUnmounted, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import {
  useRoute,
  useRouter,
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
} from "vue-router";
import { useAuthStore } from "@/store/auth";
import { confirmAction } from "@/utils/notify";
import TaskStatePanel from "@/components/ui/TaskStatePanel.vue";
import { useTeachCourseWorkspace } from "@/hooks/useTeachCourseWorkspace";
import TeachingWriteRecovery from "@/components/teach/TeachingWriteRecovery.vue";

const { t } = useI18n();
const route = useRoute();
const router = useRouter();
const {
  invalidateWorkspace,
  sections,
  sectionsLoading,
  sectionSaving,
  ensureCourse,
  loadSections,
  saveSection,
  removeSection,
} = useTeachCourseWorkspace();

const auth = useAuthStore();
let epoch = 0;
let active = true;
let baseline = "";
const current = (version) => active && version === epoch;
const workspaceLoading = ref(true);
const courseId = computed(() => Number(route.params.id));
const course = ref(null);
const loadError = ref(false);
const showSectionDialog = ref(false);
const saveUnknown = ref(false);
const editingSection = ref(null);
const sectionForm = reactive({
  title: "",
  sort: 1,
});

const getStatusLabel = (status) =>
  ({
    ACTIVE: t("teach.courseManager.status.active"),
    DRAFT: t("teach.courseManager.status.draft"),
    COMPLETED: t("teach.courseManager.status.completed"),
  })[status] || t("teach.courseManager.status.unknown");

const resetSectionForm = () => {
  Object.assign(sectionForm, {
    title: "",
    sort: Math.max(sections.value.length + 1, 1),
  });
  editingSection.value = null;
};

const loadWorkspace = async () => {
  const version = ++epoch;
  const target = courseId.value;
  invalidateWorkspace();
  course.value = null;
  workspaceLoading.value = true;
  loadError.value = false;
  try {
    const loaded = await ensureCourse(target);
    if (!current(version)) return;
    course.value = loaded;
    if (loaded) await loadSections(target);
  } catch {
    if (current(version)) loadError.value = true;
  } finally {
    if (current(version)) workspaceLoading.value = false;
  }
};

const closeSectionDialog = async (done) => {
  if (sectionSaving.value) return;
  const version = epoch;
  if (
    JSON.stringify(sectionForm) !== baseline &&
    !(await confirmAction(t("teach.courseManager.cover.discard")))
  )
    return;
  if (!current(version) || sectionSaving.value) return;
  showSectionDialog.value = false;
  resetSectionForm();
  if (typeof done === "function") done();
};

const openSectionForm = (section = null) => {
  if (!course.value || sectionSaving.value) {
    return;
  }
  if (section) {
    editingSection.value = section;
    Object.assign(sectionForm, {
      title: section.title || "",
      sort: Number(section.sort) || 1,
    });
  } else {
    resetSectionForm();
  }
  baseline = JSON.stringify(sectionForm);
  showSectionDialog.value = true;
};

const submitSection = async () => {
  if (sectionSaving.value || saveUnknown.value) return;
  const version = epoch;
  try {
    const saved = await saveSection({
      courseId: courseId.value,
      sectionId: editingSection.value?.id || null,
      title: sectionForm.title,
      sort: sectionForm.sort,
    });
    if (!saved || !current(version)) {
      return;
    }
    course.value = {
      ...course.value,
      sectionCount: sections.value.length,
    };
    showSectionDialog.value = false;
    resetSectionForm();
  } catch (error) {
    if (current(version) && error?.writeOutcomeUnknown)
      saveUnknown.value = true;
  }
};

const teachingWritesChanged = (records) => {
  saveUnknown.value = records.some(
    (record) =>
      record.state === "UNCONFIRMED" && (record.attempted || !record.rejection),
  );
};
const teachingWriteRecovered = async (receipt, record) => {
  if (receipt.state === "UNCONFIRMED") return;
  const payload = {
    courseId: courseId.value,
    title: sectionForm.title.trim(),
    sort: Number(sectionForm.sort) || 1,
  };
  if (
    showSectionDialog.value &&
    !editingSection.value &&
    JSON.stringify(payload) === JSON.stringify(record?.payload)
  ) {
    showSectionDialog.value = false;
    resetSectionForm();
  }
  await loadWorkspace();
};

const deleteSection = async (section) => {
  const version = epoch;
  const target = courseId.value;
  try {
    const deleted = await removeSection(section);
    if (!deleted || !current(version)) {
      return;
    }
    await loadSections(target);
    if (!current(version)) return;
    course.value = {
      ...course.value,
      sectionCount: sections.value.length,
    };
  } catch {
    /* Keep the current workspace after a rejected deletion. */
  }
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.isAuthenticated,
  ],
  () => {
    saveUnknown.value = false;
  },
  { flush: "sync" },
);
watch(
  [
    courseId,
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.isAuthenticated,
  ],
  () => {
    showSectionDialog.value = false;
    resetSectionForm();
    void loadWorkspace();
  },
  { immediate: true, flush: "sync" },
);
const allowNavigation = async () => {
  const version = epoch;
  if (sectionSaving.value) return false;
  if (!(showSectionDialog.value && JSON.stringify(sectionForm) !== baseline))
    return true;
  const confirmed = await confirmAction(t("teach.courseManager.cover.discard"));
  return current(version) && confirmed;
};
onBeforeRouteLeave(allowNavigation);
onBeforeRouteUpdate(allowNavigation);
const warnBeforeUnload = (event) => {
  if (
    sectionSaving.value ||
    (showSectionDialog.value && JSON.stringify(sectionForm) !== baseline)
  ) {
    event.preventDefault();
    event.returnValue = "";
  }
};
window.addEventListener("beforeunload", warnBeforeUnload);
onUnmounted(() => window.removeEventListener("beforeunload", warnBeforeUnload));

onUnmounted(() => {
  active = false;
  epoch += 1;
});
</script>

<style scoped>
.teach-courses-page,
.teach-classes-page,
.teach-course-workspace,
:global(.course-save-dialog),
:global(.class-dialog) {
  --el-font-size-base: 0.875rem;
  --el-font-size-small: 0.8125rem;
}

.teach-course-workspace {
  display: flex;
  flex-direction: column;
  gap: 12px;
  font-size: 1rem;
}

:global(.section-save-dialog .el-form-item__label) {
  height: auto;
  font-size: 0.75rem !important;
  line-height: 1.5;
}

.workspace-hero,
.workspace-panel {
  border-radius: var(--radius-lg);
  border: var(--glass-border);
  background: var(--color-bg-surface, #fff);
  box-shadow: var(--shadow-sm);
}

.workspace-hero {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  background: var(--color-bg-surface);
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
}

.hero-kicker,
.panel-kicker {
  display: inline-flex;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
  color: var(--primary);
}

.hero-title {
  margin: 6px 0 4px;
  font-size: 1.45rem;
  color: var(--color-text);
}

.hero-subtitle,
.panel-head p {
  margin: 0;
  color: var(--color-text-secondary);
  line-height: 1.65;
}

.hero-actions {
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
.row-btn,
.utility-btn {
  min-height: 36px;
  padding: 0 12px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--color-bg-surface);
  color: var(--color-text);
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
.primary-btn:hover,
.row-btn:hover {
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
  color: var(--color-text-secondary);
  font-size: 0.8125rem;
  box-shadow: none;
}

.utility-btn:hover {
  transform: none;
  box-shadow: none;
  color: var(--color-primary);
}

.row-btn-danger {
  color: var(--color-danger-strong);
  border-color: rgba(var(--color-danger-rgb), 0.16);
}

.workspace-panel {
  padding: 12px;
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
  color: var(--color-text);
  font-size: 2.7rem;
}

.panel-meta {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.panel-badge {
  display: inline-flex;
  align-items: center;
  min-height: 32px;
  padding: 0 12px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.08);
  color: var(--primary);
  font-size: 0.8125rem;
  font-weight: 700;
}

.panel-badge--soft {
  background: rgba(99, 125, 149, 0.1);
  color: var(--color-text-secondary);
}

.hero-summary,
.side-card__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.workspace-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 286px;
  gap: 12px;
}

.workspace-main {
  min-width: 0;
}

.workspace-side {
  display: grid;
  align-content: start;
  gap: 16px;
}

.side-card {
  display: grid;
  gap: 8px;
  padding: 12px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(99, 125, 149, 0.12);
  background: var(--color-bg-surface);
}

.side-card--accent {
  background: var(--color-bg-surface);
}

.side-card__eyebrow {
  color: var(--primary);
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
}

.side-card--dense {
  align-content: start;
}

.side-card__title {
  color: var(--color-text);
  font-size: 1.02rem;
  font-weight: 700;
}

.side-card p {
  margin: 0;
  color: var(--color-text-secondary);
  line-height: 1.6;
}

.side-card__actions {
  display: grid;
  gap: 12px;
}

.side-card__actions--split {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.side-card__actions .ghost-btn {
  width: 100%;
}

.side-card__chips span {
  display: inline-flex;
  align-items: center;
  min-height: 28px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  font-size: 0.75rem;
  font-weight: 700;
}

.section-list {
  min-height: 220px;
}

.section-stack {
  display: grid;
  gap: 8px;
}

.section-table__head {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 120px 120px;
  gap: 12px;
  align-items: center;
  padding: 0 4px 0 12px;
  color: var(--color-text-secondary);
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
}

.section-item {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 120px auto;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  min-height: 48px;
  padding: 8px 12px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(99, 125, 149, 0.14);
  background: var(--color-bg-surface);
}

.section-copy {
  display: grid;
  gap: 4px;
}

.section-copy h3 {
  margin: 0;
  color: var(--color-text);
  font-size: 0.96rem;
}

.section-table__meta {
  display: flex;
  justify-content: flex-start;
  align-items: center;
}

.section-order {
  display: inline-flex;
  align-items: center;
  min-height: 26px;
  width: fit-content;
  padding: 0 12px;
  border-radius: 999px;
  background: rgba(var(--color-accent-rgb), 0.1);
  color: var(--primary);
  font-size: 0.75rem;
  font-weight: 700;
}

.section-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.row-btn {
  min-height: 32px;
  padding: 0 12px;
  font-size: 0.8125rem;
}

.sort-input {
  width: 100%;
}

@media (max-width: 900px) {
  .panel-head h2 {
    font-size: 2rem;
  }

  .workspace-hero,
  .panel-head {
    flex-direction: column;
    align-items: flex-start;
  }

  .hero-side,
  .hero-actions,
  .hero-links,
  .section-actions,
  .workspace-grid {
    width: 100%;
  }

  .hero-side {
    justify-content: flex-start;
  }

  .hero-actions,
  .hero-links {
    justify-content: flex-start;
  }

  .workspace-grid {
    grid-template-columns: 1fr;
  }

  .section-item {
    grid-template-columns: 1fr;
  }

  .section-table__head {
    display: none;
  }

  .section-table__meta {
    justify-content: flex-start;
  }
}

@media (max-width: 640px) {
  .workspace-hero,
  .workspace-panel {
    padding: 16px;
  }

  .hero-actions,
  .hero-links,
  .section-actions {
    flex-direction: column;
  }

  .ghost-btn,
  .primary-btn,
  .row-btn {
    width: 100%;
    justify-content: center;
  }

  .utility-btn {
    width: auto;
    justify-content: flex-start;
  }
}
</style>
