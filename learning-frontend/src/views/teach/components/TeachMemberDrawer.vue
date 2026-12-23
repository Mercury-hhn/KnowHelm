<template>
  <el-drawer
    v-model="visible"
    :title="t('teach.widgets.memberDrawer.title')"
    size="420px"
    @close="$emit('close')"
  >
    <div v-if="member" class="member-detail">
      <div class="member-header">
        <div class="teach-widget__media member-avatar">
          {{ member.nickname?.charAt(0) || "U" }}
        </div>
        <div class="member-header__body">
          <h3>{{ member.nickname || member.username }}</h3>
          <p>{{ member.email || t("teach.common.unset") }}</p>
        </div>
      </div>

      <div class="member-stats">
        <article class="teach-widget__item">
          <div class="teach-widget__body">
            <strong class="teach-widget__primary">{{
              member.completedCount || 0
            }}</strong>
            <span class="teach-widget__secondary">{{
              t("teach.widgets.memberDrawer.stats.completed")
            }}</span>
          </div>
        </article>
        <article class="teach-widget__item">
          <div class="teach-widget__body">
            <strong class="teach-widget__primary">{{
              member.avgScore || "-"
            }}</strong>
            <span class="teach-widget__secondary">{{
              t("teach.widgets.memberDrawer.stats.averageScore")
            }}</span>
          </div>
        </article>
      </div>
    </div>
  </el-drawer>
</template>

<script setup>
import { ref, watch } from "vue";
import { useI18n } from "vue-i18n";

const props = defineProps({
  modelValue: Boolean,
  member: Object,
});

const emit = defineEmits(["update:modelValue", "close"]);
const { t } = useI18n();

const visible = ref(props.modelValue);

watch(
  () => props.modelValue,
  (value) => {
    visible.value = value;
  },
);

watch(visible, (value) => {
  emit("update:modelValue", value);
});
</script>

<style scoped>
.member-detail {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding: 8px;
}

.member-header {
  display: flex;
  align-items: center;
  gap: 14px;
}

.member-avatar {
  width: 56px;
  height: 56px;
}

.member-header__body h3 {
  margin: 0;
  font-size: 1.05rem;
}

.member-header__body p {
  margin: 6px 0 0;
  color: var(--color-text-secondary);
}

.member-stats {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
</style>
