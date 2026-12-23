<template>
  <el-dialog
    v-model="visible"
    :title="title || t('common.bulkImport.title')"
    width="560px"
    :close-on-click-modal="false"
    @close="handleClose"
  >
    <div class="bulk-import">
      <div class="bi-step" v-if="step === 'upload'">
        <div class="bi-info">
          <Info :size="16" />
          <span>{{ t("common.bulkImport.hint") }}</span>
        </div>

        <button
          type="button"
          class="template-link"
          :disabled="downloadingTemplate"
          @click="downloadTemplate"
          v-if="templateUrl"
        >
          <Download :size="14" /> {{ t("common.bulkImport.downloadTemplate") }}
        </button>

        <button
          type="button"
          class="drop-zone"
          :class="{ hover: dragHover }"
          :aria-label="t('common.bulkImport.dropAria')"
          @dragover.prevent="dragHover = true"
          @dragleave.prevent="dragHover = false"
          @drop.prevent="onDrop"
          @click="triggerInput"
        >
          <UploadCloud :size="36" />
          <p v-if="!selectedFile">{{ t("common.bulkImport.dropText") }}</p>
          <p v-else class="selected-name">{{ selectedFile.name }}</p>
        </button>
        <input
          ref="fileInput"
          type="file"
          accept=".xlsx,.xls"
          class="hidden-file-input"
          @change="onPick"
        />

        <div class="bi-actions">
          <el-button @click="handleClose">{{ t("common.cancel") }}</el-button>
          <el-button
            type="primary"
            :disabled="!selectedFile"
            :loading="submitting"
            @click="submit"
          >
            {{ t("common.bulkImport.start") }}
          </el-button>
        </div>
      </div>

      <div class="bi-step" v-else-if="step === 'result'">
        <div class="result-header">
          <div class="result-stat">
            <strong>{{ result.total }}</strong>
            <span>{{ t("common.bulkImport.totalRows") }}</span>
          </div>
          <div class="result-stat success">
            <strong>{{ result.success }}</strong>
            <span>{{ t("common.bulkImport.successRows") }}</span>
          </div>
          <div class="result-stat fail">
            <strong>{{ result.failed?.length || 0 }}</strong>
            <span>{{ t("common.bulkImport.failedRows") }}</span>
          </div>
        </div>

        <div v-if="result.failed && result.failed.length" class="result-table">
          <div class="result-title">
            {{ t("common.bulkImport.failedDetail") }}
          </div>
          <el-table :data="result.failed" border size="small" max-height="280">
            <el-table-column
              prop="row"
              :label="t('common.bulkImport.rowNumber')"
              width="80"
            />
            <el-table-column
              prop="reason"
              :label="t('common.bulkImport.reason')"
            />
          </el-table>
        </div>

        <div class="bi-actions">
          <el-button @click="reset">{{
            t("common.bulkImport.importAgain")
          }}</el-button>
          <el-button type="primary" @click="handleClose">{{
            t("common.bulkImport.done")
          }}</el-button>
        </div>
      </div>
    </div>
  </el-dialog>
</template>

<script setup>
import { ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { ElMessage } from "element-plus";
import { Info, Download, UploadCloud } from "lucide-vue-next";
import http from "@/api/http";

const props = defineProps({
  modelValue: Boolean,
  title: { type: String, default: "" },
  uploadUrl: { type: String, required: true },
  templateUrl: { type: String, default: "" },
});
const emit = defineEmits(["update:modelValue", "imported"]);
const { t } = useI18n();

const visible = ref(props.modelValue);
const step = ref("upload");
const selectedFile = ref(null);
const submitting = ref(false);
const downloadingTemplate = ref(false);
const result = ref({ total: 0, success: 0, failed: [] });
const dragHover = ref(false);
const fileInput = ref(null);

watch(
  () => props.modelValue,
  (v) => {
    visible.value = v;
    if (v) reset();
  },
);
watch(visible, (v) => {
  emit("update:modelValue", v);
});

const triggerInput = () => fileInput.value?.click();

const resolveTemplateFilename = (url, contentDisposition) => {
  if (contentDisposition) {
    const utf8Match = contentDisposition.match(/filename\*=UTF-8''([^;]+)/i);
    if (utf8Match?.[1]) {
      try {
        return decodeURIComponent(utf8Match[1]);
      } catch {
        // fallback below
      }
    }
    const plainMatch = contentDisposition.match(/filename="?([^";]+)"?/i);
    if (plainMatch?.[1]) return plainMatch[1];
  }
  const cleanPath = String(url || "").split("?")[0];
  const lastSegment = cleanPath.split("/").filter(Boolean).pop();
  return lastSegment || "template.xlsx";
};

