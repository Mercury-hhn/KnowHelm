<template>
  <el-drawer
    :model-value="open"
    :title="t('learningPathPage.proposal.drawerTitle')"
    size="min(520px, 94vw)"
    @close="$emit('close')"
  >
    <div class="diff-drawer">
      <header class="diff-drawer__head">
        <p>{{ t("learningPathPage.proposal.description") }}</p>
        <button
          type="button"
          class="diff-btn diff-btn--primary"
          :disabled="generating || !courseId"
          @click="generateNewProposal"
        >
          <Sparkles :size="15" />
          <span>{{
            generating
              ? t("learningPathPage.proposal.generating")
              : t("learningPathPage.proposal.generate")
          }}</span>
        </button>
      </header>

      <div v-if="conflictError" class="diff-conflict" role="alert">
        <span>{{ t("learningPathPage.proposal.conflictHint") }}</span>
        <button type="button" class="diff-btn" @click="$emit('refresh-path')">
          {{ t("learningPathPage.proposal.reloadPath") }}
        </button>
      </div>

      <div v-if="loading" class="diff-empty">
        {{ t("common.loading") }}
      </div>
      <div v-else-if="!proposal" class="diff-empty">
        <strong>{{ t("learningPathPage.proposal.emptyTitle") }}</strong>
        <span>{{ t("learningPathPage.proposal.emptyHint") }}</span>
      </div>

      <template v-else>
        <div class="diff-summary">
          <div class="diff-summary__row">
            <strong>{{ proposal.summary }}</strong>
            <span class="diff-status">{{ proposal.status }}</span>
          </div>
          <small>v{{ proposal.baseVersion || 1 }}</small>
        </div>

        <ul class="diff-list">
          <li
            v-for="item in proposal.diffs || []"
            :key="item.opId"
            class="diff-item"
            :class="`is-${actionClass(item.action)}`"
          >
            <label class="diff-item__check">
              <input
                v-if="proposal.status === 'PROPOSED'"
                v-model="selectedOpIds"
                type="checkbox"
                :value="item.opId"
              />
              <div class="diff-item__body">
                <div class="diff-item__top">
                  <span class="diff-action-badge">{{ actionLabel(item.action) }}</span>
                  <strong>{{ item.title }}</strong>
                </div>
                <p>{{ item.reason }}</p>
              </div>
            </label>
          </li>
        </ul>

        <footer v-if="proposal.status === 'PROPOSED'" class="diff-drawer__footer">
          <button
            type="button"
            class="diff-btn"
            :disabled="submitting"
            @click="dismissCurrent"
          >
            {{ t("learningPathPage.proposal.dismiss") }}
          </button>
          <button
            type="button"
            class="diff-btn diff-btn--primary"
            :disabled="submitting || !selectedOpIds.length"
            @click="applyCurrent"
          >
            <CheckCircle2 :size="15" />
            <span>{{ t("learningPathPage.proposal.applySelected") }}</span>
          </button>
        </footer>
      </template>
    </div>
  </el-drawer>
</template>

