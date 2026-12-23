<template>
  <div class="pagination" :class="{ 'pagination--simple': simple }">
    <button
      class="pagination-button"
      :class="{ 'pagination-button--disabled': currentPage === 1 }"
      :disabled="currentPage === 1"
      @click="handlePrevious"
      aria-label="上一页"
    >
      <svg width="16" height="16" viewBox="0 0 24 24" fill="none">
        <polyline
          points="15 18 9 12 15 6"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </svg>
      <span v-if="!simple" class="pagination-button-text">上一页</span>
    </button>

    <div v-if="!simple" class="pagination-pages">
      <button
        v-for="page in visiblePages"
        :key="page"
        class="pagination-page"
        :class="{
          'pagination-page--active': page === currentPage,
          'pagination-page--ellipsis': page === '...',
        }"
        :disabled="page === '...'"
        @click="handlePageClick(page)"
        :aria-label="`第${page}页`"
        :aria-current="page === currentPage ? 'page' : undefined"
      >
        {{ page }}
      </button>
    </div>

    <div v-if="simple" class="pagination-info">
      <span class="pagination-current">{{ currentPage }}</span>
      <span class="pagination-separator">/</span>
      <span class="pagination-total">{{ totalPages }}</span>
    </div>

    <button
      class="pagination-button"
      :class="{ 'pagination-button--disabled': currentPage === totalPages }"
      :disabled="currentPage === totalPages"
      @click="handleNext"
      aria-label="下一页"
    >
      <span v-if="!simple" class="pagination-button-text">下一页</span>
      <svg width="16" height="16" viewBox="0 0 24 24" fill="none">
        <polyline
          points="9 18 15 12 9 6"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </svg>
    </button>

    <div v-if="showJumper && !simple" class="pagination-jumper">
      <span class="pagination-jumper-label">跳至</span>
      <input
        v-model.number="jumpPage"
        type="number"
        class="pagination-jumper-input"
        :min="1"
        :max="totalPages"
        @keydown.enter="handleJump"
      />
      <span class="pagination-jumper-label">页</span>
    </div>

    <div v-if="showTotal && !simple" class="pagination-total-text">
      共 <strong>{{ total }}</strong> 条
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch } from "vue";

const props = defineProps({
  currentPage: {
    type: Number,
    default: 1,
  },
  total: {
    type: Number,
    required: true,
  },
  pageSize: {
    type: Number,
    default: 10,
  },
  maxVisible: {
    type: Number,
    default: 7,
  },
  simple: {
    type: Boolean,
    default: false,
  },
  showJumper: {
    type: Boolean,
    default: false,
  },
  showTotal: {
    type: Boolean,
    default: true,
  },
});

const emit = defineEmits(["update:currentPage", "change"]);

const jumpPage = ref("");

const totalPages = computed(() => {
  return Math.ceil(props.total / props.pageSize);
});

const visiblePages = computed(() => {
  const pages = [];
  const current = props.currentPage;
  const total = totalPages.value;
  const max = props.maxVisible;

  if (total <= max) {
    // 总页数小于最大显示数，显示全部
    for (let i = 1; i <= total; i++) {
      pages.push(i);
    }
  } else {
    // 总页数大于最大显示数，智能显示
    const half = Math.floor(max / 2);
    let start = Math.max(1, current - half);
    let end = Math.min(total, current + half);

    // 调整边界
    if (current <= half) {
      end = max;
    } else if (current >= total - half) {
      start = total - max + 1;
    }

    // 第一页
    if (start > 1) {
      pages.push(1);
      if (start > 2) {
        pages.push("...");
      }
    }

    // 中间页码
    for (let i = start; i <= end; i++) {
      pages.push(i);
    }

    // 最后一页
    if (end < total) {
      if (end < total - 1) {
        pages.push("...");
      }
      pages.push(total);
    }
  }

  return pages;
});

const handlePrevious = () => {
  if (props.currentPage > 1) {
    const newPage = props.currentPage - 1;
    emit("update:currentPage", newPage);
    emit("change", newPage);
  }
};

const handleNext = () => {
  if (props.currentPage < totalPages.value) {
    const newPage = props.currentPage + 1;
    emit("update:currentPage", newPage);
    emit("change", newPage);
  }
};

const handlePageClick = (page) => {
  if (page !== "..." && page !== props.currentPage) {
    emit("update:currentPage", page);
    emit("change", page);
  }
};

const handleJump = () => {
  const page = parseInt(jumpPage.value);
  if (page >= 1 && page <= totalPages.value && page !== props.currentPage) {
    emit("update:currentPage", page);
    emit("change", page);
  }
  jumpPage.value = "";
};

watch(
  () => props.currentPage,
  () => {
    jumpPage.value = "";
  }
);
</script>

