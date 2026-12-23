<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.courseManager.title")
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.coursePanel.title") }}
        </h3>
      </div>
      <el-button
        class="teach-widget__action-btn"
        type="primary"
        @click="$emit('create')"
      >
        {{ t("teach.widgets.coursePanel.actions.create") }}
      </el-button>
    </header>

    <div v-if="courses.length" class="teach-widget__list">
      <button
        v-for="course in courses"
        :key="course.id"
        type="button"
        class="teach-widget__item teach-widget__item--button"
        :aria-label="
          t('teach.widgets.coursePanel.actions.select', { title: course.title })
        "
        @click="$emit('select', course)"
      >
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{ course.title }}</strong>
          <span class="teach-widget__secondary">
            {{
              t("teach.widgets.coursePanel.studentCount", {
                count: course.enrollCount || 0,
              })
            }}
          </span>
        </div>
        <ChevronRight :size="18" class="course-arrow" />
      </button>
    </div>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.coursePanel.empty") }}
    </div>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";
import { ChevronRight } from "lucide-vue-next";

defineProps({
  courses: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["create", "select"]);

const { t } = useI18n();
</script>

<style scoped>
.course-arrow {
  color: var(--color-text-muted);
  flex-shrink: 0;
}
</style>
