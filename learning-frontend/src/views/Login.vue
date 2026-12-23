<template>
  <AuthSplitLayout
    :kicker="t('loginPage.hero.kicker')"
    :headline="t('loginPage.hero.title')"
    :lead="t('loginPage.hero.subtitle')"
    :notes="asideNotes"
    typewriter
  >
    <div class="auth-panel-inner">
      <header class="auth-header">
        <h2 class="auth-title">{{ t("loginPage.form.title") }}</h2>
        <p class="auth-subtitle">{{ t("loginPage.form.subtitle") }}</p>
      </header>

      <div
        class="login-switcher"
        role="tablist"
        :aria-label="t('loginPage.form.title')"
      >
        <button
          type="button"
          role="tab"
          class="switcher-item switcher-item--recommended"
          :class="{ active: activeTab === 'password' }"
          :aria-selected="activeTab === 'password'"
          :aria-pressed="activeTab === 'password'"
          @click="activeTab = 'password'"
        >
          <User :size="16" aria-hidden="true" />
          <span class="switcher-label">{{ t("loginPage.form.tabs.password") }}</span>
        </button>
        <button
          type="button"
          role="tab"
          class="switcher-item"
          :class="{ active: activeTab === 'phone' }"
          :aria-selected="activeTab === 'phone'"
          :aria-pressed="activeTab === 'phone'"
          @click="activeTab = 'phone'"
        >
          <Smartphone :size="16" aria-hidden="true" />
          <span class="switcher-label">{{ t("loginPage.form.tabs.phone") }}</span>
        </button>
        <button
          type="button"
          role="tab"
          class="switcher-item"
          :class="{ active: activeTab === 'email' }"
          :aria-selected="activeTab === 'email'"
          :aria-pressed="activeTab === 'email'"
          @click="activeTab = 'email'"
        >
          <Mail :size="16" aria-hidden="true" />
          <span class="switcher-label">{{ t("loginPage.form.tabs.email") }}</span>
        </button>
      </div>

      <p v-if="formError" id="login-error" role="alert" class="auth-error">
        {{ formError }}
      </p>

      <form
        v-if="activeTab === 'password'"
        key="password"
        class="login-form-content"
        novalidate
        @submit.prevent="handlePasswordLogin"
        @keydown.ctrl.enter.prevent="handlePasswordLogin"
        @keydown.meta.enter.prevent="handlePasswordLogin"
      >
        <div class="input-group">
          <div class="input-field">
            <label for="login-account">{{ t("loginPage.form.labels.account") }}</label>
            <el-input
              id="login-account"
              v-model="passwordForm.account"
              :aria-invalid="Boolean(formError)"
              :aria-describedby="formError ? 'login-error' : undefined"
              :placeholder="t('loginPage.form.placeholders.account')"
              class="login-input"
              name="account"
              autocomplete="username"
            >
              <template #prefix>
                <User :size="16" aria-hidden="true" />
              </template>
            </el-input>
          </div>

          <div class="input-field">
            <label for="login-password">{{ t("loginPage.form.labels.password") }}</label>
            <el-input
              id="login-password"
              v-model="passwordForm.password"
              :aria-invalid="Boolean(formError)"
              :aria-describedby="formError ? 'login-error' : undefined"
              type="password"
              show-password
              :placeholder="t('loginPage.form.placeholders.password')"
              class="login-input login-password"
              name="password"
              autocomplete="current-password"
            >
              <template #prefix>
                <Lock :size="16" aria-hidden="true" />
              </template>
            </el-input>
          </div>
        </div>

        <el-button
          native-type="submit"
          type="primary"
          class="submit-btn"
          :loading="loading"
        >
          {{ t("loginPage.form.actions.login") }}
        </el-button>

        <div class="forgot-link-row">
          <router-link to="/forgot-password" class="forgot-link">
            {{ t("loginPage.form.actions.forgotPassword") }}
          </router-link>
        </div>
      </form>

      <form
        v-else
        :key="activeTab"
        class="login-form-content"
        novalidate
        @submit.prevent="handleOtpLogin"
        @keydown.ctrl.enter.prevent="handleOtpLogin"
        @keydown.meta.enter.prevent="handleOtpLogin"
      >
        <div class="input-group">
          <div class="input-field">
            <label :for="otpReceiverId">{{ t(otpReceiverLabelKey) }}</label>
            <el-input
              :id="otpReceiverId"
              v-model="otpForm.receiver"
              :aria-invalid="Boolean(formError)"
              :aria-describedby="formError ? 'login-error' : undefined"
              :placeholder="t(otpReceiverPlaceholderKey)"
              class="login-input"
              :name="otpReceiverName"
              :type="otpReceiverType"
              :inputmode="otpReceiverInputMode"
              :autocomplete="otpReceiverAutocomplete"
            >
              <template #prefix>
                <component :is="otpReceiverIcon" :size="16" aria-hidden="true" />
              </template>
            </el-input>
          </div>

          <div class="input-field">
            <label :for="otpCodeId">{{ t("loginPage.form.labels.code") }}</label>
            <div class="input-with-action">
              <el-input
                :id="otpCodeId"
                v-model="otpForm.code"
                :aria-invalid="Boolean(formError)"
                :aria-describedby="formError ? 'login-error' : undefined"
                :placeholder="t('loginPage.form.placeholders.code')"
                class="login-input"
                :name="otpCodeName"
                inputmode="numeric"
                autocomplete="one-time-code"
              >
                <template #prefix>
                  <KeyRound :size="16" aria-hidden="true" />
                </template>
              </el-input>
              <el-button
                native-type="button"
                class="otp-btn-inner tabular-nums"
                :disabled="currentCooldown > 0 || sending"
                @click="sendOtp"
              >
                {{
                  currentCooldown > 0
                    ? `${currentCooldown}s`
                    : t("loginPage.form.actions.sendCode")
                }}
              </el-button>
            </div>
          </div>
        </div>

        <el-button
          native-type="submit"
          type="primary"
          class="submit-btn"
          :loading="loading"
        >
          {{ t("loginPage.form.actions.otp") }}
        </el-button>
      </form>
    </div>
  </AuthSplitLayout>
