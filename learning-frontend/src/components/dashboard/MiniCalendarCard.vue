<template>
  <section
    class="mini-calendar"
    :aria-label="t('dashboardStatus.miniCalendar.title')"
  >
    <header class="mini-calendar__head">
      <div class="mini-calendar__month-group">
        <button
          type="button"
          class="mini-calendar__nav"
          :aria-label="t('dashboardStatus.miniCalendar.prevMonth')"
          @click="shiftMonth(-1)"
        >
          <ChevronLeft :size="15" aria-hidden="true" />
        </button>
        <h3 class="mini-calendar__title tabular-nums">{{ monthLabel }}</h3>
        <button
          type="button"
          class="mini-calendar__nav"
          :aria-label="t('dashboardStatus.miniCalendar.nextMonth')"
          @click="shiftMonth(1)"
        >
          <ChevronRight :size="15" aria-hidden="true" />
        </button>
      </div>
      <router-link to="/calendar" class="mini-calendar__link">
        {{ t("dashboardStatus.miniCalendar.fullCalendar") }}
        <ArrowUpRight :size="13" aria-hidden="true" />
      </router-link>
    </header>

    <div class="mini-calendar__weekdays" role="row">
      <span
        v-for="(label, idx) in weekdays"
        :key="idx"
        class="mini-calendar__weekday"
      >
        {{ label }}
      </span>
    </div>

    <div class="mini-calendar__grid" role="grid">
      <div
        v-for="cell in cells"
        :key="cell.key"
        class="mini-calendar__cell"
        :class="{
          'is-outside': !cell.inMonth,
          'is-today': cell.isToday,
          'has-event': cell.hasEvent,
        }"
        :title="cell.eventTitles.length ? cell.eventTitles.join(' · ') : undefined"
      >
        <span class="mini-calendar__day tabular-nums">{{ cell.day }}</span>
        <span
          v-if="cell.hasEvent"
          class="mini-calendar__dot"
          aria-hidden="true"
        ></span>
      </div>
    </div>

    <footer class="mini-calendar__footer">
      <span v-if="monthEventCount > 0" class="mini-calendar__status">
        <span class="mini-calendar__status-dot" aria-hidden="true"></span>
        {{
          t("dashboardStatus.miniCalendar.hasEvents", {
            count: monthEventCount,
          })
        }}
      </span>
      <span v-else class="mini-calendar__status is-muted">
        {{ t("dashboardStatus.miniCalendar.noEvents") }}
      </span>
    </footer>
  </section>
</template>

<script setup>
import { computed, ref } from "vue";
import { useI18n } from "vue-i18n";
import { ArrowUpRight, ChevronLeft, ChevronRight } from "lucide-vue-next";

const props = defineProps({
  todos: {
    type: Array,
    default: () => [],
  },
});

const { t, tm, locale } = useI18n();

