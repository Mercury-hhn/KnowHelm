<template>
  <div class="notification-center">
    <button
      class="notification-trigger"
      :class="{ 'has-unread': unreadCount > 0 }"
      aria-label="通知中心"
      @click="togglePanel"
    >
      <svg width="20" height="20" viewBox="0 0 24 24" fill="none">
        <path
          d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
        <path
          d="M13.73 21a2 2 0 0 1-3.46 0"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </svg>
      <span v-if="unreadCount > 0" class="notification-badge">
        {{ unreadCount > 99 ? "99+" : unreadCount }}
      </span>
    </button>

    <Teleport to="body">
      <Transition name="notification-panel">
        <div
          v-if="isOpen"
          class="notification-panel"
          :style="panelStyle"
          @click.stop
        >
          <div class="notification-header">
            <h3 class="notification-title">通知</h3>
            <div class="notification-actions">
              <button
                v-if="unreadCount > 0"
                class="action-btn"
                aria-label="全部已读"
                @click="markAllAsRead"
              >
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none">
                  <polyline
                    points="20 6 9 17 4 12"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                </svg>
                全部已读
              </button>
              <button
                class="action-btn"
                aria-label="关闭"
                @click="isOpen = false"
              >
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none">
                  <line
                    x1="18"
                    y1="6"
                    x2="6"
                    y2="18"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                  />
                  <line
                    x1="6"
                    y1="6"
                    x2="18"
                    y2="18"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                  />
                </svg>
              </button>
            </div>
          </div>

          <div class="notification-tabs">
            <button
              v-for="tab in tabs"
              :key="tab.value"
              class="tab-btn"
              :class="{ active: activeTab === tab.value }"
              @click="activeTab = tab.value"
            >
              {{ tab.label }}
              <span v-if="tab.count > 0" class="tab-count">{{
                tab.count
              }}</span>
            </button>
          </div>

          <div class="notification-list">
            <div
              v-if="filteredNotifications.length === 0"
              class="empty-notifications"
            >
              <svg width="48" height="48" viewBox="0 0 24 24" fill="none">
                <circle
                  cx="12"
                  cy="12"
                  r="10"
                  stroke="currentColor"
                  stroke-width="2"
                />
                <line
                  x1="12"
                  y1="8"
                  x2="12"
                  y2="12"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                />
                <circle cx="12" cy="16" r="0.5" fill="currentColor" />
              </svg>
              <p>暂无通知</p>
            </div>

            <div
              v-for="notification in filteredNotifications"
              :key="notification.id"
              class="notification-item"
              :class="{
                'notification-item--unread': !notification.read,
                [`notification-item--${notification.type}`]: true,
              }"
              @click="handleNotificationClick(notification)"
            >
              <div
                class="notification-icon"
                :class="`icon--${notification.type}`"
              >
                <component :is="getIcon(notification.type)" />
              </div>
              <div class="notification-content">
                <div class="notification-text">
                  <h4 class="notification-message">{{ notification.title }}</h4>
                  <p class="notification-description">
                    {{ notification.description }}
                  </p>
                </div>
                <div class="notification-meta">
                  <span class="notification-time">{{
                    formatTime(notification.createdAt)
                  }}</span>
                  <span v-if="!notification.read" class="unread-dot"></span>
                </div>
              </div>
            </div>
          </div>

          <div class="notification-footer">
            <button class="view-all-btn" @click="viewAll">查看全部通知</button>
          </div>
        </div>
      </Transition>
    </Teleport>

    <div
      v-if="isOpen"
      class="notification-backdrop"
      @click="isOpen = false"
    ></div>
  </div>
</template>

<script setup>
import { ref, computed, h, onMounted, onBeforeUnmount } from "vue";
import { useRouter } from "vue-router";

const router = useRouter();

const props = defineProps({
  notifications: {
    type: Array,
    default: () => [],
  },
});

const emit = defineEmits(["mark-read", "mark-all-read", "view-all"]);

const isOpen = ref(false);
const activeTab = ref("all");
const panelStyle = ref({});

const tabs = [
  { label: "全部", value: "all", count: 0 },
  { label: "系统", value: "system", count: 0 },
  { label: "作业", value: "assignment", count: 0 },
  { label: "讨论", value: "discussion", count: 0 },
];

const unreadCount = computed(() => {
  return props.notifications.filter((n) => !n.read).length;
});

const filteredNotifications = computed(() => {
  if (activeTab.value === "all") {
    return props.notifications;
  }
  return props.notifications.filter((n) => n.type === activeTab.value);
});

const togglePanel = () => {
  isOpen.value = !isOpen.value;
  if (isOpen.value) {
    updatePanelPosition();
  }
};

