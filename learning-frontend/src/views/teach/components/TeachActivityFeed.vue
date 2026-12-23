<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.activity.title")
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.activityFeed.title") }}
        </h3>
      </div>
    </header>

    <div v-if="activities.length" class="teach-widget__list">
      <article
        v-for="(item, index) in activities"
        :key="item.id || index"
        class="teach-widget__item"
      >
        <span class="feed-dot" :class="`is-${item.type || 'update'}`"></span>
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{ item.text }}</strong>
          <span class="teach-widget__secondary">{{ item.time }}</span>
        </div>
      </article>
    </div>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.activityFeed.empty") }}
    </div>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";

defineProps({
  activities: {
    type: Array,
    default: () => [],
  },
});

const { t } = useI18n();
</script>

<style scoped>
.feed-dot {
  width: 10px;
  height: 10px;
  margin-top: 6px;
  border-radius: 999px;
  flex-shrink: 0;
  background: rgba(var(--color-primary-rgb), 0.7);
  box-shadow: 0 0 0 4px rgba(var(--color-primary-rgb), 0.12);
}

.feed-dot.is-create {
  background: rgba(var(--color-success-rgb), 0.92);
  box-shadow: 0 0 0 4px rgba(var(--color-success-rgb), 0.12);
}

.feed-dot.is-delete {
  background: rgba(var(--color-danger-rgb), 0.92);
  box-shadow: 0 0 0 4px rgba(var(--color-danger-rgb), 0.12);
}
</style>
