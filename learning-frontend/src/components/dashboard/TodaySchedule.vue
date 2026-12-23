<template>
  <div class="today-schedule">
    <div class="schedule-header">
      <h3 class="schedule-title">今日课程</h3>
      <span class="schedule-date">{{ todayDate }}</span>
    </div>

    <div v-if="courses.length === 0" class="empty-state">
      <el-icon :size="48">
        <Calendar />
      </el-icon>
      <p>今天没有课程安排</p>
    </div>

    <div v-else class="schedule-timeline">
      <div
        v-for="course in courses"
        :key="course.id"
        class="timeline-item"
        :class="`status-${course.status}`"
        @click="handleCourseClick(course)"
      >
        <div class="timeline-marker">
          <div class="marker-dot"></div>
          <div class="marker-line"></div>
        </div>
        <div class="timeline-content">
          <div class="course-time">{{ course.startTime }} - {{ course.endTime }}</div>
          <div class="course-name">{{ course.name }}</div>
          <div class="course-meta">
            <span class="course-teacher">
              <User />
              {{ course.teacherName }}
            </span>
            <span class="course-location">
              <Location />
              {{ course.location }}
            </span>
          </div>
          <div class="course-status-badge">
            <span v-if="course.status === 'completed'" class="badge completed">已完成</span>
            <span v-else-if="course.status === 'active'" class="badge active">进行中</span>
            <span v-else class="badge upcoming">即将开始</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from "vue";
import { Calendar, User, Location } from "@element-plus/icons-vue";

const props = defineProps({
  courses: {
    type: Array,
    default: () => [],
  },
});

const emit = defineEmits(["course-click"]);

const todayDate = computed(() => {
  const today = new Date();
  const weekdays = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];
  const month = today.getMonth() + 1;
  const date = today.getDate();
  const weekday = weekdays[today.getDay()];
  return `${month}月${date}日 ${weekday}`;
});

function handleCourseClick(course) {
  emit("course-click", course);
}
</script>

<style scoped>
.today-schedule {
  background: var(--color-surface-1);
  border-radius: var(--radius-3);
  padding: var(--spacing-5);
  box-shadow: var(--shadow-1);
  border: 1px solid var(--color-border);
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
}

.today-schedule:hover {
  box-shadow: var(--shadow-2);
}

.schedule-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--spacing-5);
  padding-bottom: var(--spacing-3);
  border-bottom: 2px solid var(--color-divider);
}

.schedule-title {
  font-size: var(--font-size-lg);
  font-weight: 700;
  color: var(--color-text-1);
  margin: 0;
  letter-spacing: -0.01em;
}

.schedule-date {
  font-size: var(--font-size-sm);
  color: var(--color-text-3);
  font-weight: var(--font-weight-medium);
  padding: var(--spacing-1) var(--spacing-3);
  background: var(--color-surface-2);
  border-radius: var(--radius-pill);
}

.empty-state {
  text-align: center;
  padding: var(--spacing-8) var(--spacing-4);
  color: var(--color-text-3);
}

.empty-state .el-icon {
  margin-bottom: var(--spacing-3);
  opacity: 0.5;
}

.empty-state p {
  margin: 0;
  font-size: var(--font-size-base);
}

.schedule-timeline {
  position: relative;
}

.timeline-item {
  position: relative;
  display: flex;
  gap: var(--spacing-4);
  cursor: pointer;
  padding: var(--spacing-4);
  margin: 0 calc(var(--spacing-4) * -1);
  border-radius: var(--radius-2);
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
  animation: timelineSlideIn 0.4s var(--ease-out-quad) backwards;
}

.timeline-item:nth-child(1) { animation-delay: 0s; }
.timeline-item:nth-child(2) { animation-delay: 0.1s; }
.timeline-item:nth-child(3) { animation-delay: 0.2s; }
.timeline-item:nth-child(4) { animation-delay: 0.3s; }

@keyframes timelineSlideIn {
  from {
    opacity: 0;
    transform: translateX(-20px);
  }
  to {
    opacity: 1;
    transform: translateX(0);
  }
}

.timeline-item:hover {
  background: var(--color-surface-2);
  transform: translateX(4px);
}

.timeline-marker {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-top: var(--spacing-1);
}

.marker-dot {
  width: 14px;
  height: 14px;
  border-radius: var(--radius-circle);
  border: 3px solid var(--color-surface-1);
  background: var(--color-text-4);
  position: relative;
  z-index: 2;
  flex-shrink: 0;
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
  box-shadow: 0 0 0 0 rgba(59, 109, 255, 0);
}