const updatePanelPosition = () => {
  // Position panel below trigger button
  const trigger = document.querySelector(".notification-trigger");
  if (trigger) {
    const rect = trigger.getBoundingClientRect();
    panelStyle.value = {
      top: `${rect.bottom + 8}px`,
      right: `${window.innerWidth - rect.right}px`,
    };
  }
};

const handleNotificationClick = (notification) => {
  if (!notification.read) {
    emit("mark-read", notification.id);
  }
  if (notification.link) {
    router.push(notification.link);
    isOpen.value = false;
  }
};

const markAllAsRead = () => {
  emit("mark-all-read");
};

const viewAll = () => {
  emit("view-all");
  router.push("/notices");
  isOpen.value = false;
};

const formatTime = (date) => {
  if (!date) return "";
  const now = new Date();
  const time = new Date(date);
  const diff = Math.floor((now - time) / 1000);

  if (diff < 60) return "刚刚";
  if (diff < 3600) return `${Math.floor(diff / 60)}分钟前`;
  if (diff < 86400) return `${Math.floor(diff / 3600)}小时前`;
  if (diff < 604800) return `${Math.floor(diff / 86400)}天前`;

  return time.toLocaleDateString("zh-CN", {
    month: "numeric",
    day: "numeric",
  });
};

const getIcon = (type) => {
  const icons = {
    system: () =>
      h(
        "svg",
        { width: "20", height: "20", viewBox: "0 0 24 24", fill: "none" },
        [
          h("circle", {
            cx: "12",
            cy: "12",
            r: "10",
            stroke: "currentColor",
            "stroke-width": "2",
          }),
          h("line", {
            x1: "12",
            y1: "16",
            x2: "12",
            y2: "12",
            stroke: "currentColor",
            "stroke-width": "2",
            "stroke-linecap": "round",
          }),
          h("circle", { cx: "12", cy: "8", r: "0.5", fill: "currentColor" }),
        ],
      ),
    assignment: () =>
      h(
        "svg",
        { width: "20", height: "20", viewBox: "0 0 24 24", fill: "none" },
        [
          h("path", {
            d: "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z",
            stroke: "currentColor",
            "stroke-width": "2",
            "stroke-linecap": "round",
            "stroke-linejoin": "round",
          }),
          h("polyline", {
            points: "14 2 14 8 20 8",
            stroke: "currentColor",
            "stroke-width": "2",
            "stroke-linecap": "round",
            "stroke-linejoin": "round",
          }),
          h("line", {
            x1: "9",
            y1: "15",
            x2: "15",
            y2: "15",
            stroke: "currentColor",
            "stroke-width": "2",
            "stroke-linecap": "round",
          }),
        ],
      ),
    discussion: () =>
      h(
        "svg",
        { width: "20", height: "20", viewBox: "0 0 24 24", fill: "none" },
        [
          h("path", {
            d: "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z",
            stroke: "currentColor",
            "stroke-width": "2",
            "stroke-linecap": "round",
            "stroke-linejoin": "round",
          }),
        ],
      ),
  };
  return icons[type] || icons.system;
};

const handleClickOutside = (event) => {
  const panel = document.querySelector(".notification-panel");
  const trigger = document.querySelector(".notification-trigger");
  if (
    isOpen.value &&
    panel &&
    !panel.contains(event.target) &&
    trigger &&
    !trigger.contains(event.target)
  ) {
    isOpen.value = false;
  }
};

onMounted(() => {
  document.addEventListener("click", handleClickOutside);
  window.addEventListener("resize", updatePanelPosition);
  window.addEventListener("scroll", updatePanelPosition, true);
});

onBeforeUnmount(() => {
  document.removeEventListener("click", handleClickOutside);
  window.removeEventListener("resize", updatePanelPosition);
  window.removeEventListener("scroll", updatePanelPosition, true);
});
</script>

<style scoped>
.notification-center {
  position: relative;
}

.notification-trigger {
  position: relative;
  width: 40px;
  height: 40px;
  border-radius: var(--radius-circle);
  background: var(--color-surface-2);
  border: 1px solid var(--color-border);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--color-text-2);
  cursor: pointer;
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
}

.notification-trigger:hover {
  background: var(--color-surface-3);
  color: var(--color-text-1);
  transform: scale(1.05);
}

.notification-trigger.has-unread {
  animation: bellRing 2s var(--ease-in-out-quad) infinite;
}

@keyframes bellRing {
  0%,
  100% {
    transform: rotate(0deg);
  }
  10%,
  30% {
    transform: rotate(-10deg);
  }
  20%,
  40% {
    transform: rotate(10deg);
  }
  50% {
    transform: rotate(0deg);
  }
}

