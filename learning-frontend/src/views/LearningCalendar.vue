<template>
  <div class="calendar-page">
    <section class="calendar-header">
      <div class="calendar-header__copy">
        <p class="system-kicker">
          <span>{{ t("calendarPage.hero.title") }}</span>
          <span>{{ currentMonthLabel }}</span>
        </p>
        <h1 class="system-title">{{ t("calendarPage.hero.title") }}</h1>
        <p class="system-subtitle">{{ t("calendarPage.hero.subtitle") }}</p>
      </div>

      <div class="calendar-header__actions">
        <button
          type="button"
          class="btn btn-outline"
          :disabled="exportingIcs"
          @click="exportIcsCalendar"
        >
          <Download :size="18" />
          {{ t("calendarPage.actions.exportIcs") }}
        </button>
        <button type="button" class="btn btn-outline" @click="goToday">
          {{ t("calendarPage.actions.today") }}
        </button>
        <button
          ref="addEventTriggerRef"
          type="button"
          class="btn btn-primary"
          @click="openAddEvent"
        >
          <Plus :size="18" />
          {{ t("calendarPage.actions.addPlan") }}
        </button>
      </div>
    </section>

    <section
      class="calendar-insights"
      :aria-label="t('calendarPage.hero.noteLabel')"
    >
      <article>
        <span>{{ t("calendarPage.insights.planned") }}</span>
        <strong>{{ plannedCount ?? "—" }}</strong>
      </article>
      <article>
        <span>{{ t("calendarPage.insights.studyDays") }}</span>
        <strong>{{ studyDayCount ?? "—" }}</strong>
      </article>
      <article>
        <span>{{ t("calendarPage.insights.studyTime") }}</span>
        <strong>{{
          totalStudyMinutes == null ? "—" : formatMinutes(totalStudyMinutes)
        }}</strong>
      </article>
    </section>
    <p class="contract-note">{{ t("calendarPage.contract.personal") }}</p>
    <div
      v-if="!loadingMonth && (!eventsKnown || !studyKnown)"
      role="status"
      class="contract-note"
    >
      {{ t("calendarPage.contract.partial") }}
      <button type="button" class="btn btn-outline" @click="loadMonthData">
        {{ t("common.retry") }}
      </button>
    </div>
    <div v-if="uncertainWrite" class="calendar-state" role="alert">
      <p>{{ t("calendarPage.contract.uncertain") }}</p>
      <button
        type="button"
        class="btn btn-outline"
        :disabled="rechecking"
        @click="recheckWrite"
      >
        {{ t("calendarPage.contract.recheck") }}
      </button>
      <button
        v-if="
          uncertainWrite.kind === 'create' &&
          !uncertainWrite.id &&
          uncertainWrite.reviewed
        "
        type="button"
        class="btn btn-outline"
        :disabled="rechecking"
        @click="abandonUnconfirmed"
      >
        {{ t("calendarPage.contract.abandon") }}
      </button>
    </div>

    <div
      v-if="loadingMonth"
      class="calendar-state calendar-state--loading"
      role="status"
    >
      <CalendarX :size="22" aria-hidden="true" />
      <span>{{ t("common.loading") }}</span>
    </div>

    <div
      v-else-if="monthLoadError"
      class="calendar-state calendar-state--error"
      role="alert"
    >
      <CalendarX :size="22" aria-hidden="true" />
      <div>
        <strong>{{ t("calendarPage.messages.loadFailed") }}</strong>
        <p>{{ t("common.error") }}</p>
      </div>
      <button type="button" class="btn btn-outline" @click="loadMonthData">
        {{ t("common.retry") }}
      </button>
    </div>

    <template v-else>
      <div class="calendar-nav">
        <button
          type="button"
          class="nav-btn"
          :aria-label="t('calendarPage.actions.prevMonth')"
          :title="t('calendarPage.actions.prevMonth')"
          @click="prevMonth"
        >
          <ChevronLeft :size="20" />
        </button>
        <h2>{{ currentMonthLabel }}</h2>
        <button
          type="button"
          class="nav-btn"
          :aria-label="t('calendarPage.actions.nextMonth')"
          :title="t('calendarPage.actions.nextMonth')"
          @click="nextMonth"
        >
          <ChevronRight :size="20" />
        </button>
      </div>

      <div class="calendar-grid">
        <div class="weekday-header">
          <span v-for="day in weekdays" :key="day">{{ day }}</span>
        </div>

        <div class="days-grid">
          <button
            v-for="(day, index) in calendarDays"
            :key="index"
            type="button"
            class="day-cell"
            :class="{
              'other-month': !day.isCurrentMonth,
              today: day.isToday,
              'has-events': day.events.length > 0,
              'has-study': day.studyMinutes > 0,
            }"
            :aria-label="
              t('calendarPage.actions.selectDateAria', { date: day.dateStr })
            "
            :aria-current="day.isToday ? 'date' : undefined"
            :disabled="!day.isCurrentMonth || !eventsKnown"
            @click="selectDay(day)"
          >
            <span class="day-number">{{ day.date }}</span>

            <div v-if="day.studyMinutes > 0" class="study-indicator">
              <Flame :size="10" />
              <span>{{ formatMinutesCompact(day.studyMinutes) }}</span>
            </div>

            <div v-if="day.events.length > 0" class="event-dots">
              <span
                v-for="(event, i) in day.events.slice(0, 3)"
                :key="i"
                class="event-dot"
                :style="{ background: event.color }"
              ></span>
              <span v-if="day.events.length > 3" class="more-events"
                >+{{ day.events.length - 3 }}</span
              >
            </div>
          </button>
        </div>
      </div>
      <section
        class="month-agenda"
        :aria-label="t('calendarPage.contract.agenda')"
      >
        <h2>{{ t("calendarPage.contract.agenda") }}</h2>
        <p v-if="!eventsKnown">{{ t("calendarPage.contract.unknown") }}</p>
        <p v-else-if="!events.length">{{ t("calendarPage.contract.empty") }}</p>
        <button
          v-for="event in sortedEvents"
          :key="event.id"
          type="button"
          class="agenda-event"
          @click="selectEventDay(event)"
        >
          <time
            >{{ event.date }}
            {{ event.time || t("calendarPage.detail.allDay") }}</time
          >
          <strong>{{ event.title }}</strong>
          <span>{{ eventTypeLabel(event.type) }}</span>
        </button>
      </section>
    </template>

    <!-- 选中日期详情 -->
    <Transition name="slide">
      <div v-if="selectedDay" class="day-detail">
        <div class="detail-header">
          <h3>{{ selectedDayLabel }}</h3>
          <button
            type="button"
            class="close-btn"
            :aria-label="t('calendarPage.actions.closeDetail')"
            :title="t('calendarPage.actions.close')"
            @click="selectedDay = null"
          >
            <X :size="20" />
          </button>
        </div>

        <!-- 学习统计 -->
        <div v-if="selectedDay.studyMinutes > 0" class="study-summary">
          <div class="summary-item">
            <Timer :size="18" />
            <span>{{
              t("calendarPage.detail.studyTime", {
                duration: formatMinutes(selectedDay.studyMinutes),
              })
            }}</span>
          </div>
          <div v-if="selectedDay.coursesStudied" class="summary-item">
            <BookOpen :size="18" />
            <span>{{
              t("calendarPage.detail.coursesStudied", {
                count: selectedDay.coursesStudied,
              })
            }}</span>
          </div>
        </div>

        <!-- 事件列表 -->
        <div v-if="selectedDay.events.length > 0" class="events-list">
          <div
            v-for="event in selectedDay.events"
            :key="event.id"
            class="event-item"
            :style="{ borderColor: event.color }"
          >
            <div class="event-time">
              {{ event.time || t("calendarPage.detail.allDay") }}
            </div>
            <div class="event-content">
              <span class="event-title">{{ event.title }}</span>
              <span class="event-type">{{ eventTypeLabel(event.type) }}</span>
            </div>
            <button
              type="button"
              class="edit-btn"
              :disabled="writeLocked"
              :aria-label="t('calendarPage.contract.edit') + ': ' + event.title"
              @click="openEditEvent(event)"
            >
              {{ t("calendarPage.contract.edit") }}
            </button>
            <button
              type="button"
              class="delete-btn"
              :disabled="writeLocked"
              :aria-label="
                t('calendarPage.actions.deleteAria', { title: event.title })
              "
              :title="t('calendarPage.actions.delete')"
              @click="deleteEvent(event)"
            >
              <Trash2 :size="16" />
            </button>
          </div>
        </div>

        <div v-else class="no-events">
          <CalendarX :size="32" />
          <p>{{ t("calendarPage.detail.empty") }}</p>
        </div>
      </div>
    </Transition>

    <Teleport to="body">
      <div
        v-if="showAddEvent"
        class="modal-overlay"
        @click.self="closeAddEvent"
      >
        <div
          ref="addEventDialogRef"
          class="modal-content"
          role="dialog"
          aria-modal="true"
          :aria-labelledby="addEventDialogTitleId"
          @keydown="handleAddEventDialogKeydown"
        >
          <div class="modal-header">
            <h3 :id="addEventDialogTitleId">
              {{
                editingId
                  ? t("calendarPage.contract.edit")
                  : t("calendarPage.dialog.title")
              }}
            </h3>
            <button
              type="button"
              class="close-btn"
              :aria-label="t('calendarPage.actions.closeModal')"
              :title="t('calendarPage.actions.close')"
              @click="closeAddEvent"
            >
              <X :size="20" />
            </button>
          </div>

          <form class="event-form" @submit.prevent="addEvent">
            <p v-if="saveError" role="alert">{{ saveError }}</p>
            <p v-if="uncertainWrite" role="status">
              {{ t("calendarPage.contract.uncertain") }}
            </p>
            <fieldset :disabled="writeLocked">
              <div class="form-group">
                <label :for="eventTitleInputId">{{
                  t("calendarPage.dialog.titleLabel")
                }}</label>
                <el-input
                  :id="eventTitleInputId"
                  v-model="newEvent.title"
                  maxlength="255"
                  :placeholder="t('calendarPage.dialog.titlePlaceholder')"
                />
              </div>

              <div class="form-row">
                <div class="form-group">
                  <label :for="eventDateInputId">{{
                    t("calendarPage.dialog.date")
                  }}</label>
                  <el-date-picker
                    :id="eventDateInputId"
                    v-model="newEvent.date"
                    type="date"
                    value-format="YYYY-MM-DD"
                    :placeholder="t('calendarPage.dialog.date')"
                    class="form-control"
                    popper-class="learning-calendar-date-popper"
                  />
                </div>
                <div class="form-group">
                  <label :for="eventTimeInputId">{{
                    t("calendarPage.dialog.time")
                  }}</label>
                  <el-time-picker
                    :id="eventTimeInputId"
                    v-model="newEvent.time"
                    format="HH:mm"
                    value-format="HH:mm"
                    :placeholder="t('calendarPage.dialog.time')"
                    class="form-control"
                    popper-class="learning-calendar-time-popper"
                  />
                </div>
              </div>

              <div class="form-group">
                <label :id="eventTypeLabelId" :for="eventTypeInputId">{{
                  t("calendarPage.dialog.type")
                }}</label>
                <el-select
                  :id="eventTypeInputId"
                  v-model="newEvent.type"
                  :placeholder="t('calendarPage.dialog.type')"
                  class="form-control"
                  :aria-labelledby="eventTypeLabelId"
                >
                  <el-option
                    :label="t('calendarPage.types.study')"
                    value="study"
                  />
                  <el-option
                    :label="t('calendarPage.types.assignment')"
                    value="assignment"
                  />
                  <el-option
                    :label="t('calendarPage.types.exam')"
                    value="exam"
                  />
                  <el-option
                    :label="t('calendarPage.types.review')"
                    value="review"
                  />
                  <el-option
                    :label="t('calendarPage.types.other')"
                    value="other"
                  />
                </el-select>
              </div>

              <div class="form-group">
                <label :for="eventNoteInputId">{{
                  t("calendarPage.dialog.note")
                }}</label>
                <el-input
                  :id="eventNoteInputId"
                  v-model="newEvent.note"
                  type="textarea"
                  :rows="4"
                  :placeholder="t('calendarPage.dialog.notePlaceholder')"
                />
              </div>
            </fieldset>

            <div class="form-actions">
              <button
                type="button"
                class="btn btn-outline"
                @click="closeAddEvent"
              >
                {{ t("calendarPage.actions.cancel") }}
              </button>
              <button
                type="submit"
                class="btn btn-primary"
                :disabled="writeLocked"
              >
                {{ t("calendarPage.actions.save") }}
              </button>
            </div>
          </form>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import {
  ref,
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  watch,
} from "vue";
import {
  Plus,
  ChevronLeft,
  ChevronRight,
  X,
  Flame,
  Timer,
  BookOpen,
  Trash2,
  CalendarX,
  Download,
} from "lucide-vue-next";
import { ElMessage } from "element-plus";
import http from "@/api/http";
import { useLearningCalendar } from "./learningCalendar/useLearningCalendar";