</template>

<script setup>
import { computed, nextTick, onUnmounted, reactive, ref, watch } from "vue";
import { ElButton, ElInput } from "element-plus";
import { onBeforeRouteLeave, useRoute, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { KeyRound, Lock, Mail, Smartphone, User } from "lucide-vue-next";
import AuthSplitLayout from "../components/auth/AuthSplitLayout.vue";
import { useAuthStore } from "../store/auth";
import { requestAuth } from "../api/authApi";
import notify from "../utils/notify";
import { resolveSafeReturnTo } from "../utils/safeReturnTo";
import { resolveRoleHomePath } from "../utils/roleHome";

const router = useRouter();
const route = useRoute();
const auth = useAuthStore();
const { t } = useI18n();

const asideNotes = computed(() => [
  {
    label: t("loginPage.hero.noticeKicker"),
    detail: t("loginPage.hero.noticeText"),
  },
  {
    label: t("loginPage.hero.roleKicker"),
    detail: t("loginPage.hero.roleDescription"),
  },
]);

const loading = ref(false);
const activeTab = ref("password");
const cooldowns = reactive({ email: 0, phone: 0 });
const timers = { email: null, phone: null };
const loginToastOptions = { customClass: "premium-message--login" };

const passwordForm = reactive({ account: "", password: "" });
const emailForm = reactive({ receiver: "", code: "" });
const phoneForm = reactive({ receiver: "", code: "" });

const otpTabKey = computed(() =>
  activeTab.value === "phone" ? "phone" : "email",
);
const otpChannel = computed(() =>
  activeTab.value === "phone" ? "sms" : "email",
);
const otpForm = computed(() =>
  activeTab.value === "phone" ? phoneForm : emailForm,
);
const currentCooldown = computed(() => cooldowns[otpTabKey.value]);
const otpReceiverIcon = computed(() =>
  activeTab.value === "phone" ? Smartphone : Mail,
);
const otpReceiverId = computed(() =>
  activeTab.value === "phone" ? "login-phone" : "login-email",
);
const otpReceiverName = computed(() =>
  activeTab.value === "phone" ? "phone" : "email",
);
const otpReceiverType = computed(() =>
  activeTab.value === "phone" ? "tel" : "email",
);
const otpReceiverInputMode = computed(() =>
  activeTab.value === "phone" ? "tel" : "email",
);
const otpReceiverAutocomplete = computed(() =>
  activeTab.value === "phone" ? "tel" : "email",
);
const otpReceiverLabelKey = computed(
  () => `loginPage.form.labels.${otpTabKey.value}`,
);
const otpReceiverPlaceholderKey = computed(
  () => `loginPage.form.placeholders.${otpTabKey.value}`,
);
const otpCodeId = computed(() =>
  activeTab.value === "phone" ? "login-phone-code" : "login-email-code",
);
const otpCodeName = computed(() =>
  activeTab.value === "phone" ? "smsCode" : "emailCode",
);

const startCooldown = (kind) => {
  cooldowns[kind] = 60;
  if (timers[kind]) clearInterval(timers[kind]);
  timers[kind] = setInterval(() => {
    cooldowns[kind]--;
    if (cooldowns[kind] <= 0) {
      clearInterval(timers[kind]);
      timers[kind] = null;
    }
  }, 1000);
};

const sending = ref(false);
const formError = ref("");
let requestVersion = 0;
let controller = new window.AbortController();
let alive = true;

const invalidate = () => {
  requestVersion++;
  controller.abort();
  controller = new window.AbortController();
  loading.value = false;
  sending.value = false;
  formError.value = "";
};

watch(activeTab, invalidate, { flush: "sync" });
onBeforeRouteLeave(invalidate);

const requestOptions = () => ({
  signal: controller.signal,
  silentHttpError: true,
});
const isCurrent = (version) => alive && version === requestVersion;

const showError = async (message, id) => {
  formError.value = message;
  await nextTick();
  if (id) document.getElementById(id)?.focus();
};

const errorMessage = (error, fallback) =>
  error?.response?.data?.msg || error?.response?.data?.message || t(fallback);

const sendOtp = async () => {
  if (sending.value || currentCooldown.value > 0) return;
  const kind = otpTabKey.value;
  const receiver = otpForm.value.receiver.trim();
  if (!receiver)
    return showError(
      t("loginPage.messages.receiverRequired"),
      otpReceiverId.value,
    );
  const version = requestVersion;
  sending.value = true;
  formError.value = "";
  try {
    await requestAuth(
      "/api/auth/otp/send",
      { channel: kind === "phone" ? "sms" : "email", receiver },
      requestOptions(),
    );
    if (!isCurrent(version) || otpForm.value.receiver.trim() !== receiver)
      return;
    notify.success(t("loginPage.messages.otpSent"), loginToastOptions);
    startCooldown(kind);
  } catch (error) {
    if (isCurrent(version))
      showError(errorMessage(error, "loginPage.messages.sendFailed"));
  } finally {
    if (isCurrent(version)) sending.value = false;
  }
};

const handleSuccess = async (payload, version, previousAccountRevision) => {
  if (!isCurrent(version) || auth.accountRevision !== previousAccountRevision)
    return;
  const supportedRoles = ["PENDING", "STUDENT", "TEACHER", "ADMIN"];
  if (typeof payload?.accessToken !== "string" || !payload.accessToken.trim()) {
    throw new Error(t("loginPage.messages.passwordFailed"));
  }
  const loginRole = payload.profile?.role || payload.role;
  auth.setProfile(null);
  auth.applySession(payload);
  const accountRevision = auth.accountRevision;
  let profileFailed = false;
  try {
    await auth.fetchProfile();
  } catch (error) {
    if (!isCurrent(version) || auth.accountRevision !== accountRevision) return;
    profileFailed = true;
    // Do not log Axios errors: their request configuration may contain credentials.
    console.warn("[AUTH] Profile unavailable after login", {
      status:
        typeof error?.response?.status === "number"
          ? error.response.status
          : undefined,
      code:
        typeof error?.response?.data?.code === "number"
          ? error.response.data.code
          : undefined,
    });
  }
  if (!isCurrent(version) || auth.accountRevision !== accountRevision) return;
  const identityRole = profileFailed ? loginRole : auth.profile?.role;
  if (!supportedRoles.includes(identityRole)) {
    await auth.logout();
    throw new Error(t("loginPage.messages.passwordFailed"));
  }
  notify.success(t("loginPage.messages.success"), loginToastOptions);
  await router.push(
    auth.rolePending
      ? "/onboarding"
      : resolveSafeReturnTo(route.query.returnTo) || resolveRoleHomePath(auth),
  );
};

const handlePasswordLogin = async () => {
  if (loading.value) return;
  if (!passwordForm.account.trim() || !passwordForm.password) {
    return showError(
      t("loginPage.messages.passwordRequired"),
      !passwordForm.account.trim() ? "login-account" : "login-password",
    );
  }
  const version = requestVersion;
  const previousAccountRevision = auth.accountRevision;
  const payload = {
    account: passwordForm.account.trim(),
    password: passwordForm.password,
  };
  loading.value = true;
  formError.value = "";
  try {
    const { data } = await requestAuth(
      "/api/auth/password/login",
      payload,
      requestOptions(),
    );
    await handleSuccess(data.data, version, previousAccountRevision);
  } catch (error) {
    if (isCurrent(version))
      showError(errorMessage(error, "loginPage.messages.passwordFailed"));
  } finally {
    if (isCurrent(version)) loading.value = false;
  }
};

const handleOtpLogin = async () => {
  if (loading.value) return;
  const payload = {
    channel: otpChannel.value,
    receiver: otpForm.value.receiver.trim(),
    code: otpForm.value.code.trim(),
  };
  if (!payload.receiver || !payload.code)
    return showError(
      t("loginPage.messages.otpRequired"),
      !payload.receiver ? otpReceiverId.value : otpCodeId.value,
    );
  const version = requestVersion;
  const previousAccountRevision = auth.accountRevision;
  loading.value = true;
  formError.value = "";
  try {
    const { data } = await requestAuth(
      "/api/auth/otp/login",
      payload,
      requestOptions(),
    );
    await handleSuccess(data.data, version, previousAccountRevision);
  } catch (error) {
    if (isCurrent(version))
      showError(errorMessage(error, "loginPage.messages.otpFailed"));
  } finally {
    if (isCurrent(version)) loading.value = false;
  }
};

onUnmounted(() => {
  alive = false;
  invalidate();
  Object.values(timers).forEach((timer) => {
    if (timer) clearInterval(timer);
  });
});
</script>

<style scoped>
.auth-panel-inner {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
}

.auth-header {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.auth-title {
  margin: 0;
  font-family: var(--font-serif);
  font-size: 1.45rem;
  font-weight: 600;
  color: var(--text-primary);
}

.auth-subtitle {
  margin: 0;
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
  line-height: 1.5;
}

.login-switcher {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 4px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
}

.switcher-item {
  flex: 1 1 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 44px;
  padding: 6px 8px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: 500;
  overflow-wrap: anywhere;
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    color var(--transition-fast),
    box-shadow var(--transition-fast);
}

.switcher-label {
  white-space: normal;
}

.switcher-item:hover {
  color: var(--text-primary);
}

.switcher-item.active {
  background: var(--surface-1);
  color: var(--color-primary);
  font-weight: 600;
  box-shadow: var(--shadow-xs);
}

.auth-error {
  margin: 0;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  background: var(--color-danger-soft);
  border: 1px solid var(--color-danger);
  color: var(--color-danger);
  font-size: var(--font-size-xs);
  line-height: 1.45;
}

.login-form-content {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.input-group {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.input-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.input-field label {
  font-size: var(--font-size-xs);
  font-weight: 600;
  color: var(--text-primary);
}

.login-input :deep(.el-input__wrapper) {
  min-height: 44px;
}

.input-with-action {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 8px;
  align-items: stretch;
}

.otp-btn-inner {
  min-height: 44px;
  min-width: 104px;
  padding: 0 14px;
}

.submit-btn {
  width: 100%;
  min-height: 44px;
  font-size: var(--font-size-sm);
  font-weight: 600;
}

.forgot-link-row {
  display: flex;
  justify-content: flex-end;
}

.forgot-link {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0 4px;
  font-size: var(--font-size-xs);
  font-weight: 500;
  color: var(--color-primary);
  text-decoration: none;
}

.forgot-link:hover {
  text-decoration: underline;
}

@media (max-width: 767px) {
  .intro-panel {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .switcher-item {
    transition: none;
  }
}
</style>
