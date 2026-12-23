<template>
  <component
    :is="tag"
    v-bind="rootAttrs"
    :class="classes"
    @click="handleClick"
    @keydown="handleKeydown"
  >
    <slot />
  </component>
</template>

<script setup>
import { computed, useAttrs } from "vue";

const props = defineProps({
  tag: {
    type: String,
    default: "div",
  },
  variant: {
    type: String,
    default: "surface",
  },
  interactive: {
    type: Boolean,
    default: false,
  },
});

const emit = defineEmits(["click"]);

const attrs = useAttrs();

const classes = computed(() => [
  "ui-card",
  `ui-card--${props.variant}`,
  { "ui-card--interactive": props.interactive },
]);

const rootAttrs = computed(() => {
  const merged = { ...attrs };
  if (props.interactive) {
    if (merged.role === undefined) merged.role = "button";
    if (merged.tabindex === undefined) merged.tabindex = 0;
  }
  return merged;
});

const handleClick = (event) => {
  if (props.interactive) {
    emit("click", event);
  }
};

const handleKeydown = (event) => {
  if (!props.interactive) return;
  if (event.target !== event.currentTarget) return;
  if (event.key === "Enter" || event.key === " ") {
    event.preventDefault();
    emit("click", event);
  }
};
</script>

<style scoped>
.ui-card {
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  background: var(--color-surface);
  box-shadow: var(--shadow-card);
  padding: var(--surface-padding);
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease,
    border-color 0.2s ease;
}

.ui-card--interactive {
  cursor: pointer;
}

.ui-card--interactive:hover,
.ui-card--interactive:focus-visible {
  transform: translateY(-2px);
  border-color: rgba(var(--color-primary-rgb), 0.14);
  box-shadow: var(--shadow-card-hover);
}

.ui-card--muted {
  background: var(--surface-1);
}

.ui-card--transparent {
  background: transparent;
  box-shadow: none;
}

@media (max-width: 768px) {
  .ui-card {
    padding: var(--surface-padding-compact);
    border-radius: var(--radius-base);
  }
}
</style>
