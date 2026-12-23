<template>
  <div class="avatar-editor">
    <button
      ref="trigger"
      type="button"
      class="avatar-edit-trigger"
      @click="openEditor"
    >
      {{ t("me.avatar.edit") }}
    </button>
    <p v-if="saved" class="avatar-save-status" role="status">
      {{ t("me.avatar.saved") }}
    </p>
    <el-dialog
      v-if="open"
      v-model="open"
      :title="t('me.avatar.title')"
      align-center
      :close-on-click-modal="!saving"
      :show-close="!saving"
      :close-on-press-escape="!saving"
      width="min(32rem, calc(100vw - 2rem))"
      class="account-avatar-modal"
      @close="closeEditor"
    >
      <div class="avatar-editor__body" :aria-busy="saving || checking">
        <p id="avatar-file-hint">{{ t("me.avatar.hint") }}</p>
        <label for="account-avatar-file">{{ t("me.avatar.file") }}</label>
        <input
          id="account-avatar-file"
          ref="input"
          type="file"
          accept="image/png,image/jpeg,.png,.jpg,.jpeg"
          :disabled="saving || checking"
          aria-describedby="avatar-file-hint"
          @change="selectFile"
        />
        <div class="avatar-editor__previews">
          <figure>
            <div class="avatar-editor__current"><AccountAvatar /></div>
            <figcaption>{{ t("me.avatar.current") }}</figcaption>
          </figure>
          <figure v-if="preview">
            <img :src="preview" :alt="t('me.avatar.selected')" />
            <figcaption>{{ file?.name }}</figcaption>
          </figure>
        </div>
        <p v-if="error" class="avatar-editor__error" role="alert">
          {{ error }}
        </p>
        <p v-if="rechecked" class="avatar-editor__notice" role="status">
          {{ t("me.avatar.checked") }}
        </p>
        <button
          v-if="mustCheck"
          type="button"
          class="avatar-editor__check"
          :disabled="saving || checking"
          @click="checkProfile"
        >
          {{ checking ? t("me.avatar.checking") : t("me.avatar.check") }}
        </button>
        <div class="avatar-editor__actions">
          <button
            type="button"
            :disabled="saving || checking"
            @click="closeEditor"
          >
            {{ t("common.cancel") }}
          </button>
          <button
            type="button"
            class="avatar-editor__save"
            :disabled="!file || saving || checking || mustCheck || forbidden"
            @click="save"
          >
            {{ saving ? t("me.avatar.saving") : t("me.avatar.save") }}
          </button>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { ElDialog } from "element-plus";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";
import http from "@/api/http";
import { uploadProfileAvatar } from "@/api/authApi";
import AccountAvatar from "@/components/common/AccountAvatar.vue";

const auth = useAuthStore();
const { t } = useI18n();
const open = ref(false),
  file = ref(null),
  preview = ref(""),
  error = ref(""),
  saved = ref(false);
const saving = ref(false),
  checking = ref(false),
  mustCheck = ref(false),
  rechecked = ref(false),
  forbidden = ref(false);
const trigger = ref(null),
  input = ref(null);
let controller,
  generation = 0,
  expectedAvatar = "",
  confirmedAvatar = "",
  disposed = false;
const identity = computed(
  () =>
    `${auth.profile?.id || ""}:${auth.profile?.role || ""}:${auth.accountRevision || 0}:${!!auth.token}`,
);
const clearPreview = () => {
  if (preview.value) URL.revokeObjectURL(preview.value);
  preview.value = "";
  file.value = null;
};
const reset = () => {
  controller?.abort();
  generation++;
  clearPreview();
  error.value = "";
  saving.value =
    checking.value =
    mustCheck.value =
    rechecked.value =
    forbidden.value =
      false;
  confirmedAvatar = "";
};
const openEditor = () => {
  reset();
  saved.value = false;
  expectedAvatar = auth.profile?.avatar || "";
  open.value = true;
  nextTick(() => input.value?.focus());
};
const closeEditor = () => {
  if (saving.value || checking.value) return;
  reset();
  open.value = false;
  nextTick(() => trigger.value?.focus());
};
const selectFile = (event) => {
  clearPreview();
  error.value = "";
  saved.value = false;
  rechecked.value = false;
  confirmedAvatar = "";
  const chosen = event.target.files?.[0];
  event.target.value = "";
  if (!chosen) return;
  const extension = chosen.name.split(".").pop()?.toLowerCase();
  if (
    !(chosen.type === "image/png" && extension === "png") &&
    !(chosen.type === "image/jpeg" && ["jpg", "jpeg"].includes(extension))
  ) {
    error.value = t("me.avatar.typeError");
    return;
  }
  if (!chosen.size || chosen.size > 5 * 1024 * 1024) {
    error.value = t("me.avatar.sizeError");
    return;
  }
  file.value = chosen;
  preview.value = URL.createObjectURL(chosen);
};
const begin = () => {
  controller?.abort();
  controller = new window.AbortController();
  return {
    version: ++generation,
    account: identity.value,
    userId: auth.profile?.id,
    signal: controller.signal,
  };
};
const current = (request) =>
  !disposed &&
  !request.signal.aborted &&
  request.version === generation &&
  request.account === identity.value;
