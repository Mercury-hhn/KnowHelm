<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.assignmentBoard.hero.teacherKicker")
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.assignmentsPanel.title") }}
        </h3>
      </div>
      <el-button
        class="teach-widget__action-btn"
        type="primary"
        @click="$emit('create')"
      >
        {{ t("teach.widgets.assignmentsPanel.actions.create") }}
      </el-button>
    </header>

    <div v-if="assignments.length" class="teach-widget__list">
      <article
        v-for="assignment in assignments"
        :key="assignment.id"
        class="teach-widget__item"
      >
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{ assignment.title }}</strong>
          <span class="teach-widget__secondary">
            {{
              t("teach.widgets.assignmentsPanel.submissionCount", {
                count: assignment.submissionCount || 0,
              })
            }}
          </span>
        </div>
        <el-button
          class="teach-widget__secondary-btn"
          plain
          type="primary"
          @click="$emit('grade', assignment)"
        >
          {{ t("teach.widgets.assignmentsPanel.actions.grade") }}
        </el-button>
      </article>
    </div>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.assignmentsPanel.empty") }}
    </div>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";

defineProps({
  assignments: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["create", "grade"]);

const { t } = useI18n();
</script>
