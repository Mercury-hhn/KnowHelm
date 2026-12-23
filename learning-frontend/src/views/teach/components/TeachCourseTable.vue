<template>
  <section class="teach-widget">
    <header class="teach-widget__header">
      <div class="teach-widget__title-group">
        <span class="teach-widget__eyebrow">{{
          t("teach.courseManager.title")
        }}</span>
        <h3 class="teach-widget__title">
          {{ t("teach.courses.table.title") }}
        </h3>
      </div>
    </header>

    <el-table :data="courses" stripe>
      <el-table-column
        prop="title"
        :label="t('teach.widgets.courseTable.columns.title')"
        min-width="200"
      />
      <el-table-column
        prop="enrollCount"
        :label="t('teach.widgets.courseTable.columns.students')"
        width="100"
      />
      <el-table-column
        :label="t('teach.widgets.courseTable.columns.status')"
        width="100"
      >
        <template #default="{ row }">
          <el-tag
            :type="
              String(row.status).toUpperCase() === 'ACTIVE' ? 'success' : 'info'
            "
            size="small"
          >
            {{
              String(row.status).toUpperCase() === "ACTIVE"
                ? t("teach.widgets.courseTable.status.active")
                : t("teach.widgets.courseTable.status.draft")
            }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column
        :label="t('teach.widgets.courseTable.columns.actions')"
        width="160"
      >
        <template #default="{ row }">
          <button
            type="button"
            class="teach-widget__text-action"
            @click="$emit('edit', row)"
          >
            {{ t("teach.widgets.courseTable.actions.edit") }}
          </button>
          <button
            type="button"
            class="teach-widget__text-action is-danger"
            @click="$emit('delete', row)"
          >
            {{ t("teach.widgets.courseTable.actions.delete") }}
          </button>
        </template>
      </el-table-column>
    </el-table>
  </section>
</template>

<script setup>
import { useI18n } from "vue-i18n";

defineProps({
  courses: {
    type: Array,
    default: () => [],
  },
});

defineEmits(["edit", "delete"]);

const { t } = useI18n();
</script>
