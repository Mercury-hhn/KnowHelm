<template>
  <aside
    v-if="open"
    class="companion-drawer"
    role="complementary"
    :aria-label="t('resourceStudyPage.companion.title')"
  >
    <header class="companion-head">
      <div class="companion-head__title">
        <Bot :size="18" />
        <div>
          <h3>{{ t("resourceStudyPage.companion.title") }}</h3>
          <p class="companion-anchor-line">
            <span class="companion-anchor-badge">{{ anchorLabel }}</span>
          </p>
        </div>
      </div>
      <button
        type="button"
        class="companion-close-btn"
        :aria-label="t('common.close')"
        @click="$emit('close')"
      >
        <X :size="16" />
      </button>
    </header>

    <div v-if="selectedText" class="companion-quote">
      <span class="companion-quote__label">{{ t("resourceStudyPage.companion.selectedSnippet") }}</span>
      <p>{{ selectedText }}</p>
      <button type="button" class="companion-quote__clear" @click="$emit('clear-selection')">
        {{ t("resourceStudyPage.companion.clearSelection") }}
      </button>
    </div>

    <div class="companion-quick-bar">
      <button
        type="button"
        class="companion-pill"
        :disabled="sending || !courseId"
        @click="askPreset('explain')"
      >
        {{ t("resourceStudyPage.companion.actions.explain") }}
      </button>
      <button
        type="button"
        class="companion-pill"
        :disabled="sending || !courseId"
        @click="askPreset('quiz')"
      >
        {{ t("resourceStudyPage.companion.actions.quiz") }}
      </button>
      <button
        type="button"
        class="companion-pill"
        :disabled="sending || !courseId"
        @click="askPreset('summarize')"
      >
        {{ t("resourceStudyPage.companion.actions.summarize") }}
      </button>
    </div>

    <div ref="listRef" class="companion-messages">
      <div v-if="!messages.length" class="companion-empty">
        {{ t("resourceStudyPage.companion.emptyHint") }}
      </div>
      <article
        v-for="(msg, idx) in messages"
        :key="idx"
        class="companion-msg"
        :class="`is-${msg.role}`"
      >
        <div class="companion-msg__bubble">{{ msg.content }}</div>
        <div v-if="msg.evidence?.length" class="companion-evidence-row">
          <button
            v-for="(ev, eIdx) in msg.evidence"
            :key="eIdx"
            type="button"
            class="companion-citation-chip"
            @click="handleEvidenceClick(ev)"
          >
            <span>{{ ev.title || t("resourceStudyPage.companion.sourceFallback") }}</span>
            <strong v-if="ev.pageNumber">P{{ ev.pageNumber }}</strong>
            <strong v-else-if="ev.timestampSeconds != null">{{ formatClock(ev.timestampSeconds) }}</strong>
          </button>
        </div>
        <div v-if="msg.role === 'assistant'" class="companion-msg__tools">
          <button type="button" class="companion-note-btn" @click="$emit('append-note', msg.content)">
            <NotebookPen :size="13" />
            <span>{{ t("resourceStudyPage.companion.actions.saveToNote") }}</span>
          </button>
        </div>
      </article>
      <div v-if="sending" class="companion-loading">{{ t("resourceStudyPage.companion.thinking") }}</div>
    </div>

    <footer class="companion-composer">
      <div v-if="isPdf" class="companion-page-sync">
        <label :for="pageInputId">{{ t("resourceStudyPage.companion.currentPage") }}</label>
        <input
          :id="pageInputId"
          type="number"
          min="1"
          max="999"
          :value="pageNumber"
          @input="$emit('update:pageNumber', Math.max(1, Number($event.target.value) || 1))"
        />
      </div>
      <div class="companion-input-row">
        <input
          v-model="draft"
          type="text"
          class="companion-input"
          :disabled="sending || !courseId"
          :placeholder="t('resourceStudyPage.companion.placeholder')"
          @keydown.enter.prevent="submit()"
        />
        <button
          type="button"
          class="companion-send-btn"
          :disabled="sending || !draft.trim() || !courseId"
          @click="submit()"
        >
          <Send :size="15" />
        </button>
      </div>
    </footer>
  </aside>
</template>