const downloadTemplate = async () => {
  if (!props.templateUrl || downloadingTemplate.value) return;
  downloadingTemplate.value = true;
  let objectUrl = null;
  try {
    const response = await http.get(props.templateUrl, {
      responseType: "blob",
      silentHttpError: true,
    });
    const blob = new Blob([response.data], {
      type:
        response.headers?.["content-type"] ||
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    });
    const filename = resolveTemplateFilename(
      props.templateUrl,
      response.headers?.["content-disposition"],
    );
    objectUrl = window.URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = objectUrl;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
  } catch (err) {
    ElMessage.error(
      err?.response?.data?.msg ||
        err?.response?.data?.message ||
        t("common.errors.requestFailed"),
    );
  } finally {
    if (objectUrl) window.URL.revokeObjectURL(objectUrl);
    downloadingTemplate.value = false;
  }
};

const onPick = (e) => {
  const file = e.target.files?.[0];
  if (file) selectedFile.value = file;
};

const onDrop = (e) => {
  dragHover.value = false;
  const file = e.dataTransfer.files?.[0];
  if (file) selectedFile.value = file;
};

const submit = async () => {
  if (!selectedFile.value) return;
  const form = new FormData();
  form.append("file", selectedFile.value);
  try {
    submitting.value = true;
    const { data } = await http.post(props.uploadUrl, form, {
      headers: { "Content-Type": "multipart/form-data" },
    });
    result.value = data?.data || { total: 0, success: 0, failed: [] };
    step.value = "result";
    if (result.value.success > 0) {
      ElMessage.success(
        t("common.bulkImport.successMessage", { count: result.value.success }),
      );
      emit("imported", result.value);
    }
  } catch (err) {
    ElMessage.error(
      err?.response?.data?.msg ||
        err?.response?.data?.message ||
        err?.message ||
        t("common.bulkImport.failedMessage"),
    );
  } finally {
    submitting.value = false;
  }
};

const reset = () => {
  step.value = "upload";
  selectedFile.value = null;
  result.value = { total: 0, success: 0, failed: [] };
  if (fileInput.value) fileInput.value.value = "";
};

const handleClose = () => {
  visible.value = false;
};
</script>

<style scoped>
.bulk-import {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.bi-info {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  background: var(--color-primary-soft);
  border: 1px solid rgba(var(--color-primary-rgb), 0.2);
  color: var(--color-primary);
  border-radius: var(--radius-md);
  font-size: 0.8125rem;
}

.template-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--color-primary);
  font-size: 0.8125rem;
  font-weight: 600;
  text-decoration: none;
  align-self: flex-start;
  background: transparent;
  border: none;
  padding: 0;
  cursor: pointer;
}

.template-link:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.template-link:hover {
  text-decoration: underline;
}

.drop-zone {
  border: 1.5px dashed var(--border-strong);
  border-radius: var(--radius-card);
  padding: 32px;
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  background: var(--surface-2);
  color: var(--text-secondary);
  cursor: pointer;
  transition:
    border-color var(--transition-fast),
    background-color var(--transition-fast),
    color var(--transition-fast);
}

.hidden-file-input {
  display: none;
}

.drop-zone:hover,
.drop-zone.hover {
  border-color: var(--color-primary);
  background: var(--color-primary-soft);
  color: var(--color-primary);
}

.selected-name {
  font-weight: 600;
  color: var(--color-primary);
}

.bi-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.result-header {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
}

.result-stat {
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  padding: 16px;
  text-align: center;
}

.result-stat strong {
  display: block;
  font-family: var(--font-serif);
  font-variant-numeric: tabular-nums;
  font-size: 1.5rem;
  font-weight: 600;
  color: var(--text-primary);
}

.result-stat span {
  font-size: 0.75rem;
  color: var(--text-secondary);
}

.result-stat.success strong {
  color: var(--color-success);
}

.result-stat.fail strong {
  color: var(--color-seal);
}

.result-title {
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 8px;
}
</style>
