<template>
  <div class="leaderboard-page system-page">
    <section class="leaderboard-page__header">
      <StudentCourseContext
        :eyebrow="t('studentCourseContext.eyebrow')"
        :title="t('leaderboardPage.title')"
        :description="t('leaderboardPage.subtitle')"
        :course-label="t('common.currentCourse')"
        :course-name="leadCourseName"
        :course-hint="leaderboardCourseHint"
        :primary-label="t('common.returnCourse')"
        :primary-to="leadCourseDetailTo"
        :secondary-label="t('common.viewPath')"
        :secondary-to="leadCoursePathTo"
        compact
      />

      <StudentMetricRail :items="noteRailItems" compact />
    </section>

    <section
      class="system-card leaderboard-page__content"
      aria-labelledby="leaderboard-board-title"
    >
      <div class="leaderboard-page__intro">
        <span>{{ t("leaderboardPage.kicker") }}</span>
        <strong id="leaderboard-board-title">{{
          t("leaderboardPage.boardTitle")
        }}</strong>
      </div>
      <Leaderboard :title="t('leaderboardPage.boardTitle')" type="global" />
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted } from "vue";
import { useI18n } from "vue-i18n";
import StudentCourseContext from "@/components/student/StudentCourseContext.vue";
import StudentMetricRail from "@/components/student/StudentMetricRail.vue";
import { useStudentLeadCourse } from "@/hooks/useStudentLeadCourse";
import Leaderboard from "@/components/Leaderboard.vue";

const { t, tm } = useI18n();
const {
  leadCourse,
  leadCourseName,
  leadCourseDetailTo,
  leadCoursePathTo,
  loadLeadCourse,
} = useStudentLeadCourse();

const noteItems = computed(() => tm("leaderboardPage.notes") || []);
const summarizeNoteValue = (note) => {
  const text = String(note || "").trim();
  return (
    text.split(/[，,。.!！；;]/)[0] || t("leaderboardPage.panels.notesTitle")
  );
};
const noteRailItems = computed(() =>
  noteItems.value.map((item, index) => {
    const isTextNote = typeof item === "string";
    return {
      label: isTextNote ? t("leaderboardPage.panels.notesTitle") : item.label,
      value: isTextNote ? summarizeNoteValue(item) : item.value,
      hint: isTextNote ? item : item.description,
      tone: index === 0 ? "accent" : index === 1 ? "warning" : "success",
    };
  }),
);
const leaderboardCourseHint = computed(() => {
  const raw = leadCourse.value?.progress;
  const progress = raw == null ? null : Number(raw);
  return progress !== null && Number.isFinite(progress) && progress >= 0
    ? `${t("leaderboardPage.kicker")} · ${progress}%`
    : t("leaderboardPage.kicker");
});

onMounted(() => {
  loadLeadCourse();
});
</script>

<style scoped>
.leaderboard-page {
  display: grid;
  gap: 16px;
  min-width: 0;
  font-size: 1rem;
  overflow-wrap: anywhere;
}

.leaderboard-page :deep(.student-course-context__title),
.leaderboard-page :deep(.student-metric-rail__value) {
  line-height: 1.35;
}

.leaderboard-page :deep(.student-metric-rail__label) {
  white-space: normal;
  overflow-wrap: anywhere;
}

.leaderboard-page__header {
  display: grid;
  gap: 16px;
}

.leaderboard-page__content {
  display: grid;
  gap: 16px;
  padding: 20px;
  background: var(--surface-1);
  color: var(--text-primary);
  border: 1px solid var(--border-light);
}

.leaderboard-page__intro {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 16px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-light);
  background: var(--surface-2);
}

.leaderboard-page__intro span {
  color: var(--text-secondary);
  font-size: 0.75rem;
  font-weight: 800;
  letter-spacing: 0;
  text-transform: none;
}

.leaderboard-page__intro strong {
  color: var(--text-primary);
  font-size: 1rem;
}

/* Keep text reflow local to this route while the ranking component is shared. */
.leaderboard-page :deep(.leaderboard-shell__eyebrow) {
  font-size: 0.75rem;
}

.leaderboard-page :deep(.leaderboard-side-card__eyebrow) {
  font-size: 0.75rem;
}

.leaderboard-page :deep(.leaderboard-shell__title),
.leaderboard-page :deep(.leaderboard-side-card h3) {
  line-height: 1.35;
}

.leaderboard-page :deep(.leaderboard-shell__head) {
  flex-wrap: wrap;
}

.leaderboard-page :deep(.leaderboard-podium) {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 14rem), 1fr));
}

.leaderboard-page :deep(.leaderboard-body) {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 24rem), 1fr));
}

.leaderboard-page :deep(.leaderboard-row) {
  display: flex;
  flex-wrap: wrap;
}

.leaderboard-page :deep(.leaderboard-row__identity) {
  flex: 1 1 14rem;
}

.leaderboard-page :deep(.leaderboard-row__avatar) {
  flex-shrink: 0;
}

.leaderboard-page :deep(.leaderboard-row__copy strong) {
  overflow: visible;
  white-space: normal;
}

.leaderboard-page :deep(.leaderboard-side-card__metric) {
  flex-wrap: wrap;
}

@media (max-width: 720px) {
  .leaderboard-page__intro {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
