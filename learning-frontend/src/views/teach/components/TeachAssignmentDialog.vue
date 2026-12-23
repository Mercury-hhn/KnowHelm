<template>
  <el-dialog
    v-model="visible"
    :title="t('teach.widgets.assignmentDialog.title')"
    width="600px"
    @close="$emit('close')"
  >
    <el-form :model="form" label-position="top">
      <el-form-item
        :label="t('teach.widgets.assignmentDialog.fields.title')"
        required
      >
        <el-input
          v-model="form.title"
          :placeholder="t('teach.widgets.assignmentDialog.fields.title')"
        />
      </el-form-item>
      <el-form-item
        :label="t('teach.widgets.assignmentDialog.fields.description')"
      >
        <el-input
          v-model="form.description"
          :placeholder="t('teach.widgets.assignmentDialog.fields.description')"
          type="textarea"
          :rows="3"
        />
      </el-form-item>
      <el-form-item
        :label="t('teach.widgets.assignmentDialog.fields.deadline')"
      >
        <el-date-picker
          v-model="form.deadline"
          :placeholder="t('teach.widgets.assignmentDialog.fields.deadline')"
          type="datetime"
          class="dialog-control"
        />
      </el-form-item>
      <el-form-item
        :label="t('teach.widgets.assignmentDialog.fields.totalScore')"
      >
        <el-input-number
          v-model="form.totalScore"
          :aria-label="t('teach.widgets.assignmentDialog.fields.totalScore')"
          :min="0"
          :max="100"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="$emit('close')">{{
        t("teach.widgets.assignmentDialog.actions.cancel")
      }}</el-button>
      <el-button type="primary" @click="handleSubmit" :loading="loading">
        {{ t("teach.widgets.assignmentDialog.actions.save") }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";

const props = defineProps({
  modelValue: Boolean,
  assignment: Object,
});

const emit = defineEmits(["update:modelValue", "close", "submit"]);
const { t } = useI18n();

const visible = ref(props.modelValue);
const loading = ref(false);
const form = reactive({
  title: "",
  description: "",
  deadline: null,
  totalScore: 100,
});

watch(
  () => props.modelValue,
  (value) => {
    visible.value = value;
  },
);

watch(visible, (value) => {
  emit("update:modelValue", value);
});

watch(
  () => props.assignment,
  (assignment) => {
    Object.assign(form, {
      title: "",
      description: "",
      deadline: null,
      totalScore: 100,
      ...(assignment || {}),
    });
  },
  { immediate: true },
);

const handleSubmit = () => {
  emit("submit", { ...form });
};
</script>

<style scoped>
.dialog-control {
  width: 100%;
}
</style>
