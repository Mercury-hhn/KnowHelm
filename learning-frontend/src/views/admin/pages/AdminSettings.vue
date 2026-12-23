<template>
  <AdminPageShell
    :kicker="t('admin.settingsPage.hero.kicker')"
    :title="t('admin.settingsPage.hero.title')"
    compact
  >
    <div class="admin-settings-page" :aria-busy="loading || saving">
      <AdminReadinessCard />
      <div v-if="loadFailed" class="settings-error" role="alert">
        <span>{{ t("admin.settingsPage.messages.loadFailed") }}</span>
        <el-button :icon="RefreshCw" @click="loadSettings">
          {{ t("common.retry") }}
        </el-button>
      </div>
      <div v-if="saveFailed" class="settings-error" role="alert">
        {{ t("admin.settingsPage.messages.saveFailed") }}
      </div>
      <div class="settings-section">
        <h3>{{ t("admin.settingsPage.sections.basic") }}</h3>
        <div class="setting-card">
          <el-form class="settings-form" label-position="top">
            <el-form-item
              :label="t('admin.settingsPage.fields.platformName')"
              for="settings-platform-name"
            >
              <el-input
                id="settings-platform-name"
                v-model="settings.platformName"
                :disabled="editingDisabled"
                :placeholder="t('admin.settingsPage.placeholders.platformName')"
              />
            </el-form-item>
            <el-form-item
              :label="t('admin.settingsPage.fields.description')"
              for="settings-description"
            >
              <el-input
                id="settings-description"
                v-model="settings.description"
                :disabled="editingDisabled"
                :placeholder="t('admin.settingsPage.fields.description')"
                type="textarea"
                :rows="3"
              />
            </el-form-item>
            <el-form-item
              :label="t('admin.settingsPage.fields.contactEmail')"
              for="settings-contact-email"
            >
              <el-input
                id="settings-contact-email"
                v-model="settings.contactEmail"
                :disabled="editingDisabled"
                :placeholder="t('admin.settingsPage.fields.contactEmail')"
                type="email"
              />
            </el-form-item>
            <el-form-item
              :label="t('admin.settingsPage.fields.teacherInviteCode')"
              for="settings-teacher-invite-code"
            >
              <el-input
                id="settings-teacher-invite-code"
                v-model="settings.teacherInviteCode"
                :disabled="editingDisabled"
                maxlength="64"
                :placeholder="
                  t('admin.settingsPage.placeholders.teacherInviteCode')
                "
              />
            </el-form-item>
          </el-form>
        </div>
      </div>

      <div class="settings-section">
        <h3>{{ t("admin.settingsPage.sections.featureSwitches") }}</h3>
        <div class="setting-card">
          <div class="switch-item">
            <label
              id="settings-registration-label"
              for="settings-registration"
              >{{ t("admin.settingsPage.toggles.allowRegistration") }}</label
            >
            <el-switch
              id="settings-registration"
              v-model="settings.allowRegistration"
              :disabled="editingDisabled"
              aria-labelledby="settings-registration-label"
            />
          </div>
          <div class="switch-item">
            <label id="settings-ai-label" for="settings-ai">{{
              t("admin.settingsPage.toggles.enableAI")
            }}</label>
            <el-switch
              id="settings-ai"
              v-model="settings.enableAI"
              :disabled="editingDisabled"
              aria-labelledby="settings-ai-label"
            />
          </div>
          <div class="switch-item">
            <label id="settings-maintenance-label" for="settings-maintenance">{{
              t("admin.settingsPage.toggles.maintenanceMode")
            }}</label>
            <el-switch
              id="settings-maintenance"
              v-model="settings.maintenanceMode"
              :disabled="editingDisabled"
              aria-labelledby="settings-maintenance-label"
            />
          </div>
        </div>
      </div>

      <div class="settings-actions">
        <el-button
          type="primary"
          :icon="Save"
          :loading="saving"
          :disabled="editingDisabled || !hasChanges"
          @click="saveSettings"
          >{{ t("admin.settingsPage.actions.save") }}</el-button
        >
      </div>
    </div>
  </AdminPageShell>
</template>

<script setup>
import { computed, ref, reactive, onMounted, onBeforeUnmount } from "vue";
import { useI18n } from "vue-i18n";
import { RefreshCw, Save } from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import AdminReadinessCard from "../components/AdminReadinessCard.vue";
import http from "../../../api/http";
import notify, { confirmAction } from "../../../utils/notify";

const { t } = useI18n();
const saving = ref(false);
const loading = ref(false);
const loadFailed = ref(false);
const saveFailed = ref(false);
const baseline = ref(null);
let disposed = false;
const settings = reactive({
  platformName: "",
  description: "",
  contactEmail: "",
  allowRegistration: true,
  enableAI: true,
  maintenanceMode: false,
  teacherInviteCode: "",
});

