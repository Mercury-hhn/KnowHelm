<template>
  <div
    ref="triggerRef"
    class="tooltip-trigger"
    @mouseenter="handleMouseEnter"
    @mouseleave="handleMouseLeave"
    @focus="handleFocus"
    @blur="handleBlur"
  >
    <slot />
  </div>

  <Teleport to="body">
    <Transition name="tooltip-fade">
      <div
        v-if="visible"
        ref="tooltipRef"
        class="tooltip"
        :class="[placementClass, variantClass]"
        :style="tooltipStyle"
        role="tooltip"
      >
        <div class="tooltip-content">
          <slot name="content">{{ content }}</slot>
        </div>
        <div class="tooltip-arrow" :style="arrowStyle"></div>
      </div>
    </Transition>
  </Teleport>
</template>

<script setup>
import { ref, computed, watch, nextTick } from "vue";

const props = defineProps({
  content: {
    type: String,
    default: "",
  },
  placement: {
    type: String,
    default: "top",
    validator: (value) =>
      ["top", "bottom", "left", "right"].includes(value),
  },
  variant: {
    type: String,
    default: "dark",
    validator: (value) => ["dark", "light"].includes(value),
  },
  disabled: {
    type: Boolean,
    default: false,
  },
  showArrow: {
    type: Boolean,
    default: true,
  },
  trigger: {
    type: String,
    default: "hover",
    validator: (value) => ["hover", "focus", "both"].includes(value),
  },
  delay: {
    type: Number,
    default: 100,
  },
});

const triggerRef = ref(null);
const tooltipRef = ref(null);
const visible = ref(false);
const tooltipStyle = ref({});
const arrowStyle = ref({});

let showTimeout = null;
let hideTimeout = null;

const placementClass = computed(() => `tooltip--${props.placement}`);
const variantClass = computed(() => `tooltip--${props.variant}`);

const showTooltip = () => {
  if (props.disabled) return;

  clearTimeout(hideTimeout);
  showTimeout = setTimeout(() => {
    visible.value = true;
    nextTick(() => {
      updatePosition();
    });
  }, props.delay);
};

const hideTooltip = () => {
  clearTimeout(showTimeout);
  hideTimeout = setTimeout(() => {
    visible.value = false;
  }, 100);
};

const handleMouseEnter = () => {
  if (props.trigger === "hover" || props.trigger === "both") {
    showTooltip();
  }
};

const handleMouseLeave = () => {
  if (props.trigger === "hover" || props.trigger === "both") {
    hideTooltip();
  }
};

const handleFocus = () => {
  if (props.trigger === "focus" || props.trigger === "both") {
    showTooltip();
  }
};

const handleBlur = () => {
  if (props.trigger === "focus" || props.trigger === "both") {
    hideTooltip();
  }
};

const updatePosition = () => {
  if (!triggerRef.value || !tooltipRef.value) return;

  const triggerRect = triggerRef.value.getBoundingClientRect();
  const tooltipRect = tooltipRef.value.getBoundingClientRect();
  const spacing = 8;
  const arrowSize = 6;

  let top = 0;
  let left = 0;
  let arrowTop = "";
  let arrowLeft = "";

  switch (props.placement) {
    case "top":
      top = triggerRect.top - tooltipRect.height - spacing;
      left = triggerRect.left + (triggerRect.width - tooltipRect.width) / 2;
      arrowTop = "100%";
      arrowLeft = "50%";
      break;
    case "bottom":
      top = triggerRect.bottom + spacing;
      left = triggerRect.left + (triggerRect.width - tooltipRect.width) / 2;
      arrowTop = `-${arrowSize}px`;
      arrowLeft = "50%";
      break;
    case "left":
      top = triggerRect.top + (triggerRect.height - tooltipRect.height) / 2;
      left = triggerRect.left - tooltipRect.width - spacing;
      arrowTop = "50%";
      arrowLeft = "100%";
      break;
    case "right":
      top = triggerRect.top + (triggerRect.height - tooltipRect.height) / 2;
      left = triggerRect.right + spacing;
      arrowTop = "50%";
      arrowLeft = `-${arrowSize}px`;
      break;
  }

  // Boundary check
  const padding = 8;
  if (left < padding) left = padding;
  if (left + tooltipRect.width > window.innerWidth - padding) {
    left = window.innerWidth - tooltipRect.width - padding;
  }
  if (top < padding) top = padding;
  if (top + tooltipRect.height > window.innerHeight - padding) {
    top = window.innerHeight - tooltipRect.height - padding;
  }

  tooltipStyle.value = {
    top: `${top}px`,
    left: `${left}px`,
  };

  arrowStyle.value = {
    top: arrowTop,
    left: arrowLeft,
  };
};

watch(visible, (newValue) => {
  if (newValue) {
    window.addEventListener("scroll", updatePosition, true);
    window.addEventListener("resize", updatePosition);
  } else {
    window.removeEventListener("scroll", updatePosition, true);
    window.removeEventListener("resize", updatePosition);
  }
});
</script>

<style scoped>
.tooltip-trigger {
  display: inline-block;
}

.tooltip {
  position: fixed;
  z-index: var(--z-tooltip);
  max-width: 300px;
  padding: var(--spacing-2) var(--spacing-3);
  border-radius: var(--radius-2);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
  pointer-events: none;
  word-wrap: break-word;
}

.tooltip--dark {
  background: rgba(15, 19, 28, 0.95);
  color: var(--color-text-1);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.3);
  backdrop-filter: blur(8px);
}

.tooltip--light {
  background: var(--color-surface-1);
  color: var(--color-text-1);
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow-2);
}

.tooltip-content {
  position: relative;
  z-index: 1;
}

.tooltip-arrow {
  position: absolute;
  width: 0;
  height: 0;
  border: 6px solid transparent;
  z-index: 0;
}

/* Arrow positions and colors */
.tooltip--top .tooltip-arrow {
  border-top-color: rgba(15, 19, 28, 0.95);
  transform: translate(-50%, 0);
}

.tooltip--top.tooltip--light .tooltip-arrow {
  border-top-color: var(--color-surface-1);
}

.tooltip--bottom .tooltip-arrow {
  border-bottom-color: rgba(15, 19, 28, 0.95);
  transform: translate(-50%, 0);
}

.tooltip--bottom.tooltip--light .tooltip-arrow {
  border-bottom-color: var(--color-surface-1);
}

.tooltip--left .tooltip-arrow {
  border-left-color: rgba(15, 19, 28, 0.95);
  transform: translate(0, -50%);
}

.tooltip--left.tooltip--light .tooltip-arrow {
  border-left-color: var(--color-surface-1);
}

.tooltip--right .tooltip-arrow {
  border-right-color: rgba(15, 19, 28, 0.95);
  transform: translate(0, -50%);
}

.tooltip--right.tooltip--light .tooltip-arrow {
  border-right-color: var(--color-surface-1);
}

/* Transitions */
.tooltip-fade-enter-active,
.tooltip-fade-leave-active {
  transition: opacity var(--duration-fast) var(--ease-out-quad);
}

.tooltip-fade-enter-from,
.tooltip-fade-leave-to {
  opacity: 0;
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .tooltip-fade-enter-active,
  .tooltip-fade-leave-active {
    transition: none;
  }
}
</style>
