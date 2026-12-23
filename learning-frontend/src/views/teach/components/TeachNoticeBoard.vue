<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{ t("teach.notice.badge") }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.noticeBoard.title") }}
        </h3>
      </div>
      <el-button
        class="teach-widget__action-btn"
        type="primary"
        @click="$emit('create')"
      >
        {{ t("teach.widgets.noticeBoard.actions.create") }}
      </el-button>
    </header>

    <div v-if="notices.length" class="teach-widget__list">
      <article
        v-for="notice in notices"
        :key="notice.id"
        class="teach-widget__item notice-item"
      >
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{ notice.title }}</strong>
          <p class="teach-widget__secondary">{{ notice.content }}</p>
        </div>
        <span class="teach-widget__badge">{{ notice.time }}</span>
      </article>
    </div>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.noticeBoard.empty") }}
    </div>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";

defineProps({
  notices: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["create"]);

const { t } = useI18n();
</script>

<style scoped>
.notice-item {
  align-items: flex-start;
}
</style>
