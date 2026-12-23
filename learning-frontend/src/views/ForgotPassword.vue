<template>
  <AuthSplitLayout
    :kicker="t('forgotPassword.hero.kicker')"
    :headline="t('forgotPassword.hero.title')"
    :lead="t('forgotPassword.hero.subtitle')"
    :notes="asideNotes"
  >
    <div class="forgot-inner">
      <div class="forgot-header">
        <button
          type="button"
          class="back-btn"
          @click="$router.push('/login')"
        >
          <ArrowLeft :size="16" aria-hidden="true" />
          <span>{{ t("forgotPassword.actions.backToLogin") }}</span>
        </button>
        <h2 v-if="step < 3" class="forgot-title">
          {{
            step === 1
              ? t("forgotPassword.panel.step1Title")
              : t("forgotPassword.panel.step2Title")
          }}
        </h2>
        <p v-if="step < 3" class="forgot-subtitle">
          {{
            step === 1
              ? t("forgotPassword.panel.step1Subtitle")
              : t("forgotPassword.panel.step2Subtitle")
          }}
        </p>
      </div>

      <ol class="steps" :aria-label="t('forgotPassword.hero.title')">
        <li class="step" :class="{ active: step >= 1, done: step > 1 }">
          <span class="step-num tabular-nums">1</span>
          <span class="step-label">{{ t("forgotPassword.steps.verify") }}</span>
        </li>
        <li class="step" :class="{ active: step >= 2, done: step > 2 }">
          <span class="step-num tabular-nums">2</span>
          <span class="step-label">{{ t("forgotPassword.steps.reset") }}</span>
        </li>
        <li class="step" :class="{ active: step >= 3 }">
          <span class="step-num tabular-nums">3</span>
          <span class="step-label">{{ t("forgotPassword.steps.done") }}</span>
        </li>
      </ol>

      <p v-if="formError" id="forgot-error" class="auth-error" role="alert">
        {{ formError }}
      </p>

      <form
        v-if="step === 1"
        class="form-step"
        novalidate
        @submit.prevent="verifyAndNext"
        @keydown.ctrl.enter.prevent="verifyAndNext"
        @keydown.meta.enter.prevent="verifyAndNext"
      >
        <div class="channel-switch" role="group">
          <el-button
            native-type="button"
            class="channel-btn"
            :class="{ active: channel === 'email' }"
            :aria-pressed="channel === 'email'"
            @click="channel = 'email'"
          >
            <Mail :size="16" aria-hidden="true" />
            <span>{{ t("forgotPassword.channels.email") }}</span>
          </el-button>
          <el-button
            native-type="button"
            class="channel-btn"
            :class="{ active: channel === 'sms' }"
            :aria-pressed="channel === 'sms'"
            @click="channel = 'sms'"
          >
            <Smartphone :size="16" aria-hidden="true" />
            <span>{{ t("forgotPassword.channels.sms") }}</span>
          </el-button>
        </div>

        <div class="input-group">
          <div class="input-field">
            <label for="forgot-receiver">{{
              channel === "email"
                ? t("forgotPassword.form.emailLabel")
                : t("forgotPassword.form.phoneLabel")
            }}</label>
            <el-input
              id="forgot-receiver"
              v-model="receiver"
              :aria-invalid="Boolean(formError)"
              :aria-describedby="formError ? 'forgot-error' : undefined"
              :type="channel === 'email' ? 'email' : 'tel'"
              :placeholder="
                channel === 'email'
                  ? t('forgotPassword.form.emailPlaceholder')
                  : t('forgotPassword.form.phonePlaceholder')
              "
              class="pp-input"
              :autocomplete="channel === 'email' ? 'email' : 'tel'"
            >
              <template #prefix>
                <component
                  :is="channel === 'email' ? Mail : Smartphone"
                  :size="16"
                  aria-hidden="true"
                />
              </template>
            </el-input>
          </div>

          <div class="input-field">
            <label for="forgot-code">{{
              t("forgotPassword.form.codeLabel")
            }}</label>
            <div class="input-field--code">
              <el-input
                id="forgot-code"
                v-model="code"
                :aria-invalid="Boolean(formError)"
                :aria-describedby="formError ? 'forgot-error' : undefined"
                type="text"
                :placeholder="t('forgotPassword.form.codeInputPlaceholder')"
                class="pp-input"
                :maxlength="6"
                autocomplete="one-time-code"
                inputmode="numeric"
              >
                <template #prefix>
                  <Shield :size="16" aria-hidden="true" />
                </template>
              </el-input>
              <el-button
                native-type="button"
                class="send-code-btn tabular-nums"
                :disabled="cooldown > 0 || !receiver || sending"
                @click="sendCode"
              >
                {{
                  cooldown > 0
                    ? `${cooldown}s`
                    : t("forgotPassword.actions.getCode")
                }}
              </el-button>
            </div>
          </div>
        </div>

        <el-button
          type="primary"
          class="primary-btn"
          :disabled="submitting"
          native-type="submit"
        >
          {{ t("forgotPassword.actions.next") }}
        </el-button>

        <p v-if="channel === 'sms'" class="channel-hint">
          <Info :size="14" aria-hidden="true" />
          <span>{{ t("forgotPassword.hints.smsConsole") }}</span>
        </p>
      </form>

      <form
        v-else-if="step === 2"
        class="form-step"
        novalidate
        @submit.prevent="resetPassword"
        @keydown.ctrl.enter.prevent="resetPassword"
        @keydown.meta.enter.prevent="resetPassword"
      >
        <div class="input-group">
          <div class="input-field">
            <label for="forgot-password">{{
              t("forgotPassword.form.newPasswordLabel")
            }}</label>
            <el-input
              id="forgot-password"
              v-model="newPassword"
              :aria-invalid="Boolean(formError)"
              :aria-describedby="formError ? 'forgot-error' : undefined"
              type="password"
              show-password
              :placeholder="t('forgotPassword.form.newPasswordPlaceholder')"
              class="pp-input"
              autocomplete="new-password"
            >
              <template #prefix>
                <Lock :size="16" aria-hidden="true" />
              </template>
            </el-input>
          </div>

          <div class="input-field">
            <label for="forgot-confirm">{{
              t("forgotPassword.form.confirmPasswordLabel")
            }}</label>
            <el-input
              id="forgot-confirm"
              v-model="confirmPassword"
              :aria-invalid="Boolean(formError)"
              :aria-describedby="formError ? 'forgot-error' : undefined"
              type="password"
              show-password
              :placeholder="t('forgotPassword.form.confirmPasswordPlaceholder')"
              class="pp-input"
              autocomplete="new-password"
            >
              <template #prefix>
                <Lock :size="16" aria-hidden="true" />
              </template>
            </el-input>
          </div>
        </div>

        <el-button
          type="primary"
          class="primary-btn"
          :disabled="submitting"
          native-type="submit"
        >
          {{
            submitting
              ? t("forgotPassword.actions.submitting")
              : t("forgotPassword.actions.resetPassword")
          }}
        </el-button>

        <button
          type="button"
          class="secondary-step-btn"
          :disabled="submitting"
          @click="step = 1"
        >
          {{ t("forgotPassword.actions.backToStepOne") }}
        </button>

        <ul class="hint-list">
          <li :class="{ ok: newPassword.length >= 8 }">
            <CheckCircle2 v-if="newPassword.length >= 8" :size="14" />
            <Circle v-else :size="14" />
            {{ t("forgotPassword.rules.minLength") }}
          </li>
          <li :class="{ ok: hasLetter && hasDigit }">
            <CheckCircle2 v-if="hasLetter && hasDigit" :size="14" />
            <Circle v-else :size="14" />
            {{ t("forgotPassword.rules.letterAndDigit") }}
          </li>
          <li :class="{ ok: passwordsMatch }">
            <CheckCircle2 v-if="passwordsMatch" :size="14" />
            <Circle v-else :size="14" />
            {{ t("forgotPassword.rules.match") }}
          </li>
        </ul>
      </form>

      <div v-else class="form-step success-step">
        <div class="success-icon"><CheckCircle2 :size="52" /></div>
        <h3>{{ t("forgotPassword.success.title") }}</h3>
        <p>{{ t("forgotPassword.success.description") }}</p>
        <el-button
          native-type="button"
          type="primary"
          class="primary-btn"
          @click="$router.push('/login')"
        >
          {{ t("forgotPassword.actions.backToLogin") }}
        </el-button>
      </div>
    </div>
  </AuthSplitLayout>
