<template>
  <section class="readiness-card" :aria-busy="loading">
    <header class="readiness-card__header">
      <div>
        <span class="readiness-card__kicker">{{
          t("admin.settingsPage.readiness.eyebrow")
        }}</span>
        <h3>{{ t("admin.settingsPage.readiness.title") }}</h3>
        <p>{{ t("admin.settingsPage.readiness.description") }}</p>
      </div>
      <div class="readiness-card__controls">
        <span class="readiness-overall" :class="`is-${overallClass}`">
          {{ overallLabel }}
        </span>
        <button
          type="button"
          class="readiness-refresh-btn"
          :disabled="loading"
          @click="loadReadiness"
        >
          <RefreshCw :size="15" :class="{ 'is-spinning': loading }" />
          <span>{{ t("admin.settingsPage.readiness.refresh") }}</span>
        </button>
      </div>
    </header>

    <div v-if="error" class="readiness-error" role="alert">
      <span>{{ t("admin.settingsPage.readiness.loadFailed") }}</span>
    </div>

    <div v-else class="readiness-grid">
      <article
        v-for="item in checks"
        :key="item.key"
        class="readiness-item"
        :class="`is-${String(item.status || 'WARN').toLowerCase()}`"
      >
        <div class="readiness-item__top">
          <strong>{{ item.label }}</strong>
          <span class="readiness-badge">{{ item.status }}</span>
        </div>
        <p class="readiness-item__summary">{{ item.summary }}</p>
        <p v-if="item.suggestion" class="readiness-item__hint">
          {{ item.suggestion }}
        </p>
        <span v-if="item.latencyMs > 0" class="readiness-item__latency">
          {{ item.latencyMs }} ms
        </span>
      </article>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import { RefreshCw } from "lucide-vue-next";
import http from "@/api/http";

const { t, te } = useI18n();
const loading = ref(false);
const error = ref(false);
const report = ref({ overallStatus: "PARTIAL", checks: [] });

const checks = computed(() =>
  Array.isArray(report.value?.checks) ? report.value.checks : [],
);

const overallClass = computed(() =>
  String(report.value?.overallStatus || "partial").toLowerCase(),
);

const overallLabel = computed(() => {
  const key = `admin.settingsPage.readiness.overall.${overallClass.value}`;
  return te(key) ? t(key) : String(report.value?.overallStatus || "PARTIAL");
});

const loadReadiness = async () => {
  if (loading.value) return;
  loading.value = true;
  error.value = false;
  try {
    const { data } = await http.get("/admin/readiness", {
      silentHttpError: true,
    });
    if (data?.data) {
      report.value = data.data;
    }
  } catch {
    error.value = true;
  } finally {
    loading.value = false;
  }
};

onMounted(loadReadiness);
</script>

<style scoped>
.readiness-card {
  display: grid;
  gap: 16px;
  padding: 16px;
  border-radius: var(--radius-card);
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--color-surface);
}

.readiness-card__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.readiness-card__kicker {
  display: inline-block;
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--color-primary);
}

.readiness-card__header h3 {
  margin: 2px 0 0;
  font-size: 1rem;
  color: var(--color-text);
}

.readiness-card__header p {
  margin: 4px 0 0;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.readiness-card__controls {
  display: flex;
  align-items: center;
  gap: 8px;
}

.readiness-overall,
.readiness-badge {
  padding: 4px 8px;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 700;
  background: rgba(var(--color-primary-rgb), 0.1);
  color: var(--color-primary);
}

.readiness-overall.is-ready,
.readiness-item.is-ready .readiness-badge {
  background: rgba(22, 163, 74, 0.14);
  color: var(--color-success, #15803d);
}

.readiness-overall.is-partial,
.readiness-item.is-warn .readiness-badge,
.readiness-item.is-mock .readiness-badge {
  background: rgba(217, 119, 6, 0.14);
  color: var(--color-warning, #b45309);
}

.readiness-overall.is-degraded,
.readiness-item.is-down .readiness-badge {
  background: rgba(220, 38, 38, 0.14);
  color: var(--color-danger, #b91c1c);
}

.readiness-refresh-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 34px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.18);
  background: var(--color-surface-hover);
  color: var(--color-text);
  font-size: 0.8rem;
  font-weight: 700;
  cursor: pointer;
}

.readiness-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 12px;
}

.readiness-item {
  display: grid;
  gap: 8px;
  padding: 12px;
  border-radius: var(--radius-md);
  background: var(--color-surface-hover);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
}

.readiness-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.readiness-item__top strong {
  font-size: 0.86rem;
  color: var(--color-text);
}

.readiness-item__summary {
  margin: 0;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
  line-height: 1.45;
}

.readiness-item__hint {
  margin: 0;
  font-size: 0.75rem;
  color: var(--color-text-muted);
}

.readiness-item__latency {
  font-size: 0.75rem;
  color: var(--color-text-muted);
}

.readiness-error {
  padding: 12px;
  border-radius: 8px;
  background: rgba(220, 38, 38, 0.08);
  color: var(--color-danger, #b91c1c);
  font-size: 0.82rem;
}

.is-spinning {
  animation: readiness-spin 1s linear infinite;
}

@keyframes readiness-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
