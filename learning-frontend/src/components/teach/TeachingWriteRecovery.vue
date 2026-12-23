<template>
  <section
    v-if="records.length || journalError"
    class="teaching-write-recovery"
    data-testid="teaching-write-recovery"
    :aria-label="t('teachingWrites.title')"
  >
    <h2>{{ t("teachingWrites.title") }}</h2>
    <p>{{ t("teachingWrites.description") }}</p>
    <p v-if="journalError" role="alert">{{ journalError }}</p>
    <p v-if="persistenceWarning" role="alert">{{ persistenceWarning }}</p>
    <button v-if="journalError" type="button" @click="reload(true)">
      {{ t("teachingWrites.check") }}
    </button>
    <article
      v-for="record in records"
      :key="record.requestKey"
      :data-request-key="record.requestKey"
      :data-state="record.state"
      :aria-busy="busyKey === record.requestKey"
    >
      <strong>{{ t(`teachingWrites.operations.${record.operation}`) }}</strong>
      <span class="write-time">{{
        new Date(record.createdAt).toLocaleString()
      }}</span>
      <p
        v-if="record.state === 'COMPLETED'"
        role="status"
        :data-result-id="record.resultId"
      >
        {{ t("teachingWrites.completed", { id: record.resultId }) }}
      </p>
      <p
        v-else-if="record.state === 'RESULT_DELETED'"
        role="status"
        :data-result-id="record.resultId"
      >
        {{ t("teachingWrites.deleted", { id: record.resultId }) }}
      </p>
      <p v-else role="status">
        {{
          t(
            record.rejection
              ? "teachingWrites.rejected"
              : "teachingWrites.unconfirmed",
          )
        }}
      </p>
      <p v-if="errors[record.requestKey]" role="alert">
        {{ errors[record.requestKey] }}
      </p>
      <div class="write-actions">
        <button type="button" :aria-disabled="!!busyKey" @click="check(record)">
          {{ t("teachingWrites.check") }}
        </button>
        <template v-if="record.state === 'UNCONFIRMED'">
          <div v-if="record.fileMetadata" class="write-file">
            <p :id="`write-file-${record.requestKey}`">
              {{
                t("teachingWrites.selectFile", {
                  name: record.fileMetadata.name,
                })
              }}
            </p>
            <button
              type="button"
              :aria-disabled="!!busyKey"
              :aria-describedby="`write-file-${record.requestKey}`"
              @click="chooseFile(record.requestKey)"
            >
              {{ t("teachingWrites.chooseOriginal") }}
            </button>
            <input
              :ref="(node) => setFileInput(record.requestKey, node)"
              type="file"
              hidden
              :aria-label="t('teachingWrites.chooseOriginal')"
              :disabled="!!busyKey"
              @change="selectFile(record, $event)"
            />
          </div>
          <button
            v-else
            type="button"
            :aria-disabled="!!busyKey"
            @click="retry(record)"
          >
            {{ t("teachingWrites.retry") }}
          </button>
        </template>
        <button
          v-if="
            record.state !== 'UNCONFIRMED' ||
            (record.rejection &&
              !record.attempted &&
              !errors[record.requestKey])
          "
          type="button"
          :disabled="!!busyKey || !!record.persistenceFailed"
          @click="dismiss(record)"
        >
          {{ t("teachingWrites.acknowledge") }}
        </button>
      </div>
    </article>
  </section>
</template>

