<template>
  <div class="skeleton-loader" :class="skeletonClass">
    <div class="skeleton-shimmer"></div>
  </div>
</template>

<script setup>
import { computed } from "vue";

const props = defineProps({
  variant: {
    type: String,
    default: "text",
    validator: (value) => ["text", "title", "circle", "rect", "card"].includes(value),
  },
  width: {
    type: String,
    default: "100%",
  },
  height: {
    type: String,
    default: null,
  },
  count: {
    type: Number,
    default: 1,
  },
});

const skeletonClass = computed(() => {
  return `skeleton-${props.variant}`;
});

const skeletonStyle = computed(() => {
  const style = {
    width: props.width,
  };
  if (props.height) {
    style.height = props.height;
  }
  return style;
});
</script>

<style scoped>
.skeleton-loader {
  position: relative;
  background: var(--color-surface-3);
  overflow: hidden;
  animation: skeleton-pulse 1.5s ease-in-out infinite;
}

.skeleton-shimmer {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  background: linear-gradient(
    90deg,
    transparent 0%,
    rgba(226, 232, 240, 0.05) 50%,
    transparent 100%
  );
  animation: skeleton-shimmer 1.5s ease-in-out infinite;
}

/* Variant Styles */
.skeleton-text {
  height: 1rem;
  border-radius: var(--radius-1);
}

.skeleton-title {
  height: 1.5rem;
  border-radius: var(--radius-1);
}

.skeleton-circle {
  border-radius: var(--radius-circle);
  aspect-ratio: 1;
}

.skeleton-rect {
  border-radius: var(--radius-2);
}

.skeleton-card {
  border-radius: var(--radius-3);
  min-height: 200px;
}

/* Animations */
@keyframes skeleton-pulse {
  0%, 100% {
    opacity: 1;
  }
  50% {
    opacity: 0.6;
  }
}

@keyframes skeleton-shimmer {
  0% {
    transform: translateX(-100%);
  }
  100% {
    transform: translateX(100%);
  }
}
</style>