.notification-badge {
  position: absolute;
  top: -4px;
  right: -4px;
  min-width: 18px;
  height: 18px;
  padding: 0 4px;
  background: var(--color-seal);
  color: #ffffff;
  font-size: 10px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  border-radius: var(--radius-pill);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 1px 3px rgba(17, 22, 29, 0.22);
}

.notification-backdrop {
  position: fixed;
  inset: 0;
  z-index: var(--z-dropdown);
  background: transparent;
}

.notification-panel {
  position: fixed;
  z-index: calc(var(--z-dropdown) + 1);
  width: 420px;
  max-height: 600px;
  background: var(--surface-elevated);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-xl);
  box-shadow: var(--shadow-4);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.notification-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 18px 12px;
  border-bottom: 1px solid var(--border-subtle);
}

.notification-title {
  font-family: var(--font-serif);
  font-size: 1.0625rem;
  font-weight: 600;
  color: var(--text-primary);
  margin: 0;
}

.notification-actions {
  display: flex;
  gap: 8px;
}

.action-btn {
  padding: 6px 10px;
  background: var(--surface-2);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 4px;
  transition:
    background-color var(--transition-fast),
    color var(--transition-fast),
    border-color var(--transition-fast);
}

.action-btn:hover {
  background: var(--surface-3);
  color: var(--text-primary);
  border-color: var(--border-strong);
}

.notification-tabs {
  display: flex;
  padding: 8px 16px;
  gap: 6px;
  border-bottom: 1px solid var(--border-subtle);
  overflow-x: auto;
}

.tab-btn {
  padding: 6px 12px;
  background: transparent;
  border: none;
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: 500;
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    color var(--transition-fast);
  white-space: nowrap;
  display: flex;
  align-items: center;
  gap: 5px;
}

.tab-btn:hover {
  background: var(--surface-2);
  color: var(--text-primary);
}

.tab-btn.active {
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
}

.tab-count {
  font-size: 10px;
  font-variant-numeric: tabular-nums;
  padding: 1px 6px;
  background: var(--surface-2);
  border-radius: var(--radius-pill);
}

.tab-btn.active .tab-count {
  background: var(--color-primary);
  color: #ffffff;
}

.notification-list {
  flex: 1;
  overflow-y: auto;
  max-height: 400px;
}

.empty-notifications {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: var(--spacing-10);
  color: var(--color-text-4);
  text-align: center;
}

.empty-notifications svg {
  margin-bottom: var(--spacing-4);
}

.notification-item {
  display: flex;
  gap: 12px;
  padding: 14px 18px;
  border-bottom: 1px solid var(--border-subtle);
  cursor: pointer;
  transition: background-color var(--transition-fast);
}

.notification-item:hover {
  background: var(--surface-2);
}

.notification-item--unread {
  background: var(--color-primary-soft);
}

.notification-icon {
  flex-shrink: 0;
  width: 38px;
  height: 38px;
  border-radius: var(--radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--surface-2);
}

.icon--system {
  background: var(--color-primary-soft);
  color: var(--color-primary);
}

.icon--assignment {
  background: rgba(180, 118, 30, 0.12);
  color: var(--color-warning);
}

.icon--discussion {
  background: rgba(43, 122, 87, 0.12);
  color: var(--color-success);
}

.notification-content {
  flex: 1;
  min-width: 0;
}

.notification-text {
  margin-bottom: 6px;
}

.notification-message {
  font-size: var(--font-size-sm);
  font-weight: 600;
  color: var(--text-primary);
  margin: 0 0 4px 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.notification-description {
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
  margin: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.notification-meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.notification-time {
  font-size: var(--font-size-2xs);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

.unread-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--color-seal);
}

.notification-footer {
  padding: 10px 16px;
  border-top: 1px solid var(--border-subtle);
  background: var(--surface-2);
}

.view-all-btn {
  width: 100%;
  padding: 8px;
  background: transparent;
  border: none;
  color: var(--color-primary);
  font-size: var(--font-size-xs);
  font-weight: 600;
  cursor: pointer;
  transition: background-color var(--transition-fast);
  border-radius: var(--radius-md);
}

.view-all-btn:hover {
  background: var(--color-primary-soft);
}

/* Transitions */
.notification-panel-enter-active,
.notification-panel-leave-active {
  transition:
    opacity var(--transition-fast),
    transform var(--transition-fast);
}

.notification-panel-enter-from,
.notification-panel-leave-to {
  opacity: 0;
  transform: translateY(-8px);
}

/* Mobile */
@media (max-width: 640px) {
  .notification-panel {
    width: calc(100vw - 32px);
    max-width: 420px;
    right: 16px !important;
  }
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .notification-trigger,
  .notification-badge,
  .notification-panel-enter-active,
  .notification-panel-leave-active {
    animation: none;
    transition: none;
  }
}
</style>
