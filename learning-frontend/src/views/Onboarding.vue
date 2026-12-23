<template>
  <AuthSplitLayout
    :kicker="t('onboarding.badge')"
    :headline="t('onboarding.title')"
    :lead="t('onboarding.subtitle')"
    :notes="asideNotes"
  >
    <div class="selection-card">
      <header class="selection-header">
        <p class="selection-kicker">{{ t("onboarding.badge") }}</p>
        <h2>{{ t("onboarding.selectRole") }}</h2>
        <p>{{ t("onboarding.workspaceDescription") }}</p>
      </header>

      <div class="role-list">
        <button
          v-for="role in roles"
          :key="role.value"
          type="button"
          class="role-card"
          :class="{ selected: selectedRole === role.value }"
          :aria-pressed="selectedRole === role.value"
          :disabled="loading"
          @click="selectedRole = role.value"
        >
          <span class="role-card__media" :class="`role-card__media--${role.value.toLowerCase()}`">
            <component :is="role.icon" :size="20" aria-hidden="true" />
          </span>

          <span class="role-card__copy">
            <span class="role-card__title-row">
              <strong>{{ role.label }}</strong>
              <span class="role-card__meta">{{ role.meta }}</span>
            </span>
            <span class="role-card__desc">{{ role.description }}</span>
          </span>

          <span class="role-card__check" aria-hidden="true">
            <Check :size="16" />
          </span>
        </button>
      </div>

      <div v-if="selectedRole === 'TEACHER'" class="invite-code-box">
        <label for="teacher-invite-code" class="invite-code-label">
          {{ t("onboarding.inviteCodeLabel") }}
        </label>
        <el-input
          id="teacher-invite-code"
          v-model="teacherInviteCode"
          maxlength="64"
          :disabled="loading"
          :placeholder="t('onboarding.inviteCodePlaceholder')"
        />
        <p class="invite-code-hint">
          {{ t("onboarding.inviteCodeHint") }}
        </p>
      </div>

      <el-button
        native-type="button"
        type="primary"
        class="selection-submit"
        :loading="loading"
        :disabled="
          !selectedRole ||
          loading ||
          (selectedRole === 'TEACHER' && !teacherInviteCode.trim())
        "
        @click="submitRole"
      >
        <span v-if="loading">{{ t("onboarding.submitting") }}</span>
        <span v-else>{{ t("onboarding.submit") }}</span>
      </el-button>

      <button
        type="button"
        class="selection-logout"
        :disabled="loading"
        @click="handleLogout"
      >
        {{ t("onboarding.switchAccount") }}
      </button>
    </div>
  </AuthSplitLayout>
</template>

<script setup>
import { computed, onUnmounted, ref } from "vue";
import { ElButton, ElInput } from "element-plus";
import { useI18n } from "vue-i18n";
import { onBeforeRouteLeave, useRouter } from "vue-router";
import { BookOpenText, BriefcaseBusiness, Check } from "lucide-vue-next";
import AuthSplitLayout from "../components/auth/AuthSplitLayout.vue";
import { resolveRoleHomePath } from "../utils/roleHome";
import { useAuthStore } from "../store/auth";
import http from "../api/http";
import notify from "../utils/notify";

const router = useRouter();
const auth = useAuthStore();
const { t, tm } = useI18n();

const selectedRole = ref("");
const teacherInviteCode = ref("");
const loading = ref(false);
const guidanceItems = computed(() => tm("onboarding.guidanceItems") || []);

const asideNotes = computed(() => [
  {
    label: t("onboarding.workspaceLabel"),
    detail: t("onboarding.workspaceTitle"),
  },
  ...guidanceItems.value.map((detail, index) => ({
    label: `${t("onboarding.guidanceTitle")} · ${index + 1}`,
    detail,
  })),
]);

const roles = computed(() => [
  {
    value: "STUDENT",
    label: t("onboarding.roles.student.label"),
    description: t("onboarding.roles.student.description"),
    meta: t("onboarding.roles.student.meta"),
    icon: BookOpenText,
  },
  {
    value: "TEACHER",
    label: t("onboarding.roles.teacher.label"),
    description: t("onboarding.roles.teacher.description"),
    meta: t("onboarding.roles.teacher.meta"),
    icon: BriefcaseBusiness,
  },
]);

