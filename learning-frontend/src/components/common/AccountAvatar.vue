<template>
  <span
    class="account-avatar"
    :role="decorative ? undefined : 'img'"
    :aria-label="decorative ? undefined : t('me.avatar.current')"
    :aria-hidden="decorative || undefined"
  >
    <img v-if="imageUrl" :src="imageUrl" alt="" @error="clearImage" />
    <span v-else>{{ initials }}</span>
  </span>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";
import { loadAuthenticatedBlob } from "@/utils/protectedAsset";

defineProps({ decorative: { type: Boolean, default: false } });
const auth = useAuthStore();
const { t } = useI18n();
const imageUrl = ref("");
const initials = computed(() =>
  (auth.profile?.nickname || auth.profile?.username || "?").trim().slice(0, 1),
);
let controller;
let generation = 0;
const clearImage = () => {
  if (imageUrl.value) URL.revokeObjectURL(imageUrl.value);
  imageUrl.value = "";
};
const identity = computed(
  () =>
    `${auth.profile?.id || ""}:${auth.profile?.role || ""}:${auth.accountRevision || 0}:${auth.profile?.avatar || ""}:${!!auth.token}`,
);
watch(
  identity,
  async () => {
    const version = ++generation;
    controller?.abort();
    clearImage();
    // Legacy external avatars are never fetched. The endpoint always resolves the
    // current principal's stored image and accepts no file path/user ID.
    if (
      !auth.token ||
      !auth.profile?.id ||
      !String(auth.profile?.avatar || "").startsWith("/files/")
    )
      return;
    controller = new window.AbortController();
    const signal = controller.signal;
    try {
      const response = await loadAuthenticatedBlob("/api/auth/profile/avatar", {
        signal,
      });
      if (signal.aborted || version !== generation) return;
      if (
        !(response.data instanceof Blob) ||
        response.data.type !== "image/png"
      )
        return;
      imageUrl.value = URL.createObjectURL(response.data);
    } catch {
      // Missing/forbidden images retain the account's text fallback.
    }
  },
  { immediate: true, flush: "sync" },
);
onBeforeUnmount(() => {
  generation++;
  controller?.abort();
  clearImage();
});
</script>

<style scoped>
.account-avatar {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  width: 100%;
  height: 100%;
  border-radius: inherit;
}
.account-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
</style>
