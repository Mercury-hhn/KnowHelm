<template>
  <div class="teach-profile-page">
    <header class="page-header">
      <div>
        <h1>{{ t("teachProfilePage.hero.title") }}</h1>
        <p>{{ t("teachProfilePage.contract.snapshotHint") }}</p>
      </div>
      <button
        type="button"
        :disabled="refreshing || refreshUncertain || loading"
        @click="refreshProfile"
      >
        {{
          t(
            refreshing
              ? "teachProfilePage.actions.refreshing"
              : "teachProfilePage.actions.refresh",
          )
        }}
      </button>
    </header>
    <p v-if="loading" role="status">
      {{ t("teachProfilePage.states.loading") }}
    </p>
    <div v-else-if="profileError" class="error-state" role="alert">
      <p>{{ t("teachProfilePage.states.loadFailedDescription") }}</p>
      <button type="button" @click="loadProfile">
        {{ t("common.retry") }}
      </button>
    </div>
    <section
      v-else
      class="profile-content"
      :aria-label="t('teachProfilePage.sections.teachingStats')"
    >
      <div class="stats-grid">
        <article v-for="item in metrics" :key="item.key" class="stat-card">
          <span>{{ item.label }}</span
          ><strong>{{ item.value }}</strong>
        </article>
      </div>
      <p>
        {{ t("teachProfilePage.contract.updatedAt") }}:
        <time>{{ profile?.updatedAt || "—" }}</time>
      </p>
    </section>
    <div v-if="refreshUncertain" class="error-state" role="alert">
      <p>{{ t("teachProfilePage.contract.refreshUnknown") }}</p>
      <button type="button" @click="loadProfile">
        {{ t("common.refresh") }}
      </button>
    </div>
    <section class="alert-section">
      <h2>{{ t("teachProfilePage.sections.alertSettings") }}</h2>
      <p>{{ t("teachProfilePage.contract.thresholdHint") }}</p>
      <p v-if="alertsLoading" role="status">{{ t("common.loading") }}</p>
      <div v-else-if="alertsError" class="error-state" role="alert">
        <p>{{ t("teachProfilePage.contract.alertsUnavailable") }}</p>
        <button type="button" @click="reloadAlerts">
          {{ t("common.retry") }}
        </button>
      </div>
      <form v-else class="alert-form" @submit.prevent="saveAlertSettings">
        <label for="completion-threshold"
          >{{ t("teachProfilePage.contract.completionThreshold")
          }}<input
            id="completion-threshold"
            v-model.number="alertSettings.completionThreshold"
            type="number"
            min="0"
            max="100"
            step="0.1"
            required
            :disabled="savingAlerts || saveUncertain"
        /></label>
        <label for="risk-threshold"
          >{{ t("teachProfilePage.contract.riskThreshold")
          }}<input
            id="risk-threshold"
            v-model.number="alertSettings.riskThreshold"
            type="number"
            min="0"
            max="100"
            step="0.1"
            required
            :disabled="savingAlerts || saveUncertain"
        /></label>
        <div class="form-actions">
          <button
            type="submit"
            :disabled="
              savingAlerts ||
              saveUncertain ||
              !dirty ||
              !validSettings(alertSettings)
            "
          >
            {{
              t(
                savingAlerts
                  ? "teachProfilePage.actions.saving"
                  : "teachProfilePage.actions.save",
              )
            }}</button
          ><button
            type="button"
            :disabled="savingAlerts || alertsLoading"
            @click="reloadAlerts"
          >
            {{ t("common.refresh") }}
          </button>
        </div>
      </form>
      <p v-if="saveUncertain" class="error-state" role="alert">
        {{ t("teachProfilePage.contract.saveUnknown") }}
      </p>
      <p v-if="saveError" class="error-state" role="alert">
        {{ t("teachProfilePage.contract.saveFailed") }}
      </p>
      <p v-if="saved" role="status">
        {{ t("teachProfilePage.messages.alertsSaved") }}
      </p>
    </section>
  </div>
</template>

<script setup>
import {
  ref,
  reactive,
  computed,
  watch,
  onMounted,
  onBeforeUnmount,
} from "vue";
import { useI18n } from "vue-i18n";
import { onBeforeRouteLeave } from "vue-router";
import { ElMessageBox } from "element-plus";
import { useAuthStore } from "@/store/auth";
import http from "@/api/http";
const { t } = useI18n(),
  auth = useAuthStore();
const profile = ref(null),
  loading = ref(true),
  profileError = ref(false),
  refreshing = ref(false),
  refreshUncertain = ref(false);
const alertsLoading = ref(true),
  alertsError = ref(false),
  savingAlerts = ref(false),
  saveUncertain = ref(false),
  saveError = ref(false),
  saved = ref(false),
  baseline = ref(null);