<style scoped>
.pagination {
  display: flex;
  align-items: center;
  gap: var(--spacing-2);
  flex-wrap: wrap;
}

.pagination-button {
  display: flex;
  align-items: center;
  gap: var(--spacing-2);
  padding: var(--spacing-2) var(--spacing-3);
  background: var(--color-surface-2);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2);
  color: var(--color-text-2);
  font-size: var(--font-size-sm);
  font-weight: 500;
  cursor: pointer;
  transition: background-color var(--duration-fast) var(--ease-out-quad), border-color var(--duration-fast) var(--ease-out-quad), color var(--duration-fast) var(--ease-out-quad), opacity var(--duration-fast) var(--ease-out-quad), transform var(--duration-fast) var(--ease-out-quad), box-shadow var(--duration-fast) var(--ease-out-quad);
}

.pagination-button:hover:not(.pagination-button--disabled) {
  background: var(--color-surface-3);
  color: var(--color-text-1);
  border-color: var(--color-primary);
}

.pagination-button:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.pagination-button--disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.pagination-button-text {
  display: none;
}

@media (min-width: 640px) {
  .pagination-button-text {
    display: inline;
  }
}

.pagination-pages {
  display: flex;
  gap: var(--spacing-1);
}

.pagination-page {
  min-width: 36px;
  height: 36px;
  padding: 0 var(--spacing-2);
  background: var(--color-surface-2);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2);
  color: var(--color-text-2);
  font-size: var(--font-size-sm);
  font-weight: 500;
  cursor: pointer;
  transition: background-color var(--duration-fast) var(--ease-out-quad), border-color var(--duration-fast) var(--ease-out-quad), color var(--duration-fast) var(--ease-out-quad), opacity var(--duration-fast) var(--ease-out-quad), transform var(--duration-fast) var(--ease-out-quad), box-shadow var(--duration-fast) var(--ease-out-quad);
  display: flex;
  align-items: center;
  justify-content: center;
}

.pagination-page:hover:not(.pagination-page--active):not(.pagination-page--ellipsis) {
  background: var(--color-surface-3);
  color: var(--color-text-1);
  border-color: var(--color-primary);
  transform: translateY(-1px);
}

.pagination-page:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.pagination-page--active {
  background: var(--color-primary);
  border-color: var(--color-primary);
  color: white;
  font-weight: 600;
  cursor: default;
}

.pagination-page--ellipsis {
  background: transparent;
  border-color: transparent;
  cursor: default;
  pointer-events: none;
}

.pagination-info {
  display: flex;
  align-items: center;
  gap: var(--spacing-2);
  padding: 0 var(--spacing-3);
  font-size: var(--font-size-sm);
  color: var(--color-text-3);
}

.pagination-current {
  color: var(--color-primary);
  font-weight: 600;
}

.pagination-separator {
  color: var(--color-text-4);
}

.pagination-total {
  color: var(--color-text-3);
}

.pagination-jumper {
  display: flex;
  align-items: center;
  gap: var(--spacing-2);
  margin-left: var(--spacing-2);
}

.pagination-jumper-label {
  font-size: var(--font-size-sm);
  color: var(--color-text-3);
}

.pagination-jumper-input {
  width: 50px;
  height: 36px;
  padding: 0 var(--spacing-2);
  background: var(--color-surface-2);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2);
  color: var(--color-text-1);
  font-size: var(--font-size-sm);
  text-align: center;
  transition: background-color var(--duration-fast) var(--ease-out-quad), border-color var(--duration-fast) var(--ease-out-quad), color var(--duration-fast) var(--ease-out-quad), opacity var(--duration-fast) var(--ease-out-quad), transform var(--duration-fast) var(--ease-out-quad), box-shadow var(--duration-fast) var(--ease-out-quad);
}

.pagination-jumper-input:focus {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px rgba(59, 109, 255, 0.1);
}

.pagination-jumper-input::-webkit-inner-spin-button,
.pagination-jumper-input::-webkit-outer-spin-button {
  -webkit-appearance: none;
  margin: 0;
}

.pagination-total-text {
  margin-left: auto;
  font-size: var(--font-size-sm);
  color: var(--color-text-3);
}

.pagination-total-text strong {
  color: var(--color-primary);
  font-weight: 600;
}

/* Simple mode */
.pagination--simple {
  justify-content: center;
}

/* Responsive */
@media (max-width: 640px) {
  .pagination {
    justify-content: center;
  }

  .pagination-jumper,
  .pagination-total-text {
    display: none;
  }

  .pagination-page {
    min-width: 32px;
    height: 32px;
    font-size: var(--font-size-xs);
  }
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .pagination-button,
  .pagination-page,
  .pagination-jumper-input {
    transition: none;
  }

  .pagination-page:hover {
    transform: none;
  }
}
</style>