<script setup>
import { computed, nextTick, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { Bot, NotebookPen, Send, X } from "lucide-vue-next";
import { sendAssistantChat } from "@/api/assistantApi";

const props = defineProps({
  open: { type: Boolean, default: false },
  courseId: { type: [Number, String], default: null },
  resourceId: { type: [Number, String], default: null },
  resourceType: { type: String, default: "FILE" },
  pageNumber: { type: Number, default: 1 },
  timestampSeconds: { type: Number, default: null },
  selectedText: { type: String, default: "" },
  pendingPrompt: { type: String, default: "" },
});

const emit = defineEmits([
  "close",
  "clear-selection",
  "jump-anchor",
  "append-note",
  "update:pageNumber",
  "prompt-consumed",
]);

const { t } = useI18n();
const draft = ref("");
const sending = ref(false);
const messages = ref([]);
const listRef = ref(null);
const pageInputId = "companion-page-input";

const isPdf = computed(() => String(props.resourceType || "").toUpperCase() === "PDF");

const formatClock = (sec) => {
  const safe = Math.max(0, Math.floor(Number(sec) || 0));
  const m = String(Math.floor(safe / 60)).padStart(2, "0");
  const s = String(safe % 60).padStart(2, "0");
  return `${m}:${s}`;
};

const anchorLabel = computed(() => {
  if (isPdf.value) return t("resourceStudyPage.companion.pageAnchor", { page: props.pageNumber || 1 });
  if (props.timestampSeconds != null) {
    return t("resourceStudyPage.companion.timeAnchor", { time: formatClock(props.timestampSeconds) });
  }
  return t("resourceStudyPage.companion.resourceAnchor");
});

const scrollBottom = async () => {
  await nextTick();
  if (listRef.value) listRef.value.scrollTop = listRef.value.scrollHeight;
};

const submit = async (overrideText = "") => {
  const question = (overrideText || draft.value).trim();
  if (!question || sending.value || !props.courseId) return;
  draft.value = "";
  messages.value.push({ role: "user", content: question });
  await scrollBottom();
  sending.value = true;
  try {
    const history = messages.value.slice(-8, -1).map((m) => ({ role: m.role, text: m.content }));
    const { data } = await sendAssistantChat({
      courseId: Number(props.courseId),
      message: question,
      history,
      readingContext: {
        resourceId: props.resourceId ? Number(props.resourceId) : null,
        resourceType: props.resourceType,
        pageNumber: isPdf.value ? props.pageNumber : null,
        timestampSeconds: !isPdf.value && props.timestampSeconds != null ? Math.floor(props.timestampSeconds) : null,
        selectedText: props.selectedText || null,
      },
    });
    const payload = data?.data || {};
    messages.value.push({
      role: "assistant",
      content: payload.answer || t("assistant.workspace.messages.answerFallback"),
      evidence: Array.isArray(payload.evidence) ? payload.evidence : [],
    });
  } catch (err) {
    messages.value.push({
      role: "assistant",
      content: err?.response?.data?.msg || t("assistant.workspace.messages.errorFallback"),
      evidence: [],
    });
  } finally {
    sending.value = false;
    await scrollBottom();
  }
};

const askPreset = (kind) => {
  const map = {
    explain: t("resourceStudyPage.companion.prompts.explain"),
    quiz: t("resourceStudyPage.companion.prompts.quiz"),
    summarize: t("resourceStudyPage.companion.prompts.summarize"),
  };
  submit(map[kind]);
};

const handleEvidenceClick = (ev) => {
  if (ev?.pageNumber || ev?.timestampSeconds != null) {
    emit("jump-anchor", { pageNumber: ev.pageNumber, timestampSeconds: ev.timestampSeconds });
  }
};

watch(
  () => props.pendingPrompt,
  (val) => {
    if (val && props.open) {
      emit("prompt-consumed");
      submit(val);
    }
  },
);
</script>

<style scoped>
.companion-drawer {
  display: flex; flex-direction: column; gap: 10px;
  padding: 14px; border-radius: 12px;
  border: 1px solid var(--border-default);
  background: var(--surface-1); color: var(--text-primary);
  min-height: 460px; max-height: 78vh;
}
.companion-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 8px; }
.companion-head__title { display: flex; align-items: center; gap: 8px; min-width: 0; }
.companion-head__title h3 { margin: 0; font-size: 0.96rem; color: var(--text-primary); }
.companion-anchor-line { margin: 2px 0 0; }
.companion-anchor-badge {
  display: inline-block; padding: 2px 8px; border-radius: 999px; font-size: 0.74rem;
  background: rgba(var(--color-primary-rgb), 0.12); color: var(--color-primary); font-weight: 600;
}
.companion-close-btn {
  display: inline-flex; align-items: center; justify-content: center;
  width: 44px; height: 44px; min-width: 44px; min-height: 44px; border-radius: var(--radius-md); border: 1px solid var(--border-default);
  background: var(--surface-2); color: var(--text-secondary); cursor: pointer;
}
.companion-quote {
  padding: 10px 12px; border-radius: var(--radius-md); border: 1px solid rgba(var(--color-primary-rgb), 0.24);
  background: var(--color-primary-soft); font-size: 0.8rem; display: grid; gap: 4px;
}
.companion-quote__label { font-weight: 600; color: var(--color-primary); font-size: 0.74rem; }
.companion-quote p { margin: 0; color: var(--text-secondary); display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; }
.companion-quote__clear {
  justify-self: end; border: 0; background: transparent; color: var(--text-secondary);
  font-size: 0.74rem; cursor: pointer; text-decoration: underline;
}
.companion-quick-bar { display: flex; flex-wrap: wrap; gap: 6px; }
.companion-pill {
  padding: 5px 10px; border-radius: 999px; font-size: 0.76rem; font-weight: 500;
  border: 1px solid var(--border-default); background: var(--surface-2); color: var(--text-primary);
  cursor: pointer;
}
.companion-pill:hover:not(:disabled) { border-color: var(--color-primary); color: var(--color-primary); }
.companion-messages {
  flex: 1; min-height: 180px; overflow-y: auto; display: grid; gap: 10px; align-content: start;
  padding: 6px 2px;
}
.companion-empty { font-size: 0.82rem; color: var(--text-secondary); text-align: center; padding: 24px 8px; }
.companion-msg { display: grid; gap: 6px; }
.companion-msg.is-user .companion-msg__bubble {
  justify-self: end; background: var(--color-primary); color: var(--text-inverse);
  padding: 8px 11px; border-radius: 10px 10px 2px 10px; max-width: 90%; font-size: 0.84rem;
}
.companion-msg.is-assistant .companion-msg__bubble {
  background: var(--surface-2); color: var(--text-primary);
  border: 1px solid var(--border-default); padding: 9px 11px;
  border-radius: 10px 10px 10px 2px; font-size: 0.84rem; line-height: 1.55; white-space: pre-wrap;
}
.companion-evidence-row { display: flex; flex-wrap: wrap; gap: 6px; }
.companion-citation-chip {
  display: inline-flex; align-items: center; gap: 5px;
  padding: 3px 8px; border-radius: 6px; font-size: 0.74rem;
  border: 1px solid var(--border-default); background: var(--surface-1); color: var(--color-primary);
  cursor: pointer;
}
.companion-msg__tools { display: flex; justify-content: flex-end; }
.companion-note-btn {
  display: inline-flex; align-items: center; gap: 4px;
  padding: 3px 8px; border-radius: 6px; font-size: 0.74rem;
  border: 1px solid var(--border-default); background: var(--surface-1); color: var(--text-secondary);
  cursor: pointer;
}
.companion-loading { font-size: 0.8rem; color: var(--text-secondary); }
.companion-composer { display: grid; gap: 6px; border-top: 1px solid var(--border-default); padding-top: 8px; }
.companion-page-sync { display: flex; align-items: center; gap: 6px; font-size: 0.76rem; color: var(--text-secondary); }
.companion-page-sync input {
  width: 60px; padding: 3px 6px; border-radius: 6px;
  border: 1px solid var(--border-default); background: var(--surface-2); color: var(--text-primary);
}
.companion-input-row { display: flex; gap: 6px; }
.companion-input {
  flex: 1; min-width: 0; padding: 8px 10px; border-radius: 8px; font-size: 0.84rem;
  border: 1px solid var(--border-default); background: var(--surface-2); color: var(--text-primary);
}
.companion-send-btn {
  width: 44px; height: 44px; border-radius: var(--radius-md); border: 0;
  background: var(--color-primary); color: var(--text-inverse); display: inline-flex;
  align-items: center; justify-content: center; cursor: pointer;
}
.companion-send-btn:disabled { opacity: 0.5; cursor: not-allowed; }
</style>
