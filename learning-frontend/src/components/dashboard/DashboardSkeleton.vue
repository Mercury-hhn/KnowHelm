<template>
  <div class="dashboard-skeleton">
    <!-- Hero Banner Skeleton -->
    <div class="skeleton-banner">
      <div class="skeleton-banner-content">
        <div class="skeleton-text-group">
          <div class="skeleton-line skeleton-line--large"></div>
          <div class="skeleton-line skeleton-line--medium"></div>
        </div>
        <div class="skeleton-actions">
          <div class="skeleton-button"></div>
          <div class="skeleton-button"></div>
          <div class="skeleton-button"></div>
        </div>
      </div>
    </div>

    <!-- Stats Grid Skeleton -->
    <div class="skeleton-stats">
      <div
        v-for="i in 4"
        :key="`stat-${i}`"
        class="skeleton-stat-card"
      >
        <div class="skeleton-stat-icon"></div>
        <div class="skeleton-stat-content">
          <div class="skeleton-line skeleton-line--small"></div>
          <div class="skeleton-line skeleton-line--large"></div>
        </div>
      </div>
    </div>

    <!-- Main Grid Skeleton -->
    <div class="skeleton-grid">
      <!-- Left Column -->
      <div class="skeleton-left">
        <!-- Today Schedule Skeleton -->
        <div class="skeleton-card">
          <div class="skeleton-card-header">
            <div class="skeleton-line skeleton-line--medium"></div>
          </div>
          <div class="skeleton-schedule">
            <div
              v-for="i in 3"
              :key="`schedule-${i}`"
              class="skeleton-schedule-item"
            >
              <div class="skeleton-circle"></div>
              <div class="skeleton-schedule-content">
                <div class="skeleton-line skeleton-line--medium"></div>
                <div class="skeleton-line skeleton-line--small"></div>
              </div>
            </div>
          </div>
        </div>

        <!-- Chart Skeleton -->
        <div class="skeleton-card">
          <div class="skeleton-card-header">
            <div class="skeleton-line skeleton-line--medium"></div>
            <div class="skeleton-tabs">
              <div class="skeleton-tab"></div>
              <div class="skeleton-tab"></div>
            </div>
          </div>
          <div class="skeleton-chart"></div>
        </div>
      </div>

      <!-- Right Column -->
      <div class="skeleton-right">
        <!-- Todo List Skeleton -->
        <div class="skeleton-card">
          <div class="skeleton-card-header">
            <div class="skeleton-line skeleton-line--medium"></div>
          </div>
          <div class="skeleton-todos">
            <div
              v-for="i in 5"
              :key="`todo-${i}`"
              class="skeleton-todo-item"
            >
              <div class="skeleton-checkbox"></div>
              <div class="skeleton-todo-content">
                <div class="skeleton-line skeleton-line--medium"></div>
                <div class="skeleton-line skeleton-line--small"></div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Recent Courses Skeleton -->
    <div class="skeleton-card">
      <div class="skeleton-card-header">
        <div class="skeleton-line skeleton-line--medium"></div>
      </div>
      <div class="skeleton-courses">
        <div
          v-for="i in 4"
          :key="`course-${i}`"
          class="skeleton-course-card"
        >
          <div class="skeleton-course-cover"></div>
          <div class="skeleton-course-content">
            <div class="skeleton-line skeleton-line--medium"></div>
            <div class="skeleton-line skeleton-line--small"></div>
            <div class="skeleton-line skeleton-line--small"></div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
// Pure presentational skeleton component
</script>

<style scoped>
.dashboard-skeleton {
  min-height: 100vh;
  padding: var(--spacing-6);
  display: flex;
  flex-direction: column;
  gap: var(--spacing-6);
}

/* Skeleton Animation */
@keyframes shimmer {
  0% {
    background-position: -1000px 0;
  }
  100% {
    background-position: 1000px 0;
  }
}

.skeleton-line,
.skeleton-button,
.skeleton-stat-card,
.skeleton-stat-icon,
.skeleton-circle,
.skeleton-checkbox,
.skeleton-tab,
.skeleton-chart,
.skeleton-course-cover,
.skeleton-card {
  background: linear-gradient(
    90deg,
    var(--color-surface-2) 0%,
    var(--color-surface-3) 50%,
    var(--color-surface-2) 100%
  );
  background-size: 2000px 100%;
  animation: shimmer 2s infinite linear;
  border-radius: var(--radius-2);
}

/* Banner Skeleton */
.skeleton-banner {
  background: var(--gradient-primary);
  border-radius: var(--radius-3);
  padding: var(--spacing-8) var(--spacing-6);
  min-height: 200px;
  position: relative;
  overflow: hidden;
}

.skeleton-banner::after {
  content: "";
  position: absolute;
  inset: 0;
  background: linear-gradient(
    90deg,
    transparent 0%,
    rgba(255, 255, 255, 0.1) 50%,
    transparent 100%
  );
  background-size: 2000px 100%;
  animation: shimmer 2s infinite linear;
}

