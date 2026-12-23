<template>
  <section class="assistant-memory-panel" aria-live="polite">
    <header class="assistant-memory-panel__header">
      <div>
        <span class="assistant-memory-panel__eyebrow">{{
          t("assistant.workspace.memory.eyebrow")
        }}</span>
        <h3>{{ t("assistant.workspace.memory.title") }}</h3>
        <p>{{ t("assistant.workspace.memory.description") }}</p>
      </div>
      <button
        type="button"
        class="assistant-memory-panel__icon-btn"
        :aria-label="t('assistant.workspace.memory.refresh')"
        :disabled="loading || editPending"
        :title="t('assistant.workspace.memory.refresh')"
        @click="activeLayer === 'L1' ? $emit('refresh-traces') : $emit('refresh')"
      >
        <RefreshCw :size="16" />
      </button>
    </header>

    <div class="assistant-memory-panel__tabs" role="tablist">
      <button
        type="button"
        role="tab"
        class="assistant-memory-panel__tab"
        :class="{ 'is-active': activeLayer === 'L2' }"
        :aria-selected="activeLayer === 'L2'"
        @click="switchLayer('L2')"
      >
        {{ layerLabel("L2", "L2 核心事实") }}
      </button>
      <button
        type="button"
        role="tab"
        class="assistant-memory-panel__tab"
        :class="{ 'is-active': activeLayer === 'L3' }"
        :aria-selected="activeLayer === 'L3'"
        @click="switchLayer('L3')"
      >
        {{ layerLabel("L3", "L3 课程画像") }}
      </button>
      <button
        type="button"
        role="tab"
        class="assistant-memory-panel__tab"
        :class="{ 'is-active': activeLayer === 'L1' }"
        :aria-selected="activeLayer === 'L1'"
        @click="switchLayer('L1')"
      >
        {{ layerLabel("L1", "L1 证据轨迹") }}
      </button>
    </div>

    <div v-if="activeLayer !== 'L1'" class="assistant-memory-panel__filters">
      <label>
        <span>{{ t("assistant.workspace.memory.scopeLabel") }}</span>
        <select v-model="scopeModel" :disabled="editPending">
          <option value="COURSE" :disabled="!activeCourseId">
            {{ t("assistant.workspace.memory.scope.course") }}
          </option>
          <option value="ACCOUNT">
            {{ t("assistant.workspace.memory.scope.account") }}
          </option>
        </select>
      </label>
      <label>
        <span>{{ t("assistant.workspace.memory.statusLabel") }}</span>
        <select v-model="statusModel" :disabled="editPending">
          <option value="ALL">
            {{ t("assistant.workspace.memory.status.all") }}
          </option>
          <option value="SUGGESTION">
            {{ t("assistant.workspace.memory.status.suggestion") }}
          </option>
          <option value="ACTIVE">
            {{ t("assistant.workspace.memory.status.active") }}
          </option>
          <option value="DEACTIVATED">
            {{ t("assistant.workspace.memory.status.disabled") }}
          </option>
        </select>
      </label>
    </div>

    <div v-if="activeLayer === 'L3' && activeCourseId" class="assistant-memory-panel__l3-bar">
      <span>{{
        te("assistant.workspace.memory.layers.synthesizeHint")
          ? t("assistant.workspace.memory.layers.synthesizeHint")
          : "基于已确认的 L2 事实综合画像建议（需确认后生效）"
      }}</span>
      <button
        type="button"
        :disabled="synthesizeBusy || loading"
        @click="$emit('synthesize')"
      >
        <Sparkles :size="14" />
        <span>{{
          te("assistant.workspace.memory.layers.synthesizeAction")
            ? t("assistant.workspace.memory.layers.synthesizeAction")
            : "生成课程画像建议"
        }}</span>
      </button>
    </div>

    <p v-if="error" class="assistant-memory-panel__state is-error" role="alert">
      {{ t("assistant.workspace.memory.error") }}
    </p>
    <p
      v-else-if="successMessage"
      class="assistant-memory-panel__state is-success"
    >
      {{ successMessage }}
    </p>

    <AssistantMemoryTraceList
      v-if="activeLayer === 'L1'"
      :loading="l1Loading"
      :traces="l1Traces"
      @jump="$emit('jump-evidence', $event)"
    />

    <div
      v-else-if="loading && !memories.length"
      class="assistant-memory-panel__empty"
    >
      <LoaderCircle :size="22" />
      <strong>{{ t("assistant.workspace.memory.loading") }}</strong>
    </div>

    <div
      v-else-if="!visibleMemories.length"
      class="assistant-memory-panel__empty"
    >
      <Brain :size="24" />
      <strong>{{ t("assistant.workspace.memory.emptyTitle") }}</strong>
      <span>{{ t("assistant.workspace.memory.emptyDescription") }}</span>
    </div>

    <ol v-else class="assistant-memory-list">
      <li v-for="memory in visibleMemories" :key="memory.id">
        <article :class="`is-${memory.status.toLowerCase()}`">
          <header>
            <div>
              <strong>{{ memory.content }}</strong>
              <span>{{ scopeLabel(memory) }}</span>
            </div>
            <span class="assistant-memory-list__status">
              {{ statusLabel(memory.status) }}
            </span>
          </header>

          <form
            v-if="editingId === memory.id"
            class="assistant-memory-edit"
            :aria-busy="isBusy(memory)"
            @submit.prevent="submitEdit(memory)"
          >
            <label>
              <span>{{ t("assistant.workspace.memory.contentLabel") }}</span>
              <textarea
                v-model="editDraft.content"
                rows="4"
                maxlength="500"
                :disabled="isBusy(memory)"
                required
              />
            </label>
            <footer>
              <button
                type="button"
                :disabled="isBusy(memory)"
                @click="cancelEdit"
              >
                {{ t("assistant.workspace.memory.cancel") }}
              </button>
              <button
                type="submit"
                class="is-primary"
                :disabled="isBusy(memory) || !editDraft.content.trim()"
              >
                <LoaderCircle
                  v-if="isBusy(memory)"
                  :size="15"
                  class="is-spinning"
                />
                {{ t("assistant.workspace.memory.save") }}
              </button>
            </footer>
          </form>

          <template v-else>
            <dl>
              <div>
                <dt>{{ t("assistant.workspace.memory.source") }}</dt>
                <dd>{{ sourceLabel(memory) }}</dd>
              </div>
              <div>
                <dt>{{ t("assistant.workspace.memory.created") }}</dt>
                <dd>{{ formatDate(memory.createdAt) }}</dd>
              </div>
              <div>
                <dt>{{ t("assistant.workspace.memory.usage") }}</dt>
                <dd>
                  {{
                    t("assistant.workspace.memory.usageCount", {
                      count: memory.useCount || 0,
                    })
                  }}
                  ·
                  {{
                    memory.lastUsedAt
                      ? formatDate(memory.lastUsedAt)
                      : t("assistant.workspace.memory.neverUsed")
                  }}
                </dd>
              </div>
            </dl>
            <AssistantMemoryEvidenceDrawer
              :memory="memory"
              @jump="$emit('jump-evidence', $event)"
            />
          </template>

          <p
            v-if="itemErrors[memory.id]"
            class="assistant-memory-panel__state is-error"
            role="alert"
          >
            {{ t("assistant.workspace.memory.operationFailed") }}
          </p>

          <footer v-if="editingId !== memory.id">
            <button
              v-if="memory.status === 'SUGGESTION'"
              type="button"
              :disabled="isBusy(memory)"
              @click="$emit('confirm', memory)"
            >
              <CheckCircle2 :size="15" />
              {{ t("assistant.workspace.memory.confirm") }}
            </button>
            <button
              v-if="memory.status !== 'DELETED'"
              type="button"
              :disabled="isBusy(memory)"
              @click="startEdit(memory)"
            >
              <Pencil :size="15" />
              {{ t("assistant.workspace.memory.edit") }}
            </button>
            <button
              v-if="memory.status === 'ACTIVE'"
              type="button"
              :disabled="isBusy(memory)"
              @click="$emit('disable', memory)"
            >
              <PauseCircle :size="15" />
              {{ t("assistant.workspace.memory.disable") }}
            </button>
            <button
              v-if="memory.status === 'DEACTIVATED'"
              type="button"
              :disabled="isBusy(memory)"
              @click="$emit('enable', memory)"
            >
              <PlayCircle :size="15" />
              {{ t("assistant.workspace.memory.enable") }}
            </button>
            <button
              v-if="memory.status !== 'DELETED'"
              type="button"
              class="is-danger"
              :disabled="isBusy(memory)"
              @click="$emit('delete', memory)"
            >
              <Trash2 :size="15" />
              {{ t("assistant.workspace.memory.delete") }}
            </button>
          </footer>
        </article>
      </li>
    </ol>

    <footer v-if="activeLayer !== 'L1' && clearableCount > 0" class="assistant-memory-panel__clear">
      <button
        type="button"
        :disabled="loading || clearBusy"
        @click="$emit('clear')"
      >
        <Trash2 :size="15" />
        {{ t("assistant.workspace.memory.clear") }}
      </button>
    </footer>
  </section>