const {
  t,
  weekdays,
  selectedDay,
  showAddEvent,
  events,
  loadingMonth,
  monthLoadError,
  eventsKnown,
  studyKnown,
  editingId,
  saveError,
  uncertainWrite,
  rechecking,
  writeLocked,
  current,
  addEventTriggerRef,
  addEventDialogRef,
  addEventDialogTitleId,
  eventTitleInputId,
  eventDateInputId,
  eventTimeInputId,
  eventTypeInputId,
  eventTypeLabelId,
  eventNoteInputId,
  newEvent,
  eventTypeLabel,
  plannedCount,
  sortedEvents,
  studyDayCount,
  totalStudyMinutes,
  currentMonthLabel,
  calendarDays,
  selectedDayLabel,
  formatMinutes,
  formatMinutesCompact,
  openAddEvent,
  openEditEvent,
  closeAddEvent,
  selectEventDay,
  handleAddEventDialogKeydown,
  prevMonth,
  nextMonth,
  goToday,
  selectDay,
  recheckWrite,
  abandonUnconfirmed,
  addEvent,
  deleteEvent,
  loadMonthData,
} = useLearningCalendar();

const exportingIcs = ref(false);
const exportIcsCalendar = async () => {
  if (exportingIcs.value) return;
  exportingIcs.value = true;
  try {
    const res = await http.get("/calendar/export/ics", { responseType: "blob" });
    const url = URL.createObjectURL(res.data);
    const a = document.createElement("a");
    a.href = url;
    a.download = "zhixing-study-calendar.ics";
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  } catch {
    ElMessage.error(t("calendarPage.actions.exportFailed"));
  } finally {
    exportingIcs.value = false;
  }
};
</script>

<style scoped src="./learningCalendar/LearningCalendar.part1.scoped.css"></style>

<style scoped src="./learningCalendar/LearningCalendar.part2.scoped.css"></style>

<style scoped src="./learningCalendar/LearningCalendar.part3.scoped.css"></style>
