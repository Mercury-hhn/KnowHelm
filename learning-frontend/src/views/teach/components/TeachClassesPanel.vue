<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.classroomPage.hero.teacherKicker")
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.classesPanel.title") }}
        </h3>
      </div>
      <el-button
        class="teach-widget__action-btn"
        type="primary"
        @click="$emit('create')"
      >
        {{ t("teach.widgets.classesPanel.actions.create") }}
      </el-button>
    </header>

    <div v-if="classes.length" class="teach-widget__list">
      <article
        v-for="classroom in classes"
        :key="classroom.id"
        class="teach-widget__item"
      >
        <div class="teach-widget__media">
          {{ classroom.name?.charAt(0) || "#" }}
        </div>
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{ classroom.name }}</strong>
          <span class="teach-widget__secondary">
            {{
              t("teach.widgets.classesPanel.memberCount", {
                count: classroom.memberCount || 0,
              })
            }}
          </span>
        </div>
        <el-button
          class="teach-widget__secondary-btn"
          plain
          type="primary"
          @click="$emit('manage', classroom)"
        >
          {{ t("teach.widgets.classesPanel.actions.manage") }}
        </el-button>
      </article>
    </div>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.classesPanel.empty") }}
    </div>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";

defineProps({
  classes: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["create", "manage"]);

const { t } = useI18n();
</script>