</template>

<script setup>
import { computed, nextTick, onUnmounted, ref, watch } from "vue";
import { ElButton, ElInput } from "element-plus";
import { useI18n } from "vue-i18n";
import { onBeforeRouteLeave } from "vue-router";
import {
  ArrowLeft,
  CheckCircle2,
  Circle,
  Info,
  Lock,
  Mail,
  Shield,
  Smartphone,
} from "lucide-vue-next";
import AuthSplitLayout from "../components/auth/AuthSplitLayout.vue";
import { requestAuth } from "../api/authApi";
import notify from "../utils/notify";

const { t } = useI18n();

const asideNotes = computed(() => [
  {
    label: t("forgotPassword.hero.noteVerifyLabel"),
    detail: t("forgotPassword.hero.noteVerifyDetail"),
  },
  {
    label: t("forgotPassword.hero.noteRuleLabel"),
    detail: t("forgotPassword.hero.noteRuleDetail"),
  },
  {
    label: t("forgotPassword.hero.noteHelpLabel"),
    detail: t("forgotPassword.hero.noteHelpDetail"),
  },
]);

const step = ref(1);
const channel = ref("email");
const receiver = ref("");
const code = ref("");
const newPassword = ref("");
const confirmPassword = ref("");
const cooldown = ref(0);
const sending = ref(false);
const submitting = ref(false);
let cooldownTimer = null;
const formError = ref("");
let version = 0;
let alive = true;
let controller = new window.AbortController();