const alertSettings = reactive({
  completionThreshold: null,
  riskThreshold: null,
});
let accountEpoch = 0,
  profileEpoch = 0,
  alertsEpoch = 0;
const authorized = () =>
  Boolean(
    auth.token &&
      auth.profile?.id &&
      ["TEACHER", "ADMIN"].includes(auth.profile.role),
  );
const validSettings = (value) =>
  value &&
  ["completionThreshold", "riskThreshold"].every(
    (key) =>
      typeof value[key] === "number" &&
      Number.isFinite(value[key]) &&
      value[key] >= 0 &&
      value[key] <= 100,
  );
const snapshot = (value) => ({
  completionThreshold: value.completionThreshold,
  riskThreshold: value.riskThreshold,
});
const same = (a, b) =>
  a &&
  b &&
  a.completionThreshold === b.completionThreshold &&
  a.riskThreshold === b.riskThreshold;
const dirty = computed(
  () => !!baseline.value && !same(alertSettings, baseline.value),
);
const count = (value) => (Number.isInteger(value) && value >= 0 ? value : "—");
const metrics = computed(() => [
  {
    key: "classes",
    label: t("teachProfilePage.stats.classes"),
    value: count(profile.value?.totalClasses),
  },
  {
    key: "learners",
    label: t("teachProfilePage.contract.learnerMemberships"),
    value: count(profile.value?.totalLearners),
  },
  {
    key: "active",
    label: t("teachProfilePage.contract.activeClasses"),
    value: count(profile.value?.activeClassrooms30d),
  },
  {
    key: "ai",
    label: t("teachProfilePage.contract.aiReviews"),
    value: count(profile.value?.aiReviewSessions),
  },
]);
const unwrap = (response) => {
  if (response.data?.code != null && response.data.code !== 0)
    throw new Error("Profile request rejected");
  return response.data?.data;
};
const unknown = (error) => {
  const status = Number(error?.response?.status),
    code = Number(error?.response?.data?.code);
  return (
    status >= 500 ||
    code >= 500 ||
    !((status >= 400 && status < 500) || (code >= 400 && code < 500))
  );
};
const loadProfile = async () => {
  if (!authorized()) return false;
  const account = accountEpoch,
    version = ++profileEpoch;
  loading.value = true;
  profileError.value = false;
  try {
    const value = unwrap(
      await http.get("/api/profile/teacher", { silentHttpError: true }),
    );
    if (account !== accountEpoch || version !== profileEpoch) return false;
    if (value != null && (typeof value !== "object" || Array.isArray(value)))
      throw new Error("Invalid profile");
    profile.value = value;
    refreshUncertain.value = false;
    return true;
  } catch {
    if (account === accountEpoch && version === profileEpoch) {
      profile.value = null;
      profileError.value = true;
    }
    return false;
  } finally {
    if (account === accountEpoch && version === profileEpoch)
      loading.value = false;
  }
};
const loadAlerts = async ({ preserveDraft = false } = {}) => {
  if (!authorized()) return false;
  const account = accountEpoch,
    version = ++alertsEpoch;
  alertsLoading.value = true;
  alertsError.value = false;
  try {
    const value = unwrap(
      await http.get("/api/profile/teacher/alerts", { silentHttpError: true }),
    );
    if (account !== accountEpoch || version !== alertsEpoch) return false;
    if (!validSettings(value)) throw new Error("Invalid thresholds");
    const current = snapshot(value);
    baseline.value = current;
    if (!preserveDraft) Object.assign(alertSettings, current);
    if (same(alertSettings, current)) {
      saveUncertain.value = false;
      saveError.value = false;
    }
    return true;
  } catch {
    if (account === accountEpoch && version === alertsEpoch)
      alertsError.value = true;
    return false;
  } finally {
    if (account === accountEpoch && version === alertsEpoch)
      alertsLoading.value = false;
  }
};
const reloadAlerts = async () => {
  const account = accountEpoch;
  if (savingAlerts.value) return;
  if (dirty.value && !saveUncertain.value) {
    try {
      await ElMessageBox.confirm(t("teachProfilePage.contract.discard"));
    } catch {
      return;
    }
  }
  if (account !== accountEpoch) return;
  return loadAlerts({ preserveDraft: saveUncertain.value });
};
const refreshProfile = async () => {
  if (!authorized() || refreshing.value || refreshUncertain.value) return;
  const account = accountEpoch;
  refreshing.value = true;
  ++profileEpoch;
  try {
    unwrap(await http.post("/api/profile/teacher/refresh"));
    if (account !== accountEpoch) return;
    await loadProfile();
  } catch (error) {
    if (account !== accountEpoch) return;
    refreshUncertain.value = unknown(error);
    profileError.value = !refreshUncertain.value;
  } finally {
    if (account === accountEpoch) refreshing.value = false;
  }
};
const saveAlertSettings = async () => {
  if (
    !authorized() ||
    savingAlerts.value ||
    saveUncertain.value ||
    !dirty.value ||
    !validSettings(alertSettings)
  )
    return;
  const account = accountEpoch,
    payload = snapshot(alertSettings);
  savingAlerts.value = true;
  saveError.value = false;
  saved.value = false;
  ++alertsEpoch;
  try {
    const response = unwrap(
      await http.post("/api/profile/teacher/alerts", payload),
    );
    if (account !== accountEpoch) return;
    if (!validSettings(response) || !same(response, payload))
      throw new Error("Unconfirmed threshold save");
    const read = await loadAlerts({ preserveDraft: true });
    if (account !== accountEpoch) return;
    if (!read || !same(baseline.value, payload))
      throw new Error("Unconfirmed threshold readback");
    saved.value = true;
  } catch (error) {
    if (account !== accountEpoch) return;
    saveError.value = true;
    saveUncertain.value = unknown(error);
    if (saveUncertain.value) await loadAlerts({ preserveDraft: true });
  } finally {
    if (account === accountEpoch) savingAlerts.value = false;
  }
};
const reset = () => {
  ++accountEpoch;
  ++profileEpoch;
  ++alertsEpoch;
  profile.value = null;
  baseline.value = null;
  Object.assign(alertSettings, {
    completionThreshold: null,
    riskThreshold: null,
  });
  loading.value = alertsLoading.value = false;
  profileError.value = alertsError.value = !authorized();
  refreshing.value =
    savingAlerts.value =
    refreshUncertain.value =
    saveUncertain.value =
    saveError.value =
    saved.value =
      false;
  if (authorized()) {
    void loadProfile();
    void loadAlerts();
  }
};
watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => Boolean(auth.token),
  ],
  reset,
  { flush: "sync" },
);
watch(alertSettings, () => {
  saved.value = false;
});
const protect = (event) => {
  if (!dirty.value && !saveUncertain.value) return;
  event.preventDefault();
  event.returnValue = "";
};
onBeforeRouteLeave(async () => {
  if (!dirty.value && !saveUncertain.value) return true;
  const account = accountEpoch;
  try {
    await ElMessageBox.confirm(t("teachProfilePage.contract.discard"));
    return account === accountEpoch;
  } catch {
    return false;
  }
});
onMounted(() => {
  window.addEventListener("beforeunload", protect);
  reset();
});
onBeforeUnmount(() => {
  ++accountEpoch;
  ++profileEpoch;
  ++alertsEpoch;
  window.removeEventListener("beforeunload", protect);
});
</script>