const readProfile = async (request) => {
  const response = await http.get("/api/auth/profile", {
    signal: request.signal,
    silentHttpError: true,
  });
  if (!current(request)) return null;
  const value = response.data?.data;
  if (
    response.data?.code !== 0 ||
    !value ||
    String(value.id) !== String(request.userId) ||
    value.role !== auth.profile?.role
  )
    throw new Error("profile mismatch");
  // This operation owns only the avatar. A delayed read must not overwrite a
  // nickname edited concurrently through the existing shell workflow.
  auth.mergeProfile({ avatar: value.avatar || null });
  return value;
};
const complete = () => {
  reset();
  open.value = false;
  saved.value = true;
  nextTick(() => trigger.value?.focus());
};
const save = async () => {
  if (
    !file.value ||
    saving.value ||
    checking.value ||
    mustCheck.value ||
    forbidden.value
  )
    return;
  const request = begin();
  saving.value = true;
  error.value = "";
  rechecked.value = false;
  try {
    const response = await uploadProfileAvatar(
      file.value,
      expectedAvatar,
      auth.token,
      { signal: request.signal },
    );
    if (!current(request)) return;
    const user = response.data?.data;
    if (
      !user ||
      String(user.id) !== String(request.userId) ||
      typeof user.avatar !== "string" ||
      !user.avatar.startsWith("/files/")
    )
      throw new Error("avatar response mismatch");
    confirmedAvatar = user.avatar;
    const profile = await readProfile(request);
    if (!current(request)) return;
    if (profile?.avatar !== confirmedAvatar)
      throw new Error("avatar not confirmed");
    complete();
  } catch (failure) {
    if (!current(request)) return;
    const status = failure.response?.data?.code || failure.response?.status;
    forbidden.value = status === 401 || status === 403;
    mustCheck.value =
      !forbidden.value &&
      (!status ||
        status < 400 ||
        status === 408 ||
        status === 409 ||
        status >= 500 ||
        !!confirmedAvatar);
    error.value = t(
      forbidden.value
        ? "me.avatar.forbidden"
        : status === 409
          ? "me.avatar.conflict"
          : mustCheck.value
            ? "me.avatar.uncertain"
            : "me.avatar.failed",
    );
  } finally {
    if (current(request)) saving.value = false;
  }
};
const checkProfile = async () => {
  if (saving.value || checking.value) return;
  const request = begin();
  checking.value = true;
  try {
    const profile = await readProfile(request);
    if (!current(request)) return;
    if (confirmedAvatar && profile.avatar === confirmedAvatar) {
      complete();
      return;
    }
    expectedAvatar = profile.avatar || "";
    confirmedAvatar = "";
    mustCheck.value = false;
    rechecked.value = true;
    error.value = "";
  } catch {
    if (current(request)) error.value = t("me.avatar.checkFailed");
  } finally {
    if (current(request)) checking.value = false;
  }
};
watch(
  identity,
  () => {
    reset();
    open.value = false;
    saved.value = false;
  },
  { flush: "sync" },
);
onBeforeUnmount(() => {
  disposed = true;
  reset();
});
</script>

<style scoped>
.avatar-editor {
  margin-top: 0.5rem;
}
.avatar-edit-trigger,
.avatar-editor__body button {
  min-height: 2.75rem;
  max-width: 100%;
  padding: 0.5rem 0.875rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-base);
  color: var(--color-text);
  background: var(--color-surface);
  font: inherit;
  font-size: 0.875rem;
  white-space: normal;
  overflow-wrap: anywhere;
  cursor: pointer;
}
.avatar-editor__body {
  min-width: 0;
  color: var(--color-text);
  font-size: 1rem;
}
.avatar-editor__body p {
  margin: 0.75rem 0;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.avatar-editor__body label {
  display: block;
  font-weight: 600;
  margin-bottom: 0.5rem;
}
.avatar-editor__body input {
  max-width: 100%;
  width: 100%;
  min-height: 2.75rem;
  color: var(--color-text);
  font: inherit;
  font-size: 0.875rem;
}
.avatar-editor__previews {
  display: flex;
  flex-wrap: wrap;
  gap: 1rem;
  margin-top: 1rem;
}
.avatar-editor__previews figure {
  margin: 0;
  min-width: 0;
  max-width: 100%;
  flex: 1 1 7rem;
}
.avatar-editor__previews img,
.avatar-editor__current {
  display: block;
  width: 6rem;
  height: 6rem;
  max-width: 100%;
  object-fit: contain;
  border-radius: var(--radius-base);
  background: var(--color-bg-alt);
}
.avatar-editor__previews figcaption {
  margin-top: 0.5rem;
  font-size: 0.875rem;
  overflow-wrap: anywhere;
}
.avatar-editor__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 0.75rem;
  margin-top: 1rem;
}
.avatar-editor__actions .avatar-editor__save {
  background: var(--color-primary);
  color: var(--color-text-inverse, white);
  border-color: var(--color-primary);
}
.avatar-editor__body button:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}
.avatar-editor__error {
  color: var(--color-text-primary);
  border-inline-start: 3px solid var(--error, var(--color-primary));
  padding-inline-start: 0.75rem;
}
.avatar-editor__notice,
.avatar-save-status {
  color: var(--color-text-secondary);
  font-size: 0.875rem;
}
:global(.account-avatar-modal .ant-modal-title) {
  font-size: 1.125rem;
  line-height: 1.5;
  padding-inline-end: 2.75rem;
}
:global(.account-avatar-modal .ant-modal-close) {
  min-width: 2.75rem;
  min-height: 2.75rem;
  top: 0.5rem;
  inset-inline-end: 0.5rem;
}
:global(.account-avatar-modal .ant-modal-content) {
  max-height: calc(100dvh - 2rem);
  overflow-y: auto;
  background: var(--color-surface);
}
@media (forced-colors: active) {
  .avatar-editor__body button,
  .avatar-edit-trigger {
    border: 1px solid ButtonText;
  }
}
</style>
