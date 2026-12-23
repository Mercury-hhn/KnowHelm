<template>
  <div
    ref="dropdownRef"
    class="dropdown"
    :class="{ 'dropdown--open': isOpen }"
  >
    <div
      class="dropdown-trigger"
      @click="handleToggle"
      @mouseenter="trigger === 'hover' && handleMouseEnter()"
      @mouseleave="trigger === 'hover' && handleMouseLeave()"
    >
      <slot name="trigger">
        <Button>
          {{ triggerText }}
          <template #icon>
            <svg
              width="16"
              height="16"
              viewBox="0 0 16 16"
              fill="none"
              :style="{ transform: isOpen ? 'rotate(180deg)' : 'rotate(0deg)', transition: 'transform 0.2s' }"
            >
              <path d="M4 6l4 4 4-4" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
          </template>
        </Button>
      </slot>
    </div>

    <Teleport to="body">
      <Transition name="dropdown-fade">
        <div
          v-if="isOpen"
          ref="menuRef"
          class="dropdown-menu"
          :class="placementClass"
          :style="menuStyle"
          @mouseenter="trigger === 'hover' && clearHideTimeout()"
          @mouseleave="trigger === 'hover' && handleMouseLeave()"
        >
          <div class="dropdown-content">
            <slot />
          </div>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from "vue";
import Button from "./Button.vue";

const props = defineProps({
  trigger: {
    type: String,
    default: "click",
    validator: (value) => ["click", "hover"].includes(value),
  },
  placement: {
    type: String,
    default: "bottom-start",
    validator: (value) =>
      ["bottom-start", "bottom-end", "top-start", "top-end", "left-start", "right-start"].includes(value),
  },
  triggerText: {
    type: String,
    default: "Dropdown",
  },
  disabled: {
    type: Boolean,
    default: false,
  },
  hideOnClick: {
    type: Boolean,
    default: true,
  },
});

const emit = defineEmits(["command", "visible-change"]);

const dropdownRef = ref(null);
const menuRef = ref(null);
const isOpen = ref(false);
const menuStyle = ref({});

let hideTimeout = null;

const placementClass = computed(() => `dropdown-menu--${props.placement}`);

const handleToggle = () => {
  if (props.disabled) return;
  if (props.trigger === "click") {
    isOpen.value = !isOpen.value;
  }
};

const handleMouseEnter = () => {
  if (props.disabled) return;
  clearHideTimeout();
  isOpen.value = true;
};

const handleMouseLeave = () => {
  if (props.disabled) return;
  hideTimeout = setTimeout(() => {
    isOpen.value = false;
  }, 200);
};

const clearHideTimeout = () => {
  if (hideTimeout) {
    clearTimeout(hideTimeout);
    hideTimeout = null;
  }
};

const handleClickOutside = (event) => {
  if (
    dropdownRef.value &&
    !dropdownRef.value.contains(event.target) &&
    menuRef.value &&
    !menuRef.value.contains(event.target)
  ) {
    isOpen.value = false;
  }
};

const handleEscape = (event) => {
  if (event.key === "Escape" && isOpen.value) {
    isOpen.value = false;
  }
};

const updatePosition = () => {
  if (!dropdownRef.value || !menuRef.value) return;

  const triggerRect = dropdownRef.value.getBoundingClientRect();
  const menuRect = menuRef.value.getBoundingClientRect();
  const spacing = 4;

  let top = 0;
  let left = 0;

  switch (props.placement) {
    case "bottom-start":
      top = triggerRect.bottom + spacing;
      left = triggerRect.left;
      break;
    case "bottom-end":
      top = triggerRect.bottom + spacing;
      left = triggerRect.right - menuRect.width;
      break;
    case "top-start":
      top = triggerRect.top - menuRect.height - spacing;
      left = triggerRect.left;
      break;
    case "top-end":
      top = triggerRect.top - menuRect.height - spacing;
      left = triggerRect.right - menuRect.width;
      break;
    case "left-start":
      top = triggerRect.top;
      left = triggerRect.left - menuRect.width - spacing;
      break;
    case "right-start":
      top = triggerRect.top;
      left = triggerRect.right + spacing;
      break;
  }

  // Boundary adjustments
  const padding = 8;
  if (left < padding) left = padding;
  if (left + menuRect.width > window.innerWidth - padding) {
    left = window.innerWidth - menuRect.width - padding;
  }
  if (top < padding) top = padding;
  if (top + menuRect.height > window.innerHeight - padding) {
    top = window.innerHeight - menuRect.height - padding;
  }

  menuStyle.value = {
    top: `${top}px`,
    left: `${left}px`,
  };
};

watch(isOpen, (newValue) => {
  emit("visible-change", newValue);
  if (newValue) {
    nextTick(() => {
      updatePosition();
      window.addEventListener("scroll", updatePosition, true);
      window.addEventListener("resize", updatePosition);
    });
  } else {
    window.removeEventListener("scroll", updatePosition, true);
    window.removeEventListener("resize", updatePosition);
  }
});

onMounted(() => {
  document.addEventListener("click", handleClickOutside);
  document.addEventListener("keydown", handleEscape);
});

onBeforeUnmount(() => {
  document.removeEventListener("click", handleClickOutside);
  document.removeEventListener("keydown", handleEscape);
  clearHideTimeout();
});

defineExpose({
  handleCommand: (command) => {
    emit("command", command);
    if (props.hideOnClick) {
      isOpen.value = false;
    }
  },
});
</script>

<style scoped>
.dropdown {
  position: relative;
  display: inline-block;
}

.dropdown-trigger {
  cursor: pointer;
}

.dropdown-menu {
  position: fixed;
  z-index: var(--z-dropdown);
  min-width: 160px;
  background: var(--color-surface-1);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2);
  box-shadow: var(--shadow-3);
  overflow: hidden;
}

.dropdown-content {
  padding: var(--spacing-2) 0;
  max-height: 400px;
  overflow-y: auto;
}

/* Transitions */
.dropdown-fade-enter-active,
.dropdown-fade-leave-active {
  transition: background-color var(--duration-fast) var(--ease-out-quad), border-color var(--duration-fast) var(--ease-out-quad), color var(--duration-fast) var(--ease-out-quad), opacity var(--duration-fast) var(--ease-out-quad), transform var(--duration-fast) var(--ease-out-quad), box-shadow var(--duration-fast) var(--ease-out-quad);
}

.dropdown-fade-enter-from,
.dropdown-fade-leave-to {
  opacity: 0;
  transform: translateY(-8px);
}

.dropdown-menu--top-start.dropdown-fade-enter-from,
.dropdown-menu--top-end.dropdown-fade-enter-from {
  transform: translateY(8px);
}

/* Scrollbar */
.dropdown-content::-webkit-scrollbar {
  width: 6px;
}

.dropdown-content::-webkit-scrollbar-track {
  background: var(--color-surface-2);
}

.dropdown-content::-webkit-scrollbar-thumb {
  background: var(--color-surface-4);
  border-radius: var(--radius-pill);
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .dropdown-fade-enter-active,
  .dropdown-fade-leave-active {
    transition: none;
  }

  .dropdown-fade-enter-from,
  .dropdown-fade-leave-to {
    transform: none;
  }
}
</style>
