<template>
  <AdminPageShell
    compact
    :kicker="t('admin.profile.hero.kicker')"
    :title="t('admin.profile.hero.title')"
    :description="t('admin.profile.hero.description')"
    :badge="t('admin.profile.hero.badge')"
  >
    <section class="summary-grid summary-strip">
      <article
        v-for="item in summaryCards"
        :key="item.label"
        :class="['summary-card', `summary-card--${item.tone}`]"
      >
        <span class="summary-label">{{ item.label }}</span>
        <strong class="summary-value">{{ item.value }}</strong>
        <p class="summary-hint">{{ item.hint }}</p>
      </article>
    </section>

    <section class="operations-grid">
      <article class="panel-card queue-panel">
        <div class="section-head">
          <div>
            <span class="section-kicker">{{
              t("admin.profile.queue.kicker")
            }}</span>
            <h2>{{ t("admin.profile.queue.title") }}</h2>
            <p>{{ t("admin.profile.queue.description") }}</p>
          </div>
          <span class="section-chip">{{ t("admin.profile.queue.badge") }}</span>
        </div>

        <div class="field-stack">
          <label class="field-block">
            <span class="field-label">{{
              t("admin.profile.queue.fields.userIds")
            }}</span>
            <el-input
              v-model="userIdsInput"
              type="textarea"
              :rows="3"
              :placeholder="t('admin.profile.queue.placeholders.userIds')"
            />
          </label>
          <label class="field-block">
            <span class="field-label">{{
              t("admin.profile.queue.fields.teacherIds")
            }}</span>
            <el-input
              v-model="teacherIdsInput"
              type="textarea"
              :rows="3"
              :placeholder="t('admin.profile.queue.placeholders.teacherIds')"
            />
          </label>
        </div>

        <div class="switch-card">
          <div class="switch-copy">
            <span class="field-label">{{
              t("admin.profile.queue.fields.refreshAll")
            }}</span>
            <p>{{ t("admin.profile.queue.fields.refreshAllHint") }}</p>
          </div>
          <el-switch v-model="refreshAll" />
        </div>

        <div class="queue-actions">
          <el-button
            type="primary"
            :loading="scheduling"
            @click="handleSchedule"
          >
            <Timer :size="16" />
            {{ t("admin.profile.actions.schedule") }}
          </el-button>
          <el-button
            type="warning"
            plain
            :loading="flushing"
            @click="handleFlush"
          >
            <RefreshCw :size="16" />
            {{ t("admin.profile.actions.flush") }}
          </el-button>
        </div>
      </article>

      <article class="panel-card protocol-panel">
        <div class="section-head section-head--stacked">
          <div>
            <span class="section-kicker">{{
              t("admin.profile.protocol.kicker")
            }}</span>
            <h2>{{ t("admin.profile.protocol.title") }}</h2>
            <p>{{ t("admin.profile.protocol.description") }}</p>
          </div>
        </div>

        <ul class="protocol-list">
          <li v-for="note in protocolNotes" :key="note" class="protocol-item">
            <ShieldCheck :size="16" />
            <span>{{ note }}</span>
          </li>
        </ul>

        <div class="result-block">
          <div class="result-head">
            <div>
              <span class="section-kicker">{{
                t("admin.profile.protocol.result.kicker")
              }}</span>
              <h3>{{ t("admin.profile.protocol.result.title") }}</h3>
            </div>
            <span class="section-chip">{{
              t("admin.profile.protocol.result.badge")
            }}</span>
          </div>

          <div v-if="lastResult" class="result-grid">
            <article class="result-card">
              <span class="result-label">{{
                t("admin.profile.protocol.result.metrics.users")
              }}</span>
              <strong class="result-value">{{
                lastResult.scheduledUsers || 0
              }}</strong>
            </article>
            <article class="result-card">
              <span class="result-label">{{
                t("admin.profile.protocol.result.metrics.teachers")
              }}</span>
              <strong class="result-value">{{
                lastResult.scheduledTeachers || 0
              }}</strong>
            </article>
            <article class="result-card">
              <span class="result-label">{{
                t("admin.profile.protocol.result.metrics.mode")
              }}</span>
              <strong class="result-value result-value--small">
                {{
                  lastResult.refreshAllTriggered
                    ? t("admin.profile.protocol.result.metrics.full")
                    : t("admin.profile.protocol.result.metrics.targeted")
                }}
              </strong>
            </article>
          </div>

          <div v-else class="empty-callout">
            <Sparkles :size="18" />
            <div>
              <strong>{{
                t("admin.profile.protocol.result.emptyTitle")
              }}</strong>
              <p>{{ t("admin.profile.protocol.result.emptyDescription") }}</p>
            </div>
          </div>
        </div>
      </article>
    </section>

    <section class="panel-card lookup-panel">
      <div class="lookup-head">
        <div>
          <span class="section-kicker">{{
            t("admin.profile.lookup.kicker")
          }}</span>
          <h2>{{ t("admin.profile.lookup.title") }}</h2>
          <p>{{ t("admin.profile.lookup.description") }}</p>
        </div>
        <div class="lookup-controls">
          <label class="field-block field-block--compact">
            <span class="field-label">{{
              t("admin.profile.lookup.inputLabel")
            }}</span>
            <el-input
              v-model="teacherLookupId"
              :placeholder="t('admin.profile.lookup.inputPlaceholder')"
            />
          </label>
          <el-button
            type="primary"
            :loading="teacherProfileLoading"
            @click="loadTeacherProfile"
          >
            <Search :size="16" />
            {{ t("admin.profile.actions.lookup") }}
          </el-button>
        </div>
      </div>

      <div v-if="teacherProfile" class="lookup-dashboard">
        <div class="lookup-metrics">
          <article
            v-for="item in teacherMetrics"
            :key="item.label"
            class="metric-card"
          >
            <span class="metric-label">{{ item.label }}</span>
            <strong class="metric-value">{{ item.value }}</strong>
          </article>
        </div>

        <div class="narrative-grid">
          <article
            v-for="item in profileNarratives"
            :key="item.label"
            class="narrative-card"
          >
            <span class="section-kicker">{{ item.label }}</span>
            <p>{{ item.value }}</p>
          </article>
        </div>
      </div>

      <div v-else class="empty-callout empty-callout--soft">
        <User :size="18" />
        <div>
          <strong>{{ t("admin.profile.lookup.emptyTitle") }}</strong>
          <p>{{ t("admin.profile.lookup.emptyDescription") }}</p>
        </div>
      </div>
    </section>
  </AdminPageShell>
