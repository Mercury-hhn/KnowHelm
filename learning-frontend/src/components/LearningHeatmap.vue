<template>
  <div class="learning-heatmap">
    <div class="heatmap-header">
      <h3>
        <Flame :size="20" />
        {{ t("sharedComponents.learningHeatmap.title") }}
      </h3>
      <div class="year-selector">
        <button type="button" @click="changeYear(-1)" :disabled="year <= 2020">
          <ChevronLeft :size="18" />
        </button>
        <span>{{ year }}</span>
        <button
          type="button"
          @click="changeYear(1)"
          :disabled="year >= currentYear"
        >
          <ChevronRight :size="18" />
        </button>
      </div>
    </div>

    <div class="heatmap-stats">
      <div class="stat">
        <span class="value">{{ totalDays }}</span>
        <span class="label">{{
          t("sharedComponents.learningHeatmap.studyDays")
        }}</span>
      </div>
      <div class="stat">
        <span class="value">{{ currentStreak }}</span>
        <span class="label">{{
          t("sharedComponents.learningHeatmap.currentStreak")
        }}</span>
      </div>
      <div class="stat">
        <span class="value">{{ longestStreak }}</span>
        <span class="label">{{
          t("sharedComponents.learningHeatmap.longestStreak")
        }}</span>
      </div>
    </div>

    <div class="heatmap-container" ref="containerRef">
      <div class="month-labels">
        <span v-for="(month, index) in monthLabels" :key="index">{{
          month
        }}</span>
      </div>

      <div class="heatmap-grid">
        <div class="weekday-labels">
          <span></span>
          <span>{{ t("sharedComponents.learningHeatmap.weekdays.mon") }}</span>
          <span></span>
          <span>{{ t("sharedComponents.learningHeatmap.weekdays.wed") }}</span>
          <span></span>
          <span>{{ t("sharedComponents.learningHeatmap.weekdays.fri") }}</span>
          <span></span>
        </div>
        <div class="cells-container">
          <div
            v-for="(week, weekIndex) in weeks"
            :key="weekIndex"
            class="week-column"
          >
            <div
              v-for="(day, dayIndex) in week"
              :key="dayIndex"
              class="cell"
              :class="getCellClass(day)"
              :title="getCellTitle(day)"
              @click="day && $emit('dayClick', day)"
            ></div>
          </div>
        </div>
      </div>

      <div class="legend">
        <span>{{ t("sharedComponents.learningHeatmap.less") }}</span>
        <div class="legend-cells">
          <div class="cell level-0"></div>
          <div class="cell level-1"></div>
          <div class="cell level-2"></div>
          <div class="cell level-3"></div>
          <div class="cell level-4"></div>
        </div>
        <span>{{ t("sharedComponents.learningHeatmap.more") }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, watch } from "vue";
import { useI18n } from "vue-i18n";
import { Flame, ChevronLeft, ChevronRight } from "lucide-vue-next";
import http from "@/api/http";
import notify from "@/utils/notify";

const props = defineProps({
  userId: { type: [String, Number], default: null },
});

const emit = defineEmits(["dayClick"]);
const { t, tm, locale } = useI18n();

const containerRef = ref(null);
const currentYear = new Date().getFullYear();
const year = ref(currentYear);
const heatmapData = ref([]);
const loading = ref(false);

const monthLabels = computed(() =>
  tm("sharedComponents.learningHeatmap.months"),
);

const weeks = computed(() => {
  const result = [];
  const startDate = new Date(year.value, 0, 1);
  const endDate = new Date(year.value, 11, 31);

  const firstDay = startDate.getDay();
  startDate.setDate(startDate.getDate() - firstDay);

  let currentDate = new Date(startDate);
  let currentWeek = [];

  while (currentDate <= endDate || currentWeek.length > 0) {
    if (currentWeek.length === 7) {
      result.push(currentWeek);
      currentWeek = [];
    }

    if (currentDate <= endDate) {
      const dateStr = formatDate(currentDate);
      const dayData = heatmapData.value.find((d) => d.date === dateStr);

      if (currentDate.getFullYear() === year.value) {
        currentWeek.push({
          date: dateStr,
          count: dayData?.count || 0,
          level: dayData?.level || 0,
        });
      } else {
        currentWeek.push(null);
      }
    }

    currentDate.setDate(currentDate.getDate() + 1);
  }

  if (currentWeek.length > 0) {
    while (currentWeek.length < 7) {
      currentWeek.push(null);
    }
    result.push(currentWeek);
  }

  return result;
});

const totalDays = computed(() => {
  return heatmapData.value.filter((d) => d.count > 0).length;
});

const currentStreak = computed(() => {
  let streak = 0;
  const today = formatDate(new Date());
  const sortedDays = [...heatmapData.value]
    .filter((d) => d.count > 0)
    .sort((a, b) => b.date.localeCompare(a.date));

  for (let i = 0; i < sortedDays.length; i++) {
    const expectedDate = new Date();
    expectedDate.setDate(expectedDate.getDate() - i);
    if (sortedDays[i]?.date === formatDate(expectedDate)) {
      streak++;
    } else {
      break;
    }
  }
  return streak;
});

