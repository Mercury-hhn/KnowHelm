<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.members.title")
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.memberPanel.title") }}
        </h3>
      </div>
      <el-button
        class="teach-widget__secondary-btn"
        plain
        type="primary"
        @click="$emit('invite')"
      >
        {{ t("teach.widgets.memberPanel.actions.invite") }}
      </el-button>
    </header>

    <div v-if="members.length" class="teach-widget__list">
      <article
        v-for="member in members"
        :key="member.id"
        class="teach-widget__item"
      >
        <div class="teach-widget__media">
          {{ member.nickname?.charAt(0) || "U" }}
        </div>
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{
            member.nickname || member.username
          }}</strong>
          <span class="teach-widget__secondary">
            {{
              member.role === "TEACHER"
                ? t("teach.widgets.memberPanel.roles.teacher")
                : t("teach.widgets.memberPanel.roles.student")
            }}
          </span>
        </div>
        <button
          type="button"
          class="teach-widget__text-action is-danger"
          @click="$emit('remove', member)"
        >
          {{ t("teach.widgets.memberPanel.actions.remove") }}
        </button>
      </article>
    </div>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.memberPanel.empty") }}
    </div>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";

defineProps({
  members: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["invite", "remove"]);

const { t } = useI18n();
</script>