</template>

<script setup>
import { computed, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import {
  Brain,
  CheckCircle2,
  LoaderCircle,
  PauseCircle,
  Pencil,
  PlayCircle,
  RefreshCw,
  Sparkles,
  Trash2,
} from "lucide-vue-next";
import AssistantMemoryEvidenceDrawer from "./AssistantMemoryEvidenceDrawer.vue";
import AssistantMemoryTraceList from "./AssistantMemoryTraceList.vue";

const props = defineProps({
  activeCourseId: { type: [Number, String], default: null },
  clearBusy: { type: Boolean, default: false },
  error: { type: String, default: "" },
  itemBusy: { type: Object, default: () => ({}) },
  itemErrors: { type: Object, default: () => ({}) },
  loading: { type: Boolean, default: false },
  l1Loading: { type: Boolean, default: false },
  l1Traces: { type: Array, default: () => [] },
  synthesizeBusy: { type: Boolean, default: false },
  memories: { type: Array, default: () => [] },
  scope: { type: String, default: "COURSE" },
  status: { type: String, default: "ALL" },
  successMessage: { type: String, default: "" },
});

const emit = defineEmits([
  "refresh",
  "refresh-traces",
  "synthesize",
  "jump-evidence",
  "filter-change",
  "confirm",
  "disable",
  "enable",
  "delete",
  "edit",
  "clear",
]);

const { t, te } = useI18n();
const activeLayer = ref("L2");
const scopeModel = ref(props.scope);
const statusModel = ref(props.status);
const editingId = ref(null);
const editSubmitted = ref(false);
const editDraft = reactive({ content: "" });
const editPending = computed(
  () => editingId.value != null && Boolean(props.itemBusy[editingId.value]),
);

const layerLabel = (layer, fallback) => {
  const key = `assistant.workspace.memory.layers.${layer.toLowerCase()}Tab`;
  return te(key) ? t(key) : fallback;
};

const switchLayer = (layer) => {
  activeLayer.value = layer;
  cancelEdit();
  if (layer === "L1") {
    emit("refresh-traces");
  }
};

const visibleMemories = computed(() =>
  props.memories.filter((memory) => {
    const statusMatches =
      statusModel.value === "ALL" ? true : memory.status === statusModel.value;
    const layer = String(memory.memoryLayer || "L2").toUpperCase();
    const layerMatches =
      activeLayer.value === "L3" ? layer === "L3" : layer !== "L3";
    return memory.scopeType === scopeModel.value && statusMatches && layerMatches;
  }),
);

const clearableCount = computed(
  () =>
    props.memories.filter((memory) => memory.scopeType === scopeModel.value)
      .length,
);

watch(
  () => props.scope,
  (scope) => {
    scopeModel.value = scope;
  },
);

watch(
  () => props.status,
  (status) => {
    statusModel.value = status;
  },
);

watch([scopeModel, statusModel], ([scope, status]) => {
  cancelEdit();
  emit("filter-change", { scope, status });
});

watch(
  () => props.activeCourseId,
  (courseId) => {
    cancelEdit();
    if (!courseId && scopeModel.value === "COURSE")
      scopeModel.value = "ACCOUNT";
  },
);

watch(editPending, (pending, wasPending) => {
  if (!pending && wasPending && editSubmitted.value) {
    editSubmitted.value = false;
    if (!props.itemErrors[editingId.value]) cancelEdit();
  }
});

watch(visibleMemories, (memories) => {
  if (
    editingId.value != null &&
    !memories.some((memory) => memory.id === editingId.value)
  ) {
    cancelEdit();
  }
});

const label = (prefix, value, fallback) => {
  const key = `${prefix}.${String(value || fallback).toLowerCase()}`;
  return te(key) ? t(key) : t(`${prefix}.${fallback}`);
};

const scopeLabel = (memory) =>
  label("assistant.workspace.memory.scope", memory.scopeType, "account");
const statusLabel = (status) =>
  label("assistant.workspace.memory.status", status, "active");

const sourceLabel = (memory) => {
  const parts = [];
  if (memory.sourceSessionId != null) {
    parts.push(
      t("assistant.workspace.memory.sourceSession", {
        sessionId: memory.sourceSessionId,
      }),
    );
  }
  if (memory.sourceMessageId != null) {
    parts.push(
      t("assistant.workspace.memory.sourceMessage", {
        messageId: memory.sourceMessageId,
      }),
    );
  }
  if (memory.sourceTurnId) {
    parts.push(
      t("assistant.workspace.memory.sourceTurn", {
        turnId: memory.sourceTurnId,
      }),
    );
  }
  return parts.length
    ? parts.join(" · ")
    : t("assistant.workspace.memory.sourceUnknown");
};

const formatDate = (value) => {
  if (!value) return "--";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "--";
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "short",
    timeStyle: "short",
  }).format(date);
};

const isBusy = (memory) => Boolean(props.itemBusy[memory.id]);

const startEdit = (memory) => {
  editingId.value = memory.id;
  editSubmitted.value = false;
  editDraft.content = memory.content || "";
};

const cancelEdit = () => {
  editingId.value = null;
  editSubmitted.value = false;
  editDraft.content = "";
};

const submitEdit = (memory) => {
  if (isBusy(memory) || !editDraft.content.trim()) return;
  editSubmitted.value = true;
  emit("edit", {
    memory,
    content: editDraft.content.trim(),
  });
};
</script>

<style scoped src="./AssistantMemoryPanel.scoped.css"></style>
<style scoped>
.assistant-memory-panel .assistant-memory-panel__icon-btn {
  width: 44px;
  padding: 0;
  flex: 0 0 auto;
}

@media (max-width: 640px) {
  .assistant-memory-panel .assistant-memory-panel__icon-btn {
    width: 44px;
    flex: 0 0 44px;
  }
}
</style>