</template>

<script setup>
import { computed, ref } from "vue";
import { useI18n } from "vue-i18n";
import {
  RefreshCw,
  Search,
  ShieldCheck,
  Sparkles,
  Timer,
  User,
} from "lucide-vue-next";
import http from "@/api/http";
import notify from "@/utils/notify";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";

const { t } = useI18n();

const userIdsInput = ref("");
const teacherIdsInput = ref("");
const refreshAll = ref(false);
const scheduling = ref(false);
const flushing = ref(false);
const lastResult = ref(null);
const teacherLookupId = ref("");
const teacherProfileLoading = ref(false);
const teacherProfile = ref(null);

const parseIds = (input) =>
  input
    .split(",")
    .map((value) => value.trim())
    .filter(Boolean)
    .map((value) => Number.parseInt(value, 10))
    .filter((value) => Number.isFinite(value) && value > 0);

const parsedUserIds = computed(() => parseIds(userIdsInput.value));
const parsedTeacherIds = computed(() => parseIds(teacherIdsInput.value));

const summaryCards = computed(() => [
  {
    label: t("admin.profile.summary.selectedUsers.label"),
    value: parsedUserIds.value.length,
    hint: t("admin.profile.summary.selectedUsers.hint"),
    tone: "sand",
  },
  {
    label: t("admin.profile.summary.selectedTeachers.label"),
    value: parsedTeacherIds.value.length,
    hint: t("admin.profile.summary.selectedTeachers.hint"),
    tone: "ink",
  },
  {
    label: t("admin.profile.summary.mode.label"),
    value: refreshAll.value
      ? t("admin.profile.summary.mode.fullValue")
      : t("admin.profile.summary.mode.targetedValue"),
    hint: refreshAll.value
      ? t("admin.profile.summary.mode.fullHint")
      : t("admin.profile.summary.mode.targetedHint"),
    tone: "olive",
  },
  {
    label: t("admin.profile.summary.snapshot.label"),
    value: teacherProfile.value
      ? teacherProfile.value.totalClasses || 0
      : t("admin.profile.summary.snapshot.idleValue"),
    hint: teacherProfile.value
      ? t("admin.profile.summary.snapshot.readyHint")
      : t("admin.profile.summary.snapshot.idleHint"),
    tone: "rose",
  },
]);

const protocolNotes = computed(() => [
  t("admin.profile.protocol.notes.targets"),
  t("admin.profile.protocol.notes.flush"),
  t("admin.profile.protocol.notes.snapshot"),
]);