<script setup>
import { onBeforeUnmount, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";
import {
  dismissTeachingWrite,
  listTeachingWrites,
  readTeachingWrite,
  sendTeachingWrite,
  teachingWriteErrorKey,
  teachingWritesEvent,
} from "@/utils/teachingWrites";

const props = defineProps({
  operations: { type: Array, required: true },
  courseId: { type: [Number, String], default: null },
});
const emit = defineEmits(["changed", "recovered"]);
const auth = useAuthStore();
const { t } = useI18n();
const records = ref([]);
const journalError = ref("");
const persistenceWarning = ref("");
const observedResults = new Map();
const fileInputs = new Map();
const errors = reactive({});
const busyKey = ref(null);
let epoch = 0;
let disposed = false;
let controller = null;
const actorId = () => String(auth.profile?.id ?? "");
const current = (version, id) =>
  !disposed && version === epoch && actorId() === id;

const loadLocal = () => {
  try {
    records.value = listTeachingWrites(actorId(), {
      operations: props.operations,
      courseId: props.courseId,
    }).map((record) =>
      observedResults.has(record.requestKey)
        ? {
            ...record,
            ...observedResults.get(record.requestKey),
            persistenceFailed: true,
          }
        : record,
    );
    journalError.value = "";
    emit("changed", records.value);
    return true;
  } catch (error) {
    records.value = [];
    journalError.value = t(teachingWriteErrorKey(error));
    return false;
  }
};
const check = async (record) => {
  if (busyKey.value) return;
  const version = epoch;
  const id = actorId();
  busyKey.value = record.requestKey;
  controller = new window.AbortController();
  delete errors[record.requestKey];
  try {
    const receipt = await readTeachingWrite(record, {
      signal: controller.signal,
    });
    if (!current(version, id)) return;
    observedResults.delete(record.requestKey);
    if (!observedResults.size) persistenceWarning.value = "";
    loadLocal();
    if (receipt.state !== "UNCONFIRMED") emit("recovered", receipt, record);
  } catch (error) {
    if (current(version, id))
      errors[record.requestKey] = t(teachingWriteErrorKey(error));
  } finally {
    if (current(version, id)) busyKey.value = null;
  }
};
const reload = async (readback = false) => {
  if (!loadLocal() || !readback) return;
  const version = epoch;
  const id = actorId();
  for (const record of [...records.value]) {
    if (!current(version, id)) return;
    if (record.state === "UNCONFIRMED") await check(record);
  }
};
const retry = async (record, file = null) => {
  if (busyKey.value) return;
  const version = epoch;
  const id = actorId();
  busyKey.value = record.requestKey;
  controller = new window.AbortController();
  delete errors[record.requestKey];
  try {
    const result = await sendTeachingWrite(record, {
      file,
      signal: controller.signal,
    });
    if (!current(version, id)) return;
    loadLocal();
    emit(
      "recovered",
      {
        requestKey: record.requestKey,
        state: "COMPLETED",
        operation: record.operation,
        resultKind: records.value.find(
          (item) => item.requestKey === record.requestKey,
        )?.resultKind,
        resultId: result.id,
      },
      record,
    );
  } catch (error) {
    if (current(version, id)) {
      loadLocal();
      errors[record.requestKey] = t(teachingWriteErrorKey(error));
    }
  } finally {
    if (current(version, id)) busyKey.value = null;
  }
};
const selectFile = async (record, event) => {
  const file = event.target.files?.[0];
  event.target.value = "";
  if (file) await retry(record, file);
};
const setFileInput = (key, node) => {
  if (node) fileInputs.set(key, node);
  else fileInputs.delete(key);
};
const chooseFile = (key) => {
  if (!busyKey.value) fileInputs.get(key)?.click();
};
const dismiss = (record) => {
  try {
    dismissTeachingWrite(record);
    loadLocal();
  } catch (error) {
    errors[record.requestKey] = t(teachingWriteErrorKey(error));
  }
};
const changed = (event) => {
  if (event.detail?.actorId === actorId()) {
    if (event.detail.confirmedReceipt) {
      const receipt = event.detail.confirmedReceipt;
      observedResults.set(receipt.requestKey, receipt);
      persistenceWarning.value = t("teachingWrites.errors.storageAfterSuccess");
    }
    loadLocal();
  }
};
window.addEventListener(teachingWritesEvent, changed);
watch(
  [
    () => auth.accountRevision,
    actorId,
    () => props.operations.join(","),
    () => props.courseId,
  ],
  () => {
    epoch += 1;
    controller?.abort();
    busyKey.value = null;
    records.value = [];
    observedResults.clear();
    persistenceWarning.value = "";
    for (const key of Object.keys(errors)) delete errors[key];
    if (actorId()) void reload(true);
  },
  { immediate: true, flush: "sync" },
);
onBeforeUnmount(() => {
  disposed = true;
  epoch += 1;
  controller?.abort();
  window.removeEventListener(teachingWritesEvent, changed);
  fileInputs.clear();
});
</script>

<style scoped>
.teaching-write-recovery {
  margin: 1rem 0;
  padding: 1rem;
  border: 1px solid var(--color-border, #94a3b8);
  border-radius: 0.75rem;
  color: var(--color-text, inherit);
  background: var(--color-surface, transparent);
  overflow-wrap: anywhere;
}
h2 {
  margin: 0 0 0.5rem;
  font-size: 1.125rem;
}
p,
strong,
.write-time,
button,
label,
input {
  font-size: 0.9375rem;
  line-height: 1.6;
}
article {
  margin-top: 0.75rem;
  padding-top: 0.75rem;
  border-top: 1px solid var(--color-border, #94a3b8);
}
.write-time {
  display: block;
}
.write-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  align-items: center;
}
button {
  min-height: 2.75rem;
  padding: 0.5rem 0.75rem;
  border: 1px solid currentColor;
  border-radius: 0.375rem;
  background: transparent;
  color: inherit;
  cursor: pointer;
}
button:focus-visible,
input:focus-visible {
  outline: 2px solid var(--color-primary, currentColor);
  outline-offset: 2px;
}
button:disabled,
button[aria-disabled="true"] {
  opacity: 0.65;
  cursor: wait;
}
.write-file {
  display: grid;
  gap: 0.25rem;
  max-width: 100%;
}
input {
  max-width: 100%;
  min-height: 2.75rem;
}
@media (forced-colors: active) {
  button:focus-visible,
  input:focus-visible {
    outline-color: Highlight;
  }
}
</style>