<script setup>
import { ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { CheckCircle2, Sparkles } from "lucide-vue-next";
import { ElMessage } from "element-plus";
import http from "@/api/http";

const props = defineProps({
  open: { type: Boolean, default: false },
  courseId: { type: [Number, String], default: null },
});

const emit = defineEmits(["close", "applied", "refresh-path"]);

const { t, te } = useI18n();
const loading = ref(false);
const generating = ref(false);
const submitting = ref(false);
const conflictError = ref(false);
const proposal = ref(null);
const selectedOpIds = ref([]);

const syncSelection = (p) => {
  selectedOpIds.value = Array.isArray(p?.diffs) ? p.diffs.map((d) => d.opId) : [];
};

const loadLatestProposal = async () => {
  if (!props.courseId) return;
  loading.value = true;
  conflictError.value = false;
  try {
    const { data } = await http.get("/learning-paths/proposals", {
      params: { courseId: props.courseId },
      silentHttpError: true,
    });
    const list = Array.isArray(data?.data) ? data.data : [];
    const proposed = list.find((p) => p.status === "PROPOSED") || list[0] || null;
    proposal.value = proposed;
    syncSelection(proposed);
  } catch {
    proposal.value = null;
  } finally {
    loading.value = false;
  }
};

watch(
  () => [props.open, props.courseId],
  ([isOpen]) => {
    if (isOpen && props.courseId) {
      void loadLatestProposal();
    }
  },
);

const generateNewProposal = async () => {
  if (!props.courseId || generating.value) return;
  generating.value = true;
  conflictError.value = false;
  try {
    const { data } = await http.post("/learning-paths/proposals/generate", {
      courseId: Number(props.courseId),
    });
    proposal.value = data?.data || null;
    syncSelection(proposal.value);
  } catch (e) {
    ElMessage.error(e?.response?.data?.msg || t("learningPathPage.proposal.generateFailed"));
  } finally {
    generating.value = false;
  }
};

const applyCurrent = async () => {
  if (!proposal.value?.id || submitting.value || !selectedOpIds.value.length) return;
  submitting.value = true;
  conflictError.value = false;
  try {
    await http.post(`/learning-paths/proposals/${proposal.value.id}/apply`, {
      selectedOpIds: selectedOpIds.value,
    });
    ElMessage.success(t("learningPathPage.proposal.appliedSuccess"));
    emit("applied");
    emit("close");
  } catch (e) {
    if (e?.response?.status === 409 || e?.response?.data?.code === 409) {
      conflictError.value = true;
    } else {
      ElMessage.error(e?.response?.data?.msg || t("learningPathPage.proposal.applyFailed"));
    }
  } finally {
    submitting.value = false;
  }
};

const dismissCurrent = async () => {
  if (!proposal.value?.id || submitting.value) return;
  submitting.value = true;
  try {
    const { data } = await http.post(`/learning-paths/proposals/${proposal.value.id}/dismiss`);
    proposal.value = data?.data || { ...proposal.value, status: "DISMISSED" };
  } finally {
    submitting.value = false;
  }
};

const actionClass = (action) => {
  if (action === "ADD_REMEDIAL_NODE") return "add";
  if (action === "MARK_SKIP_SUGGESTION") return "skip";
  return "move";
};

const actionLabel = (action) => {
  const key = `learningPathPage.proposal.actions.${action}`;
  return te(key) ? t(key) : action;
};
</script>

<style scoped>
.diff-drawer {
  display: grid;
  gap: 14px;
}

.diff-drawer__head {
  display: grid;
  gap: 10px;
}

.diff-drawer__head p {
  margin: 0;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
  line-height: 1.5;
}

.diff-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 36px;
  padding: 0 14px;
  border-radius: 8px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.2);
  background: var(--color-surface);
  color: var(--color-text);
  font-size: 0.84rem;
  font-weight: 700;
  cursor: pointer;
}

.diff-btn--primary {
  background: var(--color-primary);
  border-color: transparent;
  color: #fff;
}

.diff-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.diff-conflict {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px;
  border-radius: 8px;
  background: rgba(220, 38, 38, 0.1);
  color: var(--color-danger, #b91c1c);
  font-size: 0.82rem;
}

.diff-summary {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--color-surface-hover);
  display: grid;
  gap: 4px;
}

.diff-summary__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.diff-status {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 600;
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary);
}

.diff-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: 8px;
}

.diff-item {
  border-radius: 8px;
  padding: 10px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--color-surface);
}

.diff-item.is-add {
  border-color: rgba(var(--color-success-rgb), 0.32);
  background: var(--color-success-soft);
}

.diff-item.is-move {
  border-color: rgba(var(--color-warning-rgb), 0.32);
  background: var(--color-warning-soft);
}

.diff-item.is-skip {
  border-color: rgba(var(--color-info-rgb), 0.32);
  background: var(--color-info-soft);
}

.diff-item__check {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  cursor: pointer;
}

.diff-item__body {
  display: grid;
  gap: 4px;
}

.diff-item__top {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.diff-action-badge {
  padding: 2px 6px;
  border-radius: 6px;
  font-size: 0.75rem;
  font-weight: 600;
  background: var(--color-surface-hover);
  color: var(--color-primary);
}

.diff-item__body p {
  margin: 0;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.diff-empty {
  padding: 24px 12px;
  border-radius: 8px;
  border: 1px dashed rgba(var(--color-primary-rgb), 0.16);
  text-align: center;
  display: grid;
  gap: 6px;
  color: var(--color-text-muted);
  font-size: 0.84rem;
}

.diff-drawer__footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding-top: 8px;
  border-top: 1px solid rgba(var(--color-primary-rgb), 0.1);
}
</style>
