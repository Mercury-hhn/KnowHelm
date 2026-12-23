<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.courseManager.sections.count", { count: sections.length })
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.widgets.sectionPanel.title") }}
        </h3>
      </div>
      <el-button
        class="teach-widget__action-btn"
        type="primary"
        @click="$emit('add')"
      >
        {{ t("teach.widgets.sectionPanel.actions.add") }}
      </el-button>
    </header>

    <el-collapse v-if="sections.length" v-model="activeSection">
      <el-collapse-item
        v-for="section in sections"
        :key="section.id"
        :name="section.id"
      >
        <template #title>
          <span class="section-title">{{ section.title }}</span>
        </template>
        <div class="section-actions">
          <el-button
            class="teach-widget__secondary-btn"
            plain
            type="primary"
            @click="$emit('edit', section)"
          >
            {{ t("teach.widgets.sectionPanel.actions.edit") }}
          </el-button>
          <el-button
            class="teach-widget__secondary-btn"
            plain
            type="danger"
            @click="$emit('delete', section)"
          >
            {{ t("teach.widgets.sectionPanel.actions.delete") }}
          </el-button>
        </div>
      </el-collapse-item>
    </el-collapse>

    <div v-else class="teach-widget__empty">
      {{ t("teach.widgets.sectionPanel.empty") }}
    </div>
  </section>
</template>

<script setup>
import { ref } from "vue";
import { useI18n } from "vue-i18n";

defineProps({
  sections: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["add", "edit", "delete"]);

const { t } = useI18n();
const activeSection = ref([]);
</script>

<style scoped>
.section-title {
  font-weight: 600;
}

.section-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 12px;
}
</style>
