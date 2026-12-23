<template>
  <RoleShell v-if="showChrome" :key="sessionKey">
    <router-view />
  </RoleShell>
  <router-view v-else />
</template>

<script setup>
import { computed, onMounted } from "vue";
import { useRoute } from "vue-router";
import { useAuthStore } from "@/store/auth";
import RoleShell from "./shell/RoleShell.vue";

const route = useRoute();
const auth = useAuthStore();
const sessionKey = computed(
  () =>
    `${auth.accountRevision || 0}:${auth.profile?.id || ""}:${auth.profile?.role || ""}:${!!auth.token}`,
);
const showChrome = computed(
  () =>
    auth.isAuthenticated &&
    !auth.rolePending &&
    route.matched.some(({ meta }) => meta.requiresAuth) &&
    !route.matched.some(({ meta }) => meta.immersive || meta.rolePendingOnly) &&
    !/^\/quiz\/[^/]+\/attempt\/?$/.test(route.path),
);

onMounted(() => {
  if (
    auth.isAuthenticated &&
    !auth.profile?.nickname &&
    !auth.profile?.username
  ) {
    auth.fetchProfile().catch(() => {
      /* The auth lifecycle owns failure handling. */
    });
  }
});
</script>
