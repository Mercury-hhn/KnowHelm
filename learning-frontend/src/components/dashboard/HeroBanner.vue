<template>
  <header class="hero-banner">
    <div class="greeting-section">
      <h1>{{ t("dashboardStatus.welcome", { name }) }}</h1>
      <p class="hero-subtitle">
        <span v-if="todayLabel">{{ todayLabel }}</span>
        <span v-if="todayLabel" aria-hidden="true"> · </span>
        <span>{{ t("dashboardStatus.overviewHint") }}</span>
      </p>
    </div>

    <nav class="quick-actions" :aria-label="t('dashboardStatus.quickActions')">
      <el-button
        v-for="action in actions"
        :key="action.key"
        :type="action.type"
        @click="handleAction(action)"
      >
        <span>{{ t(action.label) }}</span>
        <ArrowUpRight
          v-if="action.type === 'primary'"
          :size="15"
          class="quick-action__arrow"
          aria-hidden="true"
        />
      </el-button>
    </nav>
  </header>
</template>

<script setup>
import { computed } from "vue";
import { useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { ElButton } from "element-plus";
import { ArrowUpRight } from "lucide-vue-next";
import { useAuthStore } from "@/store/auth";

const router = useRouter();
const auth = useAuthStore();
const { t, locale } = useI18n();
const emit = defineEmits(["action"]);

const name = computed(
  () =>
    auth.profile?.nickname ||
    auth.profile?.username ||
    t("dashboardStatus.student"),
);

const todayLabel = computed(() => {
  try {
    return new Intl.DateTimeFormat(locale?.value || "zh-CN", {
      month: "long",
      day: "numeric",
      weekday: "long",
    }).format(new Date());
  } catch {
    return "";
  }
});

const actions = computed(() =>
  [
    {
      key: "schedule",
      label: "dashboardStatus.calendar",
      type: "default",
      route: "/calendar",
    },
    {
      key: "discussion",
      label: "dashboardStatus.messages",
      type: "default",
      route: "/messages",
    },
    {
      key: "assignment",
      label: "dashboardStatus.assignments",
      type: "primary",
      route: "/assignments",
    },
  ].filter(
    (action) => action.key !== "assignment" || auth.profile?.role === "STUDENT",
  ),
);

function handleAction(action) {
  emit("action", action.key);
  router.push(action.route);
}
</script>

<style scoped>
.hero-banner {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-5) var(--space-6);
  padding: 0 0 var(--space-6);
}

.greeting-section {
  min-width: 0;
  flex: 1 1 20rem;
  display: grid;
  gap: 8px;
}

h1 {
  margin: 0;
  font-family: var(--font-serif);
  color: var(--text-primary);
  font-size: 1.75rem;
  font-weight: 600;
  line-height: 1.25;
  letter-spacing: -0.015em;
  overflow-wrap: anywhere;
  text-wrap: balance;
}

.hero-subtitle {
  margin: 0;
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
  line-height: 1.55;
}

.quick-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.quick-actions :deep(.el-button) {
  margin: 0;
  min-height: 44px;
  padding-inline: 16px;
}

.quick-action__arrow {
  margin-left: 4px;
}

@media (max-width: 640px) {
  .hero-banner {
    gap: var(--space-4);
    padding-bottom: var(--space-5);
  }

  .quick-actions {
    width: 100%;
  }

  .quick-actions :deep(.el-button) {
    flex: 1 1 auto;
    min-height: 44px;
  }
}
</style>
