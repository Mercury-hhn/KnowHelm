<template>
  <el-dialog
    v-model="visible"
    :title="t('teach.widgets.courseDialog.title')"
    width="600px"
    @close="$emit('close')"
  >
    <el-form :model="form" label-position="top">
      <el-form-item
        :label="t('teach.widgets.courseDialog.fields.title')"
        required
      >
        <el-input
          v-model="form.title"
          :placeholder="t('teach.widgets.courseDialog.fields.titlePlaceholder')"
        />
      </el-form-item>
      <el-form-item :label="t('teach.widgets.courseDialog.fields.description')">
        <el-input
          v-model="form.description"
          :placeholder="t('teach.widgets.courseDialog.fields.description')"
          type="textarea"
          :rows="3"
        />
      </el-form-item>
      <el-form-item :label="t('teach.widgets.courseDialog.fields.category')">
        <el-input
          v-model="form.category"
          :placeholder="
            t('teach.widgets.courseDialog.fields.categoryPlaceholder')
          "
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="$emit('close')">{{
        t("teach.widgets.courseDialog.actions.cancel")
      }}</el-button>
      <el-button type="primary" @click="handleSubmit" :loading="loading">
        {{ t("teach.widgets.courseDialog.actions.save") }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";

const props = defineProps({
  modelValue: Boolean,
  course: Object,
});

const emit = defineEmits(["update:modelValue", "close", "submit"]);
const { t } = useI18n();

const visible = ref(props.modelValue);
const loading = ref(false);
const form = reactive({
  title: "",
  description: "",
  category: "",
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
  () => props.course,
  (course) => {
    Object.assign(form, {
      title: "",
      description: "",
      category: "",
      ...(course || {}),
    });
  },
  { immediate: true },
);

const handleSubmit = () => {
  emit("submit", { ...form });
};
</script>