.skeleton-banner-content {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--spacing-6);
}

.skeleton-text-group {
  display: flex;
  flex-direction: column;
  gap: var(--spacing-3);
  flex: 1;
}

.skeleton-actions {
  display: flex;
  gap: var(--spacing-3);
}

.skeleton-button {
  width: 120px;
  height: 40px;
  border-radius: var(--radius-pill);
  background: rgba(255, 255, 255, 0.2);
}

/* Stats Skeleton */
.skeleton-stats {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: var(--spacing-5);
}

.skeleton-stat-card {
  padding: var(--spacing-5);
  border-radius: var(--radius-3);
  display: flex;
  align-items: center;
  gap: var(--spacing-4);
  min-height: 120px;
}

.skeleton-stat-icon {
  width: 48px;
  height: 48px;
  border-radius: var(--radius-circle);
  flex-shrink: 0;
}

.skeleton-stat-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: var(--spacing-2);
}

/* Main Grid */
.skeleton-grid {
  display: grid;
  grid-template-columns: 2fr 1fr;
  gap: var(--spacing-6);
}

.skeleton-left,
.skeleton-right {
  display: flex;
  flex-direction: column;
  gap: var(--spacing-6);
}

/* Card Skeleton */
.skeleton-card {
  padding: var(--spacing-5);
  border-radius: var(--radius-3);
  min-height: 300px;
}

.skeleton-card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--spacing-4);
  padding-bottom: var(--spacing-3);
  border-bottom: 1px solid var(--color-border);
}

.skeleton-tabs {
  display: flex;
  gap: var(--spacing-2);
}

.skeleton-tab {
  width: 80px;
  height: 32px;
  border-radius: var(--radius-pill);
}

/* Lines */
.skeleton-line {
  height: 16px;
  border-radius: var(--radius-1);
}

.skeleton-line--small {
  width: 120px;
  height: 14px;
}

.skeleton-line--medium {
  width: 180px;
  height: 16px;
}

.skeleton-line--large {
  width: 240px;
  height: 24px;
}

/* Schedule Skeleton */
.skeleton-schedule {
  display: flex;
  flex-direction: column;
  gap: var(--spacing-4);
}

.skeleton-schedule-item {
  display: flex;
  align-items: flex-start;
  gap: var(--spacing-3);
}

.skeleton-circle {
  width: 12px;
  height: 12px;
  border-radius: var(--radius-circle);
  flex-shrink: 0;
  margin-top: 4px;
}

.skeleton-schedule-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: var(--spacing-2);
}

/* Chart Skeleton */
.skeleton-chart {
  height: 280px;
  border-radius: var(--radius-2);
}

/* Todo Skeleton */
.skeleton-todos {
  display: flex;
  flex-direction: column;
  gap: var(--spacing-3);
}

.skeleton-todo-item {
  display: flex;
  align-items: flex-start;
  gap: var(--spacing-3);
  padding: var(--spacing-3);
  background: var(--color-surface-2);
  border-radius: var(--radius-2);
}

.skeleton-checkbox {
  width: 20px;
  height: 20px;
  border-radius: var(--radius-1);
  flex-shrink: 0;
}

.skeleton-todo-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: var(--spacing-2);
}

/* Courses Skeleton */
.skeleton-courses {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: var(--spacing-4);
}

.skeleton-course-card {
  background: var(--color-surface-2);
  border-radius: var(--radius-2);
  overflow: hidden;
}

.skeleton-course-cover {
  width: 100%;
  height: 160px;
  background: var(--color-surface-3);
}

.skeleton-course-content {
  padding: var(--spacing-4);
  display: flex;
  flex-direction: column;
  gap: var(--spacing-2);
}

/* Responsive */
@media (max-width: 1200px) {
  .skeleton-grid {
    grid-template-columns: 1fr;
  }

  .skeleton-stats {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 768px) {
  .dashboard-skeleton {
    padding: var(--spacing-4);
    gap: var(--spacing-4);
  }

  .skeleton-stats {
    grid-template-columns: 1fr;
  }

  .skeleton-banner-content {
    flex-direction: column;
    align-items: flex-start;
  }

  .skeleton-actions {
    width: 100%;
    flex-direction: column;
  }

  .skeleton-button {
    width: 100%;
  }

  .skeleton-courses {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .dashboard-skeleton {
    padding: var(--spacing-3);
  }
}

/* Reduced Motion */
@media (prefers-reduced-motion: reduce) {
  .skeleton-line,
  .skeleton-button,
  .skeleton-stat-card,
  .skeleton-stat-icon,
  .skeleton-circle,
  .skeleton-checkbox,
  .skeleton-tab,
  .skeleton-chart,
  .skeleton-course-cover,
  .skeleton-card,
  .skeleton-banner::after {
    animation: none;
  }
}
</style>