const longestStreak = computed(() => {
  let maxStreak = 0;
  let currentStreak = 0;
  let prevDate = null;

  const sortedDays = [...heatmapData.value]
    .filter((d) => d.count > 0)
    .sort((a, b) => a.date.localeCompare(b.date));

  for (const day of sortedDays) {
    if (prevDate) {
      const prev = new Date(prevDate);
      const curr = new Date(day.date);
      const diff = (curr - prev) / (1000 * 60 * 60 * 24);

      if (diff === 1) {
        currentStreak++;
      } else {
        currentStreak = 1;
      }
    } else {
      currentStreak = 1;
    }

    maxStreak = Math.max(maxStreak, currentStreak);
    prevDate = day.date;
  }

  return maxStreak;
});

const formatDate = (date) => {
  const d = new Date(date);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};

const getCellClass = (day) => {
  if (!day) return "empty";
  return `level-${day.level}`;
};

const getCellTitle = (day) => {
  if (!day) return "";
  const minutes = day.count;
  if (minutes === 0)
    return t("sharedComponents.learningHeatmap.noRecord", { date: day.date });
  const hours = Math.floor(minutes / 60);
  const mins = minutes % 60;
  if (locale.value === "zh-CN") {
    const duration =
      hours > 0
        ? t("sharedComponents.learningHeatmap.durationHoursMinutes", {
            hours,
            minutes: mins,
          })
        : t("sharedComponents.learningHeatmap.durationMinutes", {
            minutes: mins,
          });
    return t("sharedComponents.learningHeatmap.cellTitle", {
      date: day.date,
      duration,
    });
  }
  const duration = hours > 0 ? `${hours}h ${mins}m` : `${mins}m`;
  return t("sharedComponents.learningHeatmap.cellTitle", {
    date: day.date,
    duration,
  });
};

const changeYear = (delta) => {
  year.value += delta;
};

const loadHeatmapData = async () => {
  loading.value = true;
  try {
    const { data } = await http.get("/api/stats/heatmap", {
      params: { year: year.value },
    });
    heatmapData.value = data.data?.data || [];
  } catch (err) {
    console.error("[LearningHeatmap] load failed:", err);
    heatmapData.value = [];
    notify.warning(
      err?.response?.data?.msg ||
        t("sharedComponents.learningHeatmap.loadFailed"),
    );
  } finally {
    loading.value = false;
  }
};

watch(year, () => {
  loadHeatmapData();
});

onMounted(() => {
  loadHeatmapData();
});
</script>

<style scoped>
.learning-heatmap {
  background: var(--surface-1);
  border-radius: 16px;
  padding: 24px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06);
}

.heatmap-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.heatmap-header h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 1.1rem;
  font-weight: 600;
}

.heatmap-header h3 svg {
  color: #f59e0b;
}

.year-selector {
  display: flex;
  align-items: center;
  gap: 12px;
}

.year-selector button {
  background: none;
  border: none;
  color: var(--color-muted);
  cursor: pointer;
  padding: 4px;
  border-radius: 4px;
  transition:
    background 0.2s,
    color 0.2s,
    opacity 0.2s;
}

.year-selector button:hover:not(:disabled) {
  background: var(--surface-2);
  color: var(--color-text);
}

.year-selector button:disabled {
  opacity: 0.3;
  cursor: not-allowed;
}

.year-selector span {
  font-weight: 600;
  font-size: 1rem;
}

/* 统计数据 */
.heatmap-stats {
  display: flex;
  gap: 32px;
  margin-bottom: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid #eee;
}

.heatmap-stats .stat {
  display: flex;
  flex-direction: column;
}

.heatmap-stats .value {
  font-size: 1.5rem;
  font-weight: 700;
  color: var(--color-primary);
}

.heatmap-stats .label {
  font-size: 0.85rem;
  color: var(--color-muted);
}

/* 热力图容器 */
.heatmap-container {
  overflow-x: auto;
}

.month-labels {
  display: flex;
  gap: 0;
  margin-left: 28px;
  margin-bottom: 4px;
  font-size: 0.75rem;
  color: var(--color-muted);
}

.month-labels span {
  flex: 1;
  min-width: calc(53px * 4.5);
}

.heatmap-grid {
  display: flex;
  gap: 4px;
}

.weekday-labels {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 0.7rem;
  color: var(--color-muted);
  padding-right: 4px;
}

.weekday-labels span {
  height: 11px;
  line-height: 11px;
}

.cells-container {
  display: flex;
  gap: 3px;
}

.week-column {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.cell {
  width: 11px;
  height: 11px;
  border-radius: 2px;
  cursor: pointer;
  transition:
    transform 0.2s,
    outline-color 0.2s;
}

.cell:hover {
  transform: scale(1.3);
  outline: 1px solid rgba(0, 0, 0, 0.3);
}

.cell.empty {
  background: transparent;
  cursor: default;
}

.cell.empty:hover {
  transform: none;
  outline: none;
}

.cell.level-0 {
  background: var(--surface-2);
}

.cell.level-1 {
  background: #c6e48b;
}

.cell.level-2 {
  background: #7bc96f;
}

.cell.level-3 {
  background: #239a3b;
}

.cell.level-4 {
  background: #196127;
}

/* 图例 */
.legend {
  display: flex;
  align-items: center;
  gap: 6px;
  justify-content: flex-end;
  margin-top: 16px;
  font-size: 0.75rem;
  color: var(--color-muted);
}

.legend-cells {
  display: flex;
  gap: 3px;
}

.legend .cell {
  cursor: default;
}

.legend .cell:hover {
  transform: none;
  outline: none;
}

/* 响应式 */
@media (max-width: 768px) {
  .heatmap-stats {
    flex-wrap: wrap;
    gap: 16px;
  }

  .heatmap-stats .stat {
    min-width: 80px;
  }

  .month-labels {
    display: none;
  }
}
</style>
