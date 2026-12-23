<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.resourceManager.title")
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.resourcePanel.title") }}
        </h3>
      </div>
      <el-button
        class="teach-widget__action-btn"
        type="primary"
        @click="$emit('upload')"
      >
        {{ t("teach.widgets.resourcePanel.actions.upload") }}
      </el-button>
    </header>

    <div v-if="resources.length" class="teach-widget__list">
      <article
        v-for="resource in resources"
        :key="resource.id"
        class="teach-widget__item"
      >
        <div class="teach-widget__media">
          <FileText :size="18" />
        </div>
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{ resource.name }}</strong>
          <span class="teach-widget__secondary">{{ resource.size }}</span>
        </div>
        <el-button
          class="teach-widget__secondary-btn"
          plain
          type="primary"
          @click="$emit('download', resource)"
        >
          {{ t("teach.widgets.resourcePanel.actions.download") }}
        </el-button>
      </article>
    </div>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.resourcePanel.empty") }}
    </div>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";
import { FileText } from "lucide-vue-next";

defineProps({
  resources: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["upload", "download"]);

const { t } = useI18n();
</script>