.marker-line {
  width: 2px;
  flex: 1;
  background: var(--color-divider);
  margin-top: var(--spacing-2);
  transition: background var(--duration-normal) var(--ease-out-quad);
}

.timeline-item:last-child .marker-line {
  display: none;
}

/* Status: Completed */
.timeline-item.status-completed .marker-dot {
  background: var(--color-text-4);
  border-color: var(--color-surface-1);
}

.timeline-item.status-completed .timeline-content {
  opacity: 0.6;
}

/* Status: Active */
.timeline-item.status-active .marker-dot {
  background: var(--color-primary);
  border-color: var(--color-surface-1);
  box-shadow: 0 0 0 4px rgba(59, 109, 255, 0.2);
  animation: pulse 2s ease-in-out infinite;
}

@keyframes pulse {
  0%, 100% {
    box-shadow: 0 0 0 0 rgba(59, 109, 255, 0.4);
  }
  50% {
    box-shadow: 0 0 0 8px rgba(59, 109, 255, 0);
  }
}

.timeline-item.status-active .marker-line {
  background: linear-gradient(to bottom, var(--color-primary) 0%, var(--color-divider) 100%);
}

/* Status: Upcoming */
.timeline-item.status-upcoming .marker-dot {
  background: transparent;
  border-color: var(--color-primary);
  border-width: 2px;
}

.timeline-item:hover .marker-dot {
  transform: scale(1.2);
}

.timeline-content {
  flex: 1;
  min-width: 0;
  transition: opacity var(--duration-normal) var(--ease-out-quad);
}

.course-time {
  font-size: var(--font-size-sm);
  color: var(--color-text-3);
  font-weight: var(--font-weight-medium);
  margin-bottom: var(--spacing-1);
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.01em;
}

.course-name {
  font-size: var(--font-size-base);
  font-weight: 600;
  color: var(--color-text-1);
  margin-bottom: var(--spacing-2);
  line-height: 1.4;
}

.course-meta {
  display: flex;
  align-items: center;
  gap: var(--spacing-4);
  margin-bottom: var(--spacing-2);
  flex-wrap: wrap;
}

.course-teacher,
.course-location {
  display: flex;
  align-items: center;
  gap: var(--spacing-1);
  font-size: var(--font-size-sm);
  color: var(--color-text-3);
}

.course-teacher .el-icon,
.course-location .el-icon {
  font-size: 14px;
}

.course-status-badge {
  display: inline-block;
}

.badge {
  display: inline-block;
  padding: var(--spacing-1) var(--spacing-3);
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: 600;
  letter-spacing: 0.02em;
  transition: background-color var(--duration-normal) var(--ease-out-quad), border-color var(--duration-normal) var(--ease-out-quad), color var(--duration-normal) var(--ease-out-quad), opacity var(--duration-normal) var(--ease-out-quad), transform var(--duration-normal) var(--ease-out-quad), box-shadow var(--duration-normal) var(--ease-out-quad);
}

.badge.completed {
  background: var(--color-surface-3);
  color: var(--color-text-4);
}

.badge.active {
  background: rgba(59, 109, 255, 0.15);
  color: var(--color-primary);
  animation: badgePulse 2s ease-in-out infinite;
}

@keyframes badgePulse {
  0%, 100% {
    background: rgba(59, 109, 255, 0.15);
  }
  50% {
    background: rgba(59, 109, 255, 0.25);
  }
}

.badge.upcoming {
  background: rgba(56, 189, 248, 0.15);
  color: var(--color-info);
}

.timeline-item:hover .badge {
  transform: scale(1.05);
}

/* 响应式 */
@media (max-width: 768px) {
  .today-schedule {
    padding: var(--spacing-4);
  }

  .schedule-header {
    flex-direction: column;
    align-items: flex-start;
    gap: var(--spacing-2);
  }

  .timeline-item {
    padding: var(--spacing-3);
    margin: 0 calc(var(--spacing-3) * -1);
  }

  .course-meta {
    flex-direction: column;
    align-items: flex-start;
    gap: var(--spacing-1);
  }
}

@media (max-width: 640px) {
  .schedule-date {
    font-size: var(--font-size-xs);
  }

  .timeline-item {
    gap: var(--spacing-3);
  }

  .marker-dot {
    width: 12px;
    height: 12px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .timeline-item,
  .marker-dot,
  .badge.active {
    animation: none;
  }

  .timeline-item:hover,
  .timeline-item:hover .marker-dot,
  .timeline-item:hover .badge {
    transform: none;
  }
}
</style>