const settingKeys = Object.keys(settings);
const requiredSettingKeys = settingKeys.filter(
  (key) => key !== "teacherInviteCode",
);
const editingDisabled = computed(
  () => loading.value || saving.value || !baseline.value,
);
const changes = computed(() =>
  Object.fromEntries(
    settingKeys
      .filter((key) => baseline.value && settings[key] !== baseline.value[key])
      .map((key) => [key, settings[key]]),
  ),
);
const hasChanges = computed(() => Object.keys(changes.value).length > 0);

const applySettings = (value) => {
  if (
    !value ||
    !requiredSettingKeys.every(
      (key) => typeof value[key] === typeof settings[key],
    )
  ) {
    throw new Error("Invalid admin settings response");
  }
  const snapshot = Object.fromEntries(
    settingKeys.map((key) => [
      key,
      key === "teacherInviteCode" && typeof value[key] !== "string"
        ? ""
        : value[key],
    ]),
  );
  Object.assign(settings, snapshot);
  baseline.value = snapshot;
};

const loadSettings = async () => {
  if (disposed || loading.value || saving.value) return;
  loading.value = true;
  loadFailed.value = false;
  try {
    const { data } = await http.get("/api/admin/settings", {
      silentHttpError: true,
    });
    if (!disposed) applySettings(data?.data);
  } catch {
    if (!disposed) loadFailed.value = true;
  } finally {
    if (!disposed) loading.value = false;
  }
};

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const saveSettings = async () => {
  if (disposed || editingDisabled.value || !hasChanges.value) return;
  const patch = { ...changes.value };
  if (
    Object.prototype.hasOwnProperty.call(patch, "platformName") &&
    !String(patch.platformName || "").trim()
  ) {
    notify.warning(t("admin.settingsPage.validation.platformNameRequired"));
    return;
  }
  if (
    Object.prototype.hasOwnProperty.call(patch, "contactEmail") &&
    String(patch.contactEmail || "").trim() &&
    !EMAIL_PATTERN.test(String(patch.contactEmail).trim())
  ) {
    notify.warning(t("admin.settingsPage.validation.contactEmailInvalid"));
    return;
  }
  if (
    patch.maintenanceMode === true &&
    baseline.value?.maintenanceMode !== true
  ) {
    const confirmed = await confirmAction(
      t("admin.settingsPage.maintenanceConfirm.message"),
      {
        title: t("admin.settingsPage.maintenanceConfirm.title"),
        confirmButtonText: t("admin.settingsPage.maintenanceConfirm.confirm"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
      },
    );
    if (!confirmed || disposed) return;
  }
  saving.value = true;
  saveFailed.value = false;
  try {
    const { data } = await http.put("/api/admin/settings", patch, {
      silentHttpError: true,
    });
    if (disposed) return;
    applySettings(data?.data);
    notify.success(t("admin.settingsPage.messages.saved"));
  } catch {
    if (!disposed) saveFailed.value = true;
  } finally {
    if (!disposed) saving.value = false;
  }
};

onMounted(loadSettings);
onBeforeUnmount(() => {
  disposed = true;
});
</script>

<style scoped>
.admin-settings-page {
  display: flex;
  flex-direction: column;
  gap: 24px;
  max-width: 920px;
}

.settings-section h3 {
  font-size: 18px;
  font-weight: 600;
  margin: 0 0 16px;
  color: var(--color-text-primary);
}

.setting-card {
  padding: 0;
  border-bottom: 1px solid var(--color-border);
}

.settings-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 12px 0;
  color: #b42318;
  border-bottom: 1px solid currentColor;
  overflow-wrap: anywhere;
}

.settings-actions :deep(.el-button),
.settings-error :deep(.el-button),
.setting-card :deep(.el-input__wrapper),
.setting-card :deep(.el-switch) {
  min-height: 44px;
}

.setting-card :deep(.el-switch) {
  min-width: 44px;
  flex-shrink: 0;
}

.switch-item label {
  min-width: 0;
  overflow-wrap: anywhere;
  line-height: 1.6;
}

.settings-form {
  width: 100%;
}

.setting-card :deep(.el-form-item) {
  width: 100%;
  margin-bottom: 18px;
}

.setting-card :deep(.el-form-item__content) {
  width: 100%;
}

.setting-card :deep(.el-form-item__label) {
  color: var(--color-text-secondary);
}

.setting-card :deep(.el-input),
.setting-card :deep(.el-select),
.setting-card :deep(.el-input-number),
.setting-card :deep(.el-textarea) {
  width: 100%;
}

.setting-card :deep(.el-textarea__inner) {
  width: 100%;
  min-height: 120px;
}

.switch-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding: 16px 0;
  border-bottom: 1px solid rgba(var(--color-primary-rgb), 0.12);
}

.switch-item:last-child {
  border-bottom: none;
}

.settings-actions {
  display: flex;
  justify-content: flex-end;
}

[data-theme="dark"] .settings-error {
  color: #ffb4ab;
}

/* Mobile Responsive */
@media (max-width: 768px) {
  .admin-settings-page {
    max-width: 100%;
    padding: 0;
  }
  .settings-section h3 {
    font-size: 16px;
  }
  .switch-item {
    padding: 12px 0;
  }
  .settings-actions {
    text-align: center;
  }
}
</style>