const invalidate = () => {
  version++;
  controller.abort();
  controller = new window.AbortController();
  sending.value = false;
  submitting.value = false;
  formError.value = "";
};

watch(
  channel,
  () => {
    invalidate();
    cooldown.value = 0;
    if (cooldownTimer) clearInterval(cooldownTimer);
  },
  { flush: "sync" },
);

onBeforeRouteLeave(invalidate);

const current = (snapshot) => alive && snapshot === version;
const options = () => ({ signal: controller.signal, silentHttpError: true });

const showError = async (message, id) => {
  formError.value = message;
  await nextTick();
  if (id) document.getElementById(id)?.focus();
};

const hasLetter = computed(() => /[a-zA-Z]/.test(newPassword.value));
const hasDigit = computed(() => /\d/.test(newPassword.value));
const passwordsMatch = computed(
  () => newPassword.value && newPassword.value === confirmPassword.value,
);
const isPasswordValid = computed(
  () =>
    newPassword.value.length >= 8 &&
    hasLetter.value &&
    hasDigit.value &&
    passwordsMatch.value,
);

const startCooldown = () => {
  cooldown.value = 60;
  cooldownTimer = setInterval(() => {
    cooldown.value -= 1;
    if (cooldown.value <= 0 && cooldownTimer) {
      clearInterval(cooldownTimer);
      cooldownTimer = null;
    }
  }, 1000);
};

const sendCode = async () => {
  if (sending.value || cooldown.value > 0) return;
  if (!receiver.value.trim())
    return showError(
      t("forgotPassword.messages.receiverRequired", {
        target: t(`forgotPassword.channels.${channel.value}`),
      }),
      "forgot-receiver",
    );
  const snapshot = version;
  const payload = { channel: channel.value, receiver: receiver.value.trim() };
  sending.value = true;
  formError.value = "";
  try {
    await requestAuth("/api/auth/password/forgot", payload, options());
    if (!current(snapshot) || receiver.value.trim() !== payload.receiver)
      return;
    notify.success(t("forgotPassword.messages.codeSent"));
    startCooldown();
  } catch (error) {
    if (current(snapshot))
      showError(
        error?.response?.data?.msg ||
          error?.response?.data?.message ||
          t("forgotPassword.messages.sendFailed"),
      );
  } finally {
    if (current(snapshot)) sending.value = false;
  }
};

const verifyAndNext = () => {
  if (!receiver.value.trim())
    return showError(
      t("forgotPassword.messages.receiverRequired", {
        target: t(`forgotPassword.channels.${channel.value}`),
      }),
      "forgot-receiver",
    );
  if (!code.value || code.value.length < 4)
    return showError(
      t("forgotPassword.messages.codeIncomplete"),
      "forgot-code",
    );
  formError.value = "";
  step.value = 2;
};

