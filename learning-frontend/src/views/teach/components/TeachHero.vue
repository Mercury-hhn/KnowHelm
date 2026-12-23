<template>
  <section class="teach-widget teach-hero">
    <div class="teach-hero__copy">
      <span class="teach-widget__eyebrow">{{
        t("teach.dashboard.hero.kicker")
      }}</span>
      <h1 class="teach-hero__title">
        {{ greeting }}，{{ resolvedDisplayName }}
      </h1>
      <p class="teach-widget__subtitle">
        {{ t("teach.widgets.hero.subtitle") }}
      </p>
    </div>

    <div class="teach-hero__stats" v-if="stats.length">
      <article v-for="stat in stats" :key="stat.label" class="teach-hero__stat">
        <strong>{{ stat.value }}</strong>
        <span>{{ stat.label }}</span>
      </article>
    </div>
  </section>
</template>

<script setup>
import { computed } from "vue";
import { useI18n } from "vue-i18n";

const props = defineProps({
  displayName: {
    type: String,
    default: "",
  },
  stats: {
    type: Array,
    default: () => [],
  },
});

const { t } = useI18n();

const resolvedDisplayName = computed(
  () => props.displayName || t("teach.widgets.hero.defaultName"),
);

const greeting = computed(() => {
  const hour = new Date().getHours();
  if (hour < 12) return t("teach.widgets.hero.greeting.morning");
  if (hour < 18) return t("teach.widgets.hero.greeting.afternoon");
  return t("teach.widgets.hero.greeting.evening");
});
</script>

<style scoped>
.teach-hero {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(0, 1fr);
  gap: 20px;
  padding: 24px 28px;
  border-radius: var(--radius-card);
  background: var(--surface-1);
  border: 1px solid var(--border-default);
  box-shadow: var(--shadow-1);
  color: var(--text-primary);
}

.teach-hero__title {
  margin: 8px 0 0;
  font-family: var(--font-serif);
  font-size: 1.75rem;
  font-weight: 600;
  letter-spacing: -0.015em;
  line-height: 1.25;
  text-wrap: balance;
  color: var(--text-primary);
}

.teach-hero :deep(.teach-widget__eyebrow) {
  color: var(--color-seal);
  font-size: var(--font-size-2xs);
  font-weight: 600;
}

.teach-hero :deep(.teach-widget__subtitle) {
  color: var(--text-secondary);
}

.teach-hero__stats {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(120px, 1fr));
  gap: 12px;
}

.teach-hero__stat {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 14px 16px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
}

.teach-hero__stat strong {
  font-family: var(--font-serif);
  font-variant-numeric: tabular-nums;
  font-size: 1.4rem;
  font-weight: 600;
  color: var(--text-primary);
}

.teach-hero__stat span {
  font-size: 0.8125rem;
  color: var(--text-secondary);
}

@media (max-width: 768px) {
  .teach-hero {
    grid-template-columns: 1fr;
    padding: 20px;
  }
}
</style>