<style scoped>
.teach-profile-page {
  display: grid;
  gap: 1.25rem;
  color: var(--text-primary);
  font-size: 1rem;
  max-width: 75rem;
  margin: 0 auto;
}
.page-header,
.profile-content,
.alert-section,
.error-state {
  padding: 1.5rem;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-lg);
  background: var(--surface-1);
  min-width: 0;
}
.page-header {
  display: flex;
  align-items: start;
  justify-content: space-between;
  gap: 1rem;
}
h1,
h2,
p {
  margin: 0 0 0.75rem;
}
h1 {
  font-size: 1.75rem;
}
h2 {
  font-size: 1.25rem;
}
p,
label {
  line-height: 1.6;
}
p,
.stat-card span {
  color: var(--text-secondary);
}
time {
  overflow-wrap: anywhere;
}
.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 1rem;
  margin-bottom: 1rem;
}
.stat-card {
  display: grid;
  gap: 0.75rem;
  padding: 1rem;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-base);
  min-width: 0;
}
.stat-card strong {
  font-size: 1.75rem;
}
.alert-form {
  display: grid;
  gap: 1rem;
  max-width: 40rem;
}
.alert-form label {
  display: grid;
  gap: 0.5rem;
}
.alert-form input {
  font: inherit;
  color: var(--text-primary);
  background: var(--surface-1);
  border: 1px solid var(--border-medium);
  border-radius: var(--radius-base);
  min-height: 44px;
  padding: 0.5rem;
  width: 100%;
  box-sizing: border-box;
}
button {
  font: inherit;
  min-height: 44px;
  padding: 0.5rem 1rem;
  cursor: pointer;
  background: #195d92;
  color: #fff;
  border: 1px solid #195d92;
  border-radius: var(--radius-base);
  white-space: normal;
}
button:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
button:focus-visible,
input:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: 3px;
}
.form-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
}
.error-state {
  border-color: var(--border-strong);
}
@media (max-width: 48rem) {
  .page-header {
    flex-direction: column;
  }
  .stats-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 25rem) {
  .stats-grid {
    grid-template-columns: 1fr;
  }
  .page-header,
  .profile-content,
  .alert-section {
    padding: 1rem;
  }
}
@media (prefers-reduced-motion: reduce) {
  * {
    transition: none;
    animation: none;
  }
}
</style>
