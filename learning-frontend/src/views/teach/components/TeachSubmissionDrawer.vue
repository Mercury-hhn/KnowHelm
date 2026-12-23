<template>
  <el-drawer
    v-model="visible"
    :title="t('teach.widgets.submissionDrawer.title')"
    size="520px"
    @close="$emit('close')"
  >
    <div v-if="submission" class="submission-detail">
      <div class="submission-student">
        <div class="teach-widget__media submission-avatar">
          {{ submission.studentName?.charAt(0) || "S" }}
        </div>
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{
            submission.studentName
          }}</strong>
          <span class="teach-widget__secondary">
            {{
              t("teach.widgets.submissionDrawer.submittedAt", {
                time: submission.submitTime,
              })
            }}
          </span>
        </div>
      </div>

      <section class="teach-widget__item submission-block">
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{
            t("teach.widgets.submissionDrawer.sections.content")
          }}</strong>
          <p class="teach-widget__secondary">
            {{
              submission.content ||
              t("teach.widgets.submissionDrawer.emptyContent")
            }}
          </p>
        </div>
      </section>

      <section class="teach-widget__item submission-block">
        <div class="teach-widget__body">
          <strong class="teach-widget__primary">{{
            t("teach.widgets.submissionDrawer.sections.score")
          }}</strong>
          <div class="grading-controls">
            <el-input-number
              v-model="score"
              :aria-label="t('teach.widgets.submissionDrawer.sections.score')"
              :min="0"
              :max="100"
            />
            <el-input
              v-model="feedback"
              type="textarea"
              :rows="3"
              :placeholder="
                t('teach.widgets.submissionDrawer.feedbackPlaceholder')
              "
            />
            <el-button type="primary" @click="handleGrade">
              {{ t("teach.widgets.submissionDrawer.actions.submitScore") }}
            </el-button>
          </div>
        </div>
      </section>
    </div>
  </el-drawer>
</template>

<script setup>
import { ref, watch } from "vue";
import { useI18n } from "vue-i18n";

const props = defineProps({
  modelValue: Boolean,
  submission: Object,
});

const emit = defineEmits(["update:modelValue", "close", "grade"]);
const { t } = useI18n();

const visible = ref(props.modelValue);
const score = ref(0);
const feedback = ref("");

watch(
  () => props.modelValue,
  (value) => {
    visible.value = value;
  },
);

watch(visible, (value) => {
  emit("update:modelValue", value);
});

const handleGrade = () => {
  emit("grade", { score: score.value, feedback: feedback.value });
};
</script>

<style scoped>
.submission-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 8px;
}

.submission-student {
  display: flex;
  align-items: center;
  gap: 14px;
}

.submission-avatar {
  width: 56px;
  height: 56px;
}

.submission-block {
  align-items: stretch;
}

.grading-controls {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 12px;
}
</style>
