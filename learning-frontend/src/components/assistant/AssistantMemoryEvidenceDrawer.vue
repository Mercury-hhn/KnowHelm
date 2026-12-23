<template>
  <div v-if="items.length" class="memory-evidence-drawer">
    <button
      type="button"
      class="memory-evidence-toggle"
      :aria-expanded="expanded"
      @click="expanded = !expanded"
    >
      <Link2 :size="13" />
      <span>{{
        te("assistant.workspace.memory.evidenceCount")
          ? t("assistant.workspace.memory.evidenceCount", { count: items.length })
          : `Evidence (${items.length})`
      }}</span>
      <ChevronDown
        :size="13"
        class="memory-evidence-chevron"
        :class="{ 'is-open': expanded }"
      />
    </button>
    <ul v-if="expanded" class="memory-evidence-list">
      <li v-for="(ev, idx) in items" :key="idx" class="memory-evidence-item">
        <button
          type="button"
          class="memory-evidence-jump"
          @click="$emit('jump', ev)"
        >
          <span class="memory-evidence-kind">{{ formatType(ev) }}</span>
          <span class="memory-evidence-label">{{ formatLabel(ev) }}</span>
        </button>
      </li>
    </ul>
  </div>
</template>

<script setup>
import { computed, ref } from "vue";
import { useI18n } from "vue-i18n";
import { ChevronDown, Link2 } from "lucide-vue-next";

const props = defineProps({
  memory: { type: Object, required: true },
});

defineEmits(["jump"]);

const { t, te } = useI18n();
const expanded = ref(false);

const items = computed(() => {
  if (Array.isArray(props.memory?.evidenceIds) && props.memory.evidenceIds.length) {
    return props.memory.evidenceIds;
  }
  const fallback = [];
  if (props.memory?.sourceSessionId != null || props.memory?.sourceTurnId) {
    fallback.push({
      type: "SESSION_TURN",
      sessionId: props.memory.sourceSessionId,
      turnId: props.memory.sourceTurnId,
    });
  }
  return fallback;
});

const formatType = (ev) => {
  const type = String(ev?.type || "SESSION_TURN").toUpperCase();
  if (type === "L2_MEMORY") return "L2";
  if (type === "WRONG_QUESTION") return t("assistant.workspace.memory.layers.wrongQuestionTag");
  return "L1";
};

const formatLabel = (ev) => {
  if (ev?.memoryId != null) {
    return t("assistant.workspace.memory.layers.linkedFact", { id: ev.memoryId });
  }
  if (ev?.sessionId != null) {
    return t("assistant.workspace.memory.sourceSession", { sessionId: ev.sessionId });
  }
  if (ev?.turnId) {
    return t("assistant.workspace.memory.sourceTurn", { turnId: ev.turnId });
  }
  return t("assistant.workspace.memory.sourceUnknown");
};
</script>

<style scoped>
.memory-evidence-drawer {
  display: grid;
  gap: 6px;
}

.memory-evidence-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 30px;
  padding: 2px 8px;
  border-radius: 6px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--color-surface-hover);
  color: var(--color-text-secondary);
  font-size: 0.76rem;
  font-weight: 600;
  cursor: pointer;
  justify-self: start;
}

.memory-evidence-chevron {
  transition: transform var(--transition-fast);
}

.memory-evidence-chevron.is-open {
  transform: rotate(180deg);
}

.memory-evidence-list {
  list-style: none;
  margin: 0;
  padding: 6px 8px;
  border-radius: 8px;
  background: var(--color-surface-hover);
  display: grid;
  gap: 4px;
}

.memory-evidence-jump {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 6px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-text);
  font-size: 0.76rem;
  text-align: left;
  cursor: pointer;
}

.memory-evidence-jump:hover {
  background: rgba(var(--color-primary-rgb), 0.08);
}

.memory-evidence-kind {
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary);
  font-weight: 700;
  font-size: 11px;
}
</style>
