<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.questionGenerator.header.title")
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.quizPanel.title") }}
        </h3>
      </div>
      <el-button
        class="teach-widget__action-btn"
        type="primary"
        @click="$emit('add')"
      >
        {{ t("teach.widgets.quizPanel.actions.add") }}
      </el-button>
    </header>

    <div v-if="questions.length" class="teach-widget__list">
      <article
        v-for="(question, index) in questions"
        :key="question.id || index"
        class="teach-widget__item"
      >
        <div class="teach-widget__media">{{ index + 1 }}</div>
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{ question.text }}</strong>
          <span class="teach-widget__secondary">{{
            getTypeLabel(question.type)
          }}</span>
        </div>
        <button
          type="button"
          class="teach-widget__text-action is-danger"
          @click="$emit('remove', index)"
        >
          {{ t("teach.widgets.quizPanel.actions.remove") }}
        </button>
      </article>
    </div>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.quizPanel.empty") }}
    </div>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";

defineProps({
  questions: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["add", "remove"]);

const { t } = useI18n();

const getTypeLabel = (type) => {
  switch (type) {
    case "choice":
      return t("teach.widgets.quizPanel.types.choice");
    case "truefalse":
      return t("teach.widgets.quizPanel.types.truefalse");
    case "short":
      return t("teach.widgets.quizPanel.types.short");
    default:
      return t("teach.widgets.quizPanel.types.fallback");
  }
};
</script>