const teacherMetrics = computed(() => {
  if (!teacherProfile.value) {
    return [];
  }

  return [
    {
      label: t("admin.profile.lookup.metrics.totalClasses"),
      value: teacherProfile.value.totalClasses || 0,
    },
    {
      label: t("admin.profile.lookup.metrics.totalLearners"),
      value: teacherProfile.value.totalLearners || 0,
    },
    {
      label: t("admin.profile.lookup.metrics.activeClassrooms"),
      value: teacherProfile.value.activeClassrooms30d || 0,
    },
    {
      label: t("admin.profile.lookup.metrics.aiReviews"),
      value: teacherProfile.value.aiReviewSessions || 0,
    },
  ];
});

const profileNarratives = computed(() => {
  if (!teacherProfile.value) {
    return [];
  }

  return [
    {
      label: t("admin.profile.lookup.panels.style"),
      value:
        teacherProfile.value.teachingStyle ||
        t("admin.profile.lookup.fallbackEmpty"),
    },
    {
      label: t("admin.profile.lookup.panels.focus"),
      value:
        teacherProfile.value.focusTags ||
        t("admin.profile.lookup.fallbackEmpty"),
    },
    {
      label: t("admin.profile.lookup.panels.highlights"),
      value:
        teacherProfile.value.highlights ||
        t("admin.profile.lookup.fallbackEmpty"),
    },
  ];
});

const handleSchedule = async () => {
  if (
    !refreshAll.value &&
    parsedUserIds.value.length === 0 &&
    parsedTeacherIds.value.length === 0
  ) {
    notify.warning(t("admin.profile.messages.refreshTargetRequired"));
    return;
  }

  scheduling.value = true;
  try {
    const { data } = await http.post("/api/admin/profile/refresh/schedule", {
      userIds: parsedUserIds.value,
      teacherIds: parsedTeacherIds.value,
      refreshAll: refreshAll.value,
    });
    lastResult.value = data.data || null;
    notify.success(t("admin.profile.messages.scheduleSuccess"));
  } catch (error) {
    console.error("[AdminProfile] schedule failed", error);
    notify.error(
      error?.response?.data?.msg || t("admin.profile.messages.scheduleFailed"),
    );
  } finally {
    scheduling.value = false;
  }
};

const handleFlush = async () => {
  flushing.value = true;
  try {
    await http.post("/api/admin/profile/refresh/flush");
    notify.success(t("admin.profile.messages.flushSuccess"));
  } catch (error) {
    console.error("[AdminProfile] flush failed", error);
    notify.error(
      error?.response?.data?.msg || t("admin.profile.messages.flushFailed"),
    );
  } finally {
    flushing.value = false;
  }
};

const loadTeacherProfile = async () => {
  const normalizedTeacherId = Number.parseInt(
    String(teacherLookupId.value || "").trim(),
    10,
  );
  if (!Number.isFinite(normalizedTeacherId) || normalizedTeacherId <= 0) {
    notify.warning(t("admin.profile.messages.teacherRequired"));
    return;
  }

  teacherProfileLoading.value = true;
  try {
    const { data } = await http.get(
      `/api/profile/teacher/${normalizedTeacherId}`,
    );
    teacherProfile.value = data.data || null;
  } catch (error) {
    console.error("[AdminProfile] profile lookup failed", error);
    notify.error(
      error?.response?.data?.msg ||
        t("admin.profile.messages.profileLoadFailed"),
    );
  } finally {
    teacherProfileLoading.value = false;
  }
};
</script>

<style scoped>
.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.summary-card,
.panel-card {
  border-radius: var(--radius-md);
  border: 1px solid var(--admin-panel-border);
  background: var(--surface-1);
  box-shadow: var(--shadow-xs);
}

.summary-card {
  min-height: 82px;
  padding: 12px 16px;
}

.summary-label,
.field-label,
.section-kicker {
  display: inline-flex;
  font-family: var(--font-body);
  font-size: 0.75rem;
  font-weight: 600;
  line-height: 1.4;
  letter-spacing: 0;
  text-transform: none;
  color: rgba(var(--color-primary-rgb), 0.68);
}

.summary-value {
  display: block;
  margin-top: 6px;
  font-family: var(--font-heading);
  font-size: 1.18rem;
  color: var(--color-text);
}

.summary-hint,
.section-head p,
.switch-copy p,
.empty-callout p,
.narrative-card p {
  margin: 6px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.5;
  font-size: 0.8125rem;
}

.operations-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(320px, 0.9fr);
  gap: 16px;
}

.panel-card {
  padding: 20px;
}

.section-head,
.lookup-head,
.result-head {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: flex-start;
}

.section-head--stacked {
  align-items: stretch;
}

.section-head h2,
.lookup-head h2,
.result-head h3 {
  margin: 5px 0 0;
  font-family: var(--font-heading);
  letter-spacing: 0;
  color: var(--color-text);
  text-wrap: balance;
}

