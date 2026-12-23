<template>
  <div
    ref="trackRef"
    class="editorial-segmented"
    :class="[`editorial-segmented--${size}`, { 'is-block': block }]"
    role="tablist"
    :aria-label="ariaLabel"
    @keydown="onKeydown"
  >
    <span
      class="editorial-segmented__indicator"
      aria-hidden="true"
      :style="indicatorStyle"
    ></span>
    <button
      v-for="(option, index) in options"
      :key="option.value"
      :ref="(el) => setItemRef(el, index)"
      type="button"
      role="tab"
      class="editorial-segmented__item"
      :class="{ 'is-active': option.value === modelValue }"
      :aria-selected="option.value === modelValue"
      :tabindex="option.value === modelValue ? 0 : -1"
      :disabled="Boolean(option.disabled)"
      @click="select(option)"
    >
      <slot name="option" :option="option" :active="option.value === modelValue">
        {{ option.label }}
      </slot>
    </button>
  </div>
</template>

<script setup>
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from "vue";

const props = defineProps({
  modelValue: {
    type: [String, Number, Boolean],
    required: true,
  },
  options: {
    type: Array,
    default: () => [],
  },
  size: {
    type: String,
    default: "md",
  },
  block: {
    type: Boolean,
    default: false,
  },
  ariaLabel: {
    type: String,
    default: "",
  },
});

const emit = defineEmits(["update:modelValue", "change"]);

const trackRef = ref(null);
const itemRefs = ref([]);
const thumb = ref({ left: 0, width: 0, ready: false });
let resizeObserver = null;

const setItemRef = (el, index) => {
  if (el) {
    itemRefs.value[index] = el;
  }
};

const activeIndex = computed(() =>
  props.options.findIndex((item) => item.value === props.modelValue),
);

const syncIndicator = () => {
  const idx = activeIndex.value;
  const activeEl = idx >= 0 ? itemRefs.value[idx] : null;
  const trackEl = trackRef.value;
  if (!activeEl || !trackEl) {
    thumb.value = { left: 0, width: 0, ready: false };
    return;
  }
  const offsetLeft = activeEl.offsetLeft;
  const width = activeEl.offsetWidth;
  if (width > 0) {
    thumb.value = { left: offsetLeft, width, ready: true };
  }
};

const indicatorStyle = computed(() => {
  if (!thumb.value.ready) {
    return { opacity: "0" };
  }
  return {
    opacity: "1",
    width: `${thumb.value.width}px`,
    transform: `translate3d(${thumb.value.left}px, 0, 0)`,
  };
});

const select = (option) => {
  if (!option || option.disabled || option.value === props.modelValue) return;
  emit("update:modelValue", option.value);
  emit("change", option.value);
};

const onKeydown = (event) => {
  const enabled = props.options
    .map((item, idx) => ({ item, idx }))
    .filter((entry) => !entry.item.disabled);
  if (!enabled.length) return;
  const currentPos = enabled.findIndex(
    (entry) => entry.item.value === props.modelValue,
  );
  if (currentPos < 0) return;

  let nextPos = null;
  if (event.key === "ArrowRight") {
    nextPos = (currentPos + 1) % enabled.length;
  } else if (event.key === "ArrowLeft") {
    nextPos = (currentPos - 1 + enabled.length) % enabled.length;
  } else if (event.key === "Home") {
    nextPos = 0;
  } else if (event.key === "End") {
    nextPos = enabled.length - 1;
  }
  if (nextPos === null) return;

  event.preventDefault();
  const target = enabled[nextPos];
  select(target.item);
  nextTick(() => itemRefs.value[target.idx]?.focus?.());
};

watch(
  [() => props.modelValue, () => props.options],
  async () => {
    await nextTick();
    syncIndicator();
  },
  { deep: true },
);

onMounted(() => {
  nextTick(syncIndicator);
  if (typeof window !== "undefined" && window.ResizeObserver && trackRef.value) {
    resizeObserver = new window.ResizeObserver(syncIndicator);
    resizeObserver.observe(trackRef.value);
  }
});

onBeforeUnmount(() => {
  resizeObserver?.disconnect();
  resizeObserver = null;
});
</script>

<style scoped>
.editorial-segmented {
  position: relative;
  display: inline-grid;
  grid-auto-flow: column;
  grid-auto-columns: minmax(0, 1fr);
  align-items: center;
  padding: 3px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
  isolation: isolate;
}

.editorial-segmented.is-block {
  display: grid;
  width: 100%;
}

.editorial-segmented__indicator {
  position: absolute;
  top: 3px;
  bottom: 3px;
  left: 0;
  z-index: 0;
  border-radius: var(--radius-sm);
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
  pointer-events: none;
  transition:
    transform var(--transition-spring),
    width var(--transition-spring),
    opacity var(--transition-fast);
}

.editorial-segmented__item {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 34px;
  padding: 0 14px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  font-family: var(--font-sans);
  font-size: var(--font-size-xs);
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: color var(--transition-fast);
}

.editorial-segmented--lg .editorial-segmented__item {
  min-height: 38px;
  padding: 0 16px;
  font-size: var(--font-size-sm);
}

.editorial-segmented--sm .editorial-segmented__item {
  min-height: 28px;
  padding: 0 10px;
}

.editorial-segmented__item:hover:not(:disabled) {
  color: var(--text-primary);
}

.editorial-segmented__item.is-active {
  color: var(--text-primary);
  font-weight: 600;
}

.editorial-segmented__item:focus-visible {
  outline: 2px solid var(--border-focus);
  outline-offset: -2px;
}

@media (prefers-reduced-motion: reduce) {
  .editorial-segmented__indicator,
  .editorial-segmented__item {
    transition: none;
  }
}
</style>