const today = new Date();
const todayKey = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(today.getDate()).padStart(2, "0")}`;

const viewYear = ref(today.getFullYear());
const viewMonth = ref(today.getMonth());

const monthLabel = computed(() => {
  const date = new Date(viewYear.value, viewMonth.value, 1);
  return new Intl.DateTimeFormat(locale?.value || "zh-CN", {
    year: "numeric",
    month: "long",
  }).format(date);
});

const weekdays = computed(() => {
  const list = tm("dashboardStatus.miniCalendar.weekdays");
  return Array.isArray(list) && list.length === 7
    ? list
    : ["1", "2", "3", "4", "5", "6", "7"];
});

const eventsByDate = computed(() => {
  const map = new Map();
  for (const todo of props.todos || []) {
    const raw = todo?.deadline || todo?.dueAt;
    if (typeof raw !== "string" || raw.length < 10) continue;
    const key = raw.slice(0, 10);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(key)) continue;
    if (!map.has(key)) map.set(key, []);
    map.get(key).push(todo?.name || todo?.title || "");
  }
  return map;
});

const monthPrefix = computed(
  () =>
    `${viewYear.value}-${String(viewMonth.value + 1).padStart(2, "0")}-`,
);

const monthEventCount = computed(() => {
  let count = 0;
  for (const [dateKey, list] of eventsByDate.value.entries()) {
    if (dateKey.startsWith(monthPrefix.value)) count += list.length;
  }
  return count;
});

const formatKey = (year, month, day) =>
  `${year}-${String(month + 1).padStart(2, "0")}-${String(day).padStart(2, "0")}`;

const cells = computed(() => {
  const firstOfMonth = new Date(viewYear.value, viewMonth.value, 1);
  const daysInMonth = new Date(viewYear.value, viewMonth.value + 1, 0).getDate();
  const prevMonthDays = new Date(viewYear.value, viewMonth.value, 0).getDate();
  // Convert Sunday=0..Saturday=6 into Monday=0..Sunday=6
  const startOffset = (firstOfMonth.getDay() + 6) % 7;

  const totalCells = startOffset + daysInMonth > 35 ? 42 : 35;
  const list = [];

  for (let i = 0; i < totalCells; i += 1) {
    let year = viewYear.value;
    let month = viewMonth.value;
    let day = i - startOffset + 1;
    let inMonth = true;

    if (day < 1) {
      inMonth = false;
      month -= 1;
      if (month < 0) {
        month = 11;
        year -= 1;
      }
      day = prevMonthDays + day;
    } else if (day > daysInMonth) {
      inMonth = false;
      day -= daysInMonth;
      month += 1;
      if (month > 11) {
        month = 0;
        year += 1;
      }
    }

    const key = formatKey(year, month, day);
    const eventTitles = eventsByDate.value.get(key) || [];
    list.push({
      key,
      day,
      inMonth,
      isToday: key === todayKey,
      hasEvent: eventTitles.length > 0,
      eventTitles,
    });
  }

  return list;
});

function shiftMonth(delta) {
  let nextMonth = viewMonth.value + delta;
  let nextYear = viewYear.value;
  if (nextMonth < 0) {
    nextMonth = 11;
    nextYear -= 1;
  } else if (nextMonth > 11) {
    nextMonth = 0;
    nextYear += 1;
  }
  viewYear.value = nextYear;
  viewMonth.value = nextMonth;
}
</script>

<style scoped>
.mini-calendar {
  display: grid;
  gap: 12px;
  padding: 16px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
}

.mini-calendar__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.mini-calendar__month-group {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.mini-calendar__title {
  margin: 0;
  font-size: var(--font-size-sm);
  font-weight: 600;
  color: var(--text-primary);
  white-space: nowrap;
}

.mini-calendar__nav {
  width: 28px;
  height: 28px;
  padding: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    border-color var(--transition-fast),
    color var(--transition-fast);
}

@media (hover: hover) and (pointer: fine) {
  .mini-calendar__nav:hover {
    background: var(--surface-2);
    border-color: var(--border-default);
    color: var(--text-primary);
  }
}

.mini-calendar__nav:focus-visible {
  outline: 2px solid var(--border-focus);
  outline-offset: 2px;
}

.mini-calendar__link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--font-size-xs);
  font-weight: 500;
  color: var(--color-primary);
  text-decoration: none;
  white-space: nowrap;
}

.mini-calendar__link:hover {
  text-decoration: underline;
}

.mini-calendar__weekdays,
.mini-calendar__grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 2px;
}

.mini-calendar__weekday {
  text-align: center;
  padding-bottom: 4px;
  font-size: var(--font-size-2xs);
  font-weight: 500;
  color: var(--text-tertiary);
}

.mini-calendar__cell {
  position: relative;
  height: 32px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-sm);
  color: var(--text-primary);
  font-size: var(--font-size-xs);
}

.mini-calendar__cell.is-outside {
  color: var(--text-tertiary);
  opacity: 0.45;
}

.mini-calendar__cell.is-today {
  background: var(--color-primary);
  color: var(--text-inverse);
  font-weight: 600;
}

.mini-calendar__day {
  line-height: 1;
}

.mini-calendar__dot {
  position: absolute;
  bottom: 3px;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--color-seal);
}

.mini-calendar__cell.is-today .mini-calendar__dot {
  background: var(--text-inverse);
}

.mini-calendar__footer {
  padding-top: 12px;
  border-top: 1px solid var(--border-subtle);
}

.mini-calendar__status {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
}

.mini-calendar__status.is-muted {
  color: var(--text-tertiary);
}

.mini-calendar__status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--color-seal);
}

@media (max-width: 640px), (pointer: coarse) {
  .mini-calendar__nav {
    width: 44px;
    height: 44px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .mini-calendar__nav {
    transition: none;
  }
}
</style>