.section-head h2,
.lookup-head h2 {
  font-size: 1.12rem;
  font-weight: 600;
  line-height: 1.3;
}

.result-head h3 {
  font-size: 1rem;
  font-weight: 600;
  line-height: 1.35;
}

.section-chip {
  display: inline-flex;
  align-items: center;
  padding: 8px 12px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.08);
  color: var(--color-primary);
  font-size: 0.75rem;
  font-weight: 700;
  white-space: nowrap;
  flex-shrink: 0;
}

.field-stack {
  display: grid;
  gap: 12px;
  margin-top: 16px;
}

.field-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.field-block--compact {
  min-width: 220px;
}

.switch-card {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 16px;
  margin-top: 16px;
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.04);
  border: 1px solid rgba(var(--color-primary-rgb), 0.08);
}

.queue-actions {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 16px;
  min-width: 0;
}

.queue-actions :deep(.el-button) {
  flex: 1 1 min(100%, 176px);
  min-width: min(100%, 176px);
  height: auto;
  min-height: 44px;
  padding-block: 8px;
  line-height: 1.25;
  white-space: normal;
}

.queue-actions :deep(.el-button > span) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-width: 0;
  white-space: normal;
  overflow-wrap: anywhere;
}

.queue-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.protocol-list {
  list-style: none;
  padding: 0;
  margin: 16px 0 0;
  display: grid;
  gap: 8px;
}

.protocol-item {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  padding: 12px;
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.05);
  color: var(--color-text-primary);
}

.result-block {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid rgba(var(--color-primary-rgb), 0.1);
}

.result-grid,
.lookup-metrics,
.narrative-grid {
  display: grid;
  gap: 12px;
  margin-top: 12px;
}

.result-grid,
.lookup-metrics {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.narrative-grid {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.result-card,
.metric-card,
.narrative-card {
  padding: 12px;
  border-radius: var(--radius-base);
  background: var(--surface-2);
  border: 1px solid rgba(var(--color-primary-rgb), 0.08);
}

.result-label,
.metric-label {
  display: block;
  font-size: 0.75rem;
  color: var(--color-text-muted);
}

.result-value,
.metric-value {
  display: block;
  margin-top: 6px;
  font-family: var(--font-heading);
  font-size: 1.35rem;
  color: var(--color-text);
}

.result-value--small {
  font-size: 1.25rem;
  line-height: 1.35;
}

.lookup-panel {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.lookup-controls {
  display: flex;
  gap: 12px;
  align-items: flex-end;
  flex-wrap: wrap;
}

.empty-callout {
  display: flex;
  gap: 16px;
  align-items: flex-start;
  padding: 16px 20px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  border: 1px dashed rgba(var(--color-primary-rgb), 0.18);
  color: var(--color-text-primary);
}

.empty-callout strong {
  display: block;
  font-size: 0.9375rem;
  color: var(--color-text);
}

.empty-callout--soft {
  margin-top: 8px;
}

[data-theme="dark"] .summary-card,
[data-theme="dark"] .panel-card,
[data-theme="dark"] .switch-card,
[data-theme="dark"] .protocol-item,
[data-theme="dark"] .result-card,
[data-theme="dark"] .metric-card,
[data-theme="dark"] .narrative-card,
[data-theme="dark"] .empty-callout {
  background: var(--color-surface);
  border-color: var(--color-border-light);
}

[data-theme="dark"] .summary-label,
[data-theme="dark"] .field-label,
[data-theme="dark"] .section-kicker,
[data-theme="dark"] .summary-hint,
[data-theme="dark"] .section-head p,
[data-theme="dark"] .switch-copy p,
[data-theme="dark"] .empty-callout p,
[data-theme="dark"] .narrative-card p,
[data-theme="dark"] .result-label,
[data-theme="dark"] .metric-label {
  color: var(--color-text-secondary);
}

@media (max-width: 1200px) {
  .summary-grid,
  .result-grid,
  .lookup-metrics,
  .narrative-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .operations-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .summary-grid,
  .result-grid,
  .lookup-metrics,
  .narrative-grid {
    grid-template-columns: 1fr;
  }

  .panel-card {
    padding: 16px;
    border-radius: var(--radius-md);
  }

  .section-head,
  .lookup-head,
  .result-head,
  .switch-card,
  .lookup-controls {
    flex-direction: column;
    align-items: stretch;
  }

  .queue-actions :deep(.el-button) {
    width: 100%;
    min-width: 0;
    flex: 1 1 100%;
    white-space: normal;
  }
}
</style>