const resetPassword = async () => {
  if (submitting.value) return;
  if (!isPasswordValid.value)
    return showError(
      t("forgotPassword.messages.passwordInvalid"),
      !newPassword.value ||
        newPassword.value.length < 8 ||
        !hasLetter.value ||
        !hasDigit.value
        ? "forgot-password"
        : "forgot-confirm",
    );
  const snapshot = version;
  const payload = {
    channel: channel.value,
    receiver: receiver.value.trim(),
    code: code.value.trim(),
    newPassword: newPassword.value,
  };
  submitting.value = true;
  formError.value = "";
  try {
    await requestAuth("/api/auth/password/reset", payload, options());
    if (current(snapshot)) step.value = 3;
  } catch (error) {
    if (current(snapshot))
      showError(
        error?.response?.data?.msg ||
          error?.response?.data?.message ||
          t("forgotPassword.messages.resetFailed"),
      );
  } finally {
    if (current(snapshot)) submitting.value = false;
  }
};

onUnmounted(() => {
  alive = false;
  invalidate();
  if (cooldownTimer) clearInterval(cooldownTimer);
});
</script>

<style scoped>
.forgot-inner {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
}

.forgot-header {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
}

.back-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 36px;
  padding: 4px 0;
  border: none;
  background: transparent;
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: 500;
  cursor: pointer;
  transition: color var(--transition-fast);
}

.back-btn:hover {
  color: var(--color-primary);
}

.forgot-title {
  margin: 4px 0 0;
  font-family: var(--font-serif);
  font-size: 1.45rem;
  font-weight: 600;
  color: var(--text-primary);
}

.forgot-subtitle {
  margin: 0;
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
  line-height: 1.5;
}

.steps {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin: 0;
  padding: 0 0 16px;
  border-bottom: 1px solid var(--border-subtle);
  list-style: none;
}

.step {
  min-width: 0;
  overflow-wrap: anywhere;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: 500;
}

.step.active {
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
}

.step.done {
  background: transparent;
  color: var(--color-success);
}

.step-num {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  background: var(--surface-2);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: 600;
}

.step.active .step-num {
  background: var(--color-primary);
  color: var(--text-inverse);
}

.step.done .step-num {
  background: var(--color-success-soft, rgba(var(--color-success-rgb), 0.14));
  color: var(--color-success);
}

.step-label {
  min-width: 0;
  overflow-wrap: anywhere;
}

.auth-error {
  margin: 0;
  padding: 12px;
  border-radius: var(--radius-md);
  background: var(--color-danger-soft);
  border: 1px solid var(--color-danger);
  color: var(--color-danger);
  font-size: var(--font-size-xs);
  line-height: 1.5;
}

.form-step {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.channel-switch {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px;
  padding: 4px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
}

.channel-btn {
  min-height: 44px;
  height: auto;
  margin: 0;
  padding: 8px 12px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  font-weight: 500;
  overflow-wrap: anywhere;
  white-space: normal;
  box-shadow: none;
}

.channel-btn :deep(> span) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.channel-btn.active {
  background: var(--surface-1);
  color: var(--color-primary);
  font-weight: 600;
  box-shadow: var(--shadow-1);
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

.pp-input :deep(.el-input__wrapper) {
  min-height: 44px;
}

.input-field--code {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 8px;
}

.send-code-btn {
  min-height: 44px;
  min-width: 112px;
  margin: 0;
  border-color: var(--border-default);
  background: var(--surface-1);
  color: var(--text-primary);
  font-weight: 500;
}

.send-code-btn:disabled {
  background: var(--surface-2);
  color: var(--text-tertiary);
}

.primary-btn {
  width: 100%;
  min-height: 44px;
  margin: 0;
  font-weight: 600;
}

.secondary-step-btn {
  min-height: 40px;
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: var(--font-size-xs);
  cursor: pointer;
}

.secondary-step-btn:hover {
  text-decoration: underline;
}

.channel-hint {
  margin: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.hint-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: grid;
  gap: 8px;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.hint-list li {
  display: flex;
  align-items: center;
  gap: 8px;
}

.hint-list li.ok {
  color: var(--color-success);
}

.success-step {
  align-items: center;
  text-align: center;
  padding: 16px 0 4px;
}

.success-icon {
  color: var(--color-success);
}

.success-step h3 {
  margin: 0;
  font-family: var(--font-serif);
  font-size: 1.25rem;
}

.success-step p {
  margin: 0;
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
}

@media (max-width: 640px) {
  .forgot-header {
    text-align: left;
  }

  .input-field--code {
    grid-template-columns: 1fr;
  }
}
</style>
