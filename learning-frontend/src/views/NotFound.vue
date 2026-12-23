<template>
  <div class="not-found-page">
    <div class="not-found-content">
      <div class="not-found-code">404</div>
      <h1 class="not-found-title">{{ t("notFound.title") }}</h1>
      <p class="not-found-desc">{{ t("notFound.description") }}</p>
      <div class="not-found-actions">
        <el-button type="primary" size="large" @click="router.push(homePath)">
          {{ t("notFound.goHome") }}
        </el-button>
        <el-button size="large" @click="goBack()">
          {{ t("notFound.goBack") }}
        </el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from "vue";
import { ElButton } from "element-plus";
import { useAuthStore } from "../store/auth";
import { resolveRoleHomePath } from "../utils/roleHome";
import { useRouter } from "vue-router";
import { useI18n } from "vue-i18n";

const router = useRouter();
const { t } = useI18n();
const auth = useAuthStore();
const homePath = computed(() =>
  auth.isAuthenticated ? resolveRoleHomePath(auth) : "/login",
);
const goBack = () => {
  if (window.history.state?.back) router.back();
  else router.push(homePath.value);
};
</script>

<style scoped>
.not-found-page {
  /* P2 surfaces opt into V2 without changing legacy business-page aliases. */
  --color-primary: var(--primary);
  --color-primary-dark: var(--primary-active);
  --color-primary-light: var(--primary-light);
  --color-primary-soft: var(--selected-bg);
  --color-primary-rgb: var(--primary-rgb);
  min-height: 100dvh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px;
  background: var(--color-bg);
}

.not-found-content {
  text-align: center;
  max-width: 480px;
}

.not-found-code {
  font-family: var(--font-heading);
  font-size: 6rem;
  font-weight: 800;
  letter-spacing: 0;
  line-height: 1;
  color: var(--color-primary-dark);
  margin-bottom: 12px;
  opacity: 0.9;
}

.not-found-title {
  font-size: 1.6rem;
  font-weight: 600;
  color: var(--color-text);
  margin-bottom: 12px;
}

.not-found-desc {
  font-size: 1rem;
  color: var(--color-text-secondary);
  line-height: 1.6;
  margin-bottom: 32px;
}

.not-found-actions {
  display: flex;
  gap: 12px;
  justify-content: center;
  flex-wrap: wrap;
}
.not-found-page :is(a, button):focus-visible {
  outline: 3px solid var(--primary);
  outline-offset: 3px;
}
</style>
