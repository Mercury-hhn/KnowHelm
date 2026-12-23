<template>
  <section
    class="evidence-cards"
    :class="[
      `evidence-cards--${variant}`,
      { 'evidence-cards--empty': !normalizedItems.length },
    ]"
  >
    <span v-if="title" class="evidence-cards__label">{{ title }}</span>

    <div v-if="normalizedItems.length" class="evidence-cards__list">
      <button
        v-for="item in normalizedItems"
        :key="item.key"
        type="button"
        class="evidence-cards__item"
        :class="{ 'is-invalid': item.valid === false }"
        @click="$emit('open', item.raw)"
      >
        <strong>{{ item.title }}</strong>
        <small>{{ item.snippet }}</small>
        <div
          v-if="item.figures && item.figures.length"
          class="evidence-cards__figures"
          @click.stop
        >
          <ProtectedFigureThumb
            v-for="fig in item.figures"
            :key="fig.id || fig.imageUrl"
            :src="fig.imageUrl"
            :caption="fig.caption"
            :page-number="fig.pageNumber"
            compact
          />
        </div>
        <em v-if="item.valid === false">{{ item.invalidReason }}</em>
      </button>
    </div>

    <div v-else-if="showEmpty" class="evidence-cards__empty">
      <strong>{{ emptyTitle }}</strong>
      <p>{{ emptyDescription }}</p>
    </div>
  </section>
</template>

<script setup>
import { computed } from "vue";
import ProtectedFigureThumb from "@/components/ui/ProtectedFigureThumb.vue";

const props = defineProps({
  items: {
    type: Array,
    default: () => [],
  },
  title: {
    type: String,
    default: "",
  },
  fallbackTitle: {
    type: String,
    default: "",
  },
  fallbackSnippet: {
    type: String,
    default: "",
  },
  invalidLabel: {
    type: String,
    default: "",
  },
  emptyTitle: {
    type: String,
    default: "",
  },
  emptyDescription: {
    type: String,
    default: "",
  },
  showEmpty: {
    type: Boolean,
    default: true,
  },
  variant: {
    type: String,
    default: "default",
  },
});

defineEmits(["open"]);

const normalizeEvidenceTitle = (item) =>
  item?.title ||
  item?.source ||
  item?.courseTitle ||
  item?.sectionTitle ||
  props.fallbackTitle;

const normalizeEvidenceSnippet = (item) =>
  item?.snippet ||
  item?.content ||
  item?.text ||
  item?.summary ||
  props.fallbackSnippet;

const normalizedItems = computed(() =>
  (Array.isArray(props.items) ? props.items : [])
    .filter(Boolean)
    .map((item, index) => ({
      key: `${item.type || "evidence"}-${item.sourceId || item.resourceId || item.sectionId || item.title || index}`,
      title: normalizeEvidenceTitle(item),
      snippet: normalizeEvidenceSnippet(item),
      invalidReason: item.invalidReason || props.invalidLabel,
      valid: item.valid,
      figures: Array.isArray(item.figures) ? item.figures.slice(0, 2) : [],
      raw: item,
    })),
);
</script>

<style scoped>
.evidence-cards {
  display: grid;
  gap: 8px;
  margin-top: 10px;
}

.evidence-cards__label {
  color: var(--color-text-muted);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.evidence-cards__list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.evidence-cards__item {
  min-width: 0;
  flex: 1 1 220px;
  display: grid;
  gap: 4px;
  padding: 12px 16px;
  border-radius: 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--surface-2);
  color: inherit;
  text-align: left;
  cursor: pointer;
  transition:
    transform var(--transition-fast),
    border-color var(--transition-fast),
    box-shadow var(--transition-fast),
    background var(--transition-fast);
}

.evidence-cards__item:hover,
.evidence-cards__item:focus-visible {
  transform: translateY(-1px);
  border-color: rgba(var(--color-primary-rgb), 0.28);
  background: var(--surface-1);
  box-shadow: 0 12px 24px rgba(17, 32, 51, 0.08);
  outline: none;
}

.evidence-cards__item.is-invalid {
  border-color: rgba(var(--color-warning-rgb), 0.28);
  background: rgba(255, 248, 239, 0.86);
}

.evidence-cards__item strong {
  color: var(--color-text);
  font-size: 12px;
  font-weight: 600;
}

.evidence-cards__item small {
  color: var(--color-text-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.evidence-cards__figures {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 4px;
}

.evidence-cards__item em {
  width: max-content;
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(var(--color-warning-rgb), 0.12);
  color: var(--color-warning-strong);
  font-size: 12px;
  font-style: normal;
  font-weight: 600;
}

.evidence-cards__empty {
  display: grid;
  gap: 4px;
  padding: 12px 16px;
  border-radius: 12px;
  border: 1px dashed rgba(var(--color-warning-rgb), 0.28);
  background: rgba(255, 248, 239, 0.74);
}

.evidence-cards__empty strong {
  color: var(--color-text);
  font-size: 12px;
  font-weight: 600;
}

.evidence-cards__empty p {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
  line-height: 1.55;
}

.evidence-cards--compact .evidence-cards__item {
  flex-basis: 180px;
  padding: 8px 12px;
}

[data-theme="dark"] .evidence-cards__item {
  background: rgba(15, 23, 42, 0.68);
  border-color: rgba(148, 163, 184, 0.18);
}

[data-theme="dark"] .evidence-cards__item:hover,
[data-theme="dark"] .evidence-cards__item:focus-visible {
  background: rgba(30, 41, 59, 0.9);
  border-color: rgba(125, 211, 252, 0.28);
}

[data-theme="dark"] .evidence-cards__empty,
[data-theme="dark"] .evidence-cards__item.is-invalid {
  background: rgba(120, 53, 15, 0.18);
}
</style>