let active = true;
const controller = new window.AbortController();
const leave = () => {
  active = false;
  controller.abort();
};
onBeforeRouteLeave(leave);
onUnmounted(leave);

const submitRole = async () => {
  if (loading.value || !auth.rolePending) return;
  if (!selectedRole.value) {
    notify.warning(t("onboarding.selectRole"));
    return;
  }

  if (selectedRole.value === "TEACHER" && !teacherInviteCode.value.trim()) {
    notify.warning(t("onboarding.inviteCodeRequired"));
    return;
  }

  loading.value = true;
  const accountRevision = auth.accountRevision;
  try {
    const role = selectedRole.value;
    const payload =
      role === "TEACHER"
        ? { role, inviteCode: teacherInviteCode.value.trim() }
        : { role };
    const res = await http.post("/auth/role", payload, {
      signal: controller.signal,
      silentHttpError: true,
    });
    if (!active || auth.accountRevision !== accountRevision) return;
    if (res.data && res.data.data) {
      auth.applySession(res.data.data, { preserveAccount: true });
    }
    await auth.fetchProfile();
    if (!active || auth.accountRevision !== accountRevision) return;
    notify.success(t("onboarding.roleSetSuccess"));
    router.push(resolveRoleHomePath(auth));
  } catch (error) {
    if (active && auth.accountRevision === accountRevision)
      notify.error(error?.response?.data?.msg || t("common.errors.serverBusy"));
  } finally {
    loading.value = false;
  }
};

const handleLogout = async () => {
  await auth.logout();
  router.replace("/login");
};
</script>

<style scoped>
.selection-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.selection-header {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.selection-kicker {
  margin: 0;
  font-size: var(--font-size-2xs);
  font-weight: 600;
  color: var(--text-tertiary);
}

.selection-header h2 {
  margin: 0;
  font-family: var(--font-serif);
  font-size: 1.35rem;
  font-weight: 600;
  color: var(--text-primary);
}

.selection-header p {
  margin: 0;
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
  line-height: 1.5;
}

.role-list {
  display: grid;
  gap: 10px;
}

.role-card {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-default);
  background: var(--surface-base);
  color: var(--text-primary);
  text-align: left;
  overflow-wrap: anywhere;
  cursor: pointer;
  transition:
    border-color var(--transition-fast),
    background-color var(--transition-fast);
}

.role-card:hover {
  border-color: var(--border-strong);
  background: var(--surface-2);
}

.role-card.selected {
  border-color: var(--color-primary);
  background: var(--color-primary-soft);
}

.role-card__media {
  width: 40px;
  height: 40px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  color: var(--color-primary);
  display: grid;
  place-items: center;
}

.role-card__media--teacher {
  color: var(--color-seal);
}

.role-card__copy {
  display: grid;
  gap: 4px;
  min-width: 0;
}

.role-card__title-row {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
}

.role-card__title-row strong {
  font-size: var(--font-size-sm);
  font-weight: 600;
  color: var(--text-primary);
}

.role-card__meta {
  font-size: 0.75rem;
  color: var(--text-tertiary);
}

.role-card__desc {
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
  line-height: 1.45;
}

.role-card__check {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  border: 1px solid var(--border-default);
  display: grid;
  place-items: center;
  color: transparent;
}

.role-card.selected .role-card__check {
  background: var(--color-primary);
  border-color: var(--color-primary);
  color: #ffffff;
}

.invite-code-box {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 12px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  border: 1px solid var(--border-default);
}

.invite-code-label {
  font-size: var(--font-size-xs);
  font-weight: 600;
  color: var(--text-primary);
}

.invite-code-hint {
  margin: 0;
  font-size: 0.75rem;
  color: var(--text-tertiary);
}

.selection-submit {
  width: 100%;
  min-height: 56px;
  height: auto;
  padding: 12px 18px;
  line-height: 1.35;
  font-weight: 600;
  white-space: normal;
}

.selection-logout {
  min-height: 40px;
  border: none;
  background: transparent;
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  cursor: pointer;
}

.selection-logout:hover {
  color: var(--text-primary);
  text-decoration: underline;
}

@media (max-width: 520px) {
  .role-card {
    grid-template-columns: 1fr;
  }

  .role-card__meta {
    height: auto;
  }
}

@media (prefers-reduced-motion: reduce) {
  .role-card {
    transition: none;
  }
}
</style>
