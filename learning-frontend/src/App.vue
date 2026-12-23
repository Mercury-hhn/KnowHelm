<template>
  <el-config-provider :locale="elLocale">
    <div class="app-shell">
      <AppLayout />
      <PwaInstallPrompt />
    </div>
  </el-config-provider>
</template>

<script setup>
import { computed } from "vue";
import zhCn from "element-plus/es/locale/lang/zh-cn";
import en from "element-plus/es/locale/lang/en";
import i18n from "./i18n";
import { useTheme } from "./hooks/useTheme";
import AppLayout from "./components/AppLayout.vue";
import PwaInstallPrompt from "./components/PwaInstallPrompt.vue";

useTheme();

const elLocale = computed(() =>
  i18n.global.locale.value === "en-US" ? en : zhCn,
);
</script>

<style scoped>
.app-shell {
  min-height: 100vh;
  background: var(--surface-base);
  color: var(--text-primary);
}
</style>
