import {
  ref,
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  watch,
} from "vue";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";
import { onBeforeRouteLeave } from "vue-router";
import { ElMessageBox } from "element-plus";
import http from "@/api/http";
import notify from "@/utils/notify";

export function useLearningCalendar() {
const { t, tm, locale } = useI18n();

const auth = useAuthStore();

const weekdays = computed(() => tm("calendarPage.weekdays") || []);

const currentDate = ref(new Date());

const selectedDay = ref(null);

const showAddEvent = ref(false);

const events = ref([]);

const studyData = ref({});

const loadingMonth = ref(false);

const monthLoadError = ref(false);

const savingEvent = ref(false);

const deletingEventId = ref(null);

const eventsKnown = ref(false);

const studyKnown = ref(false);

const editingId = ref(null);

const saveError = ref("");

const uncertainWrite = ref(null);

const rechecking = ref(false);

const writeLocked = computed(
  () =>
    savingEvent.value ||
    deletingEventId.value !== null ||
    !!uncertainWrite.value ||
    rechecking.value,
);

let epoch = 0;

const current = (scope) =>
  !disposed &&
  scope === epoch &&
  auth.isAuthenticated !== false &&
  !!(auth.profile?.id ?? auth.profile?.userId);

const emptyDraft = () => ({
  title: "",
  date: "",
  time: "",
  type: "study",
  note: "",
});

let draftBaseline = "";

let confirmingDraft = false;

const dirty = computed(
  () => showAddEvent.value && JSON.stringify(newEvent.value) !== draftBaseline,
);

const confirmDiscard = async () => {
  if (!dirty.value && !uncertainWrite.value && !savingEvent.value) return true;
  try {
    confirmingDraft = true;
    await ElMessageBox.confirm(
      t("calendarPage.contract.draft"),
      t("calendarPage.actions.cancel"),
      { type: "warning" },
    );
    return true;
  } catch {
    return false;
  } finally {
    confirmingDraft = false;
  }
};

const addEventTriggerRef = ref(null);

const addEventDialogRef = ref(null);

let disposed = false;

let monthRequestVersion = 0;

const addEventDialogTitleId = "calendar-add-event-title";

const eventTitleInputId = "calendar-event-title";

const eventDateInputId = "calendar-event-date";

const eventTimeInputId = "calendar-event-time";

const eventTypeInputId = "calendar-event-type";

const eventTypeLabelId = "calendar-event-type-label";

const eventNoteInputId = "calendar-event-note";

const newEvent = ref({
  title: "",
  date: "",
  time: "",
  type: "study",
  note: "",
});

const eventColors = {
  study: "var(--color-primary)",
  assignment: "var(--color-danger)",
  exam: "var(--color-warning)",
  review: "var(--color-success)",
  other: "var(--color-secondary)",
};

const eventTypeLabel = (type) => t(`calendarPage.types.${type}`) || type;

const plannedCount = computed(() =>
  eventsKnown.value && !loadingMonth.value ? events.value.length : null,
);

const sortedEvents = computed(() =>
  [...events.value].sort((a, b) =>
    `${a.date}${a.time || ""}`.localeCompare(`${b.date}${b.time || ""}`),
  ),
);

const studyDayCount = computed(() =>
  studyKnown.value && !loadingMonth.value
    ? Object.values(studyData.value).filter((value) => Number(value) > 0).length
    : null,
);

const totalStudyMinutes = computed(() =>
  studyKnown.value && !loadingMonth.value
    ? Object.values(studyData.value).reduce(
        (sum, value) => sum + (Number(value) || 0),
        0,
      )
    : null,
);

const currentMonthLabel = computed(() => {
  const year = currentDate.value.getFullYear();
  const month = currentDate.value.getMonth() + 1;
  return new Intl.DateTimeFormat(locale.value === "zh-CN" ? "zh-CN" : "en-US", {
    year: "numeric",
    month: "long",
  }).format(new Date(year, month - 1, 1));
});

const calendarDays = computed(() => {
  const year = currentDate.value.getFullYear();
  const month = currentDate.value.getMonth();

  const firstDay = new Date(year, month, 1);
  const lastDay = new Date(year, month + 1, 0);
  const startDayOfWeek = firstDay.getDay();

  const days = [];
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  // Previous month filler days.
  const prevMonthLast = new Date(year, month, 0);
  for (let i = startDayOfWeek - 1; i >= 0; i--) {
    const date = prevMonthLast.getDate() - i;
    const dateStr = formatDateStr(year, month - 1, date);
    days.push({
      date,
      dateStr,
      isCurrentMonth: false,
      isToday: false,
      events: getEventsForDate(dateStr),
      studyMinutes: studyData.value[dateStr] || 0,
    });
  }

  // 本月天数
  for (let date = 1; date <= lastDay.getDate(); date++) {
    const dateStr = formatDateStr(year, month, date);
    const dayDate = new Date(year, month, date);
    days.push({
      date,
      dateStr,
      isCurrentMonth: true,
      isToday: dayDate.getTime() === today.getTime(),
      events: getEventsForDate(dateStr),
      studyMinutes: studyData.value[dateStr] || 0,
    });
  }

  // 下月天数（补齐6行）
  const remaining = 42 - days.length;
  for (let date = 1; date <= remaining; date++) {
    const dateStr = formatDateStr(year, month + 1, date);
    days.push({
      date,
      dateStr,
      isCurrentMonth: false,
      isToday: false,
      events: getEventsForDate(dateStr),
      studyMinutes: studyData.value[dateStr] || 0,
    });
  }

  return days;
});

const selectedDayLabel = computed(() => {
  if (!selectedDay.value) return "";
  const [year, month, day] = selectedDay.value.dateStr.split("-");
  return new Intl.DateTimeFormat(locale.value === "zh-CN" ? "zh-CN" : "en-US", {
    month: "short",
    day: "numeric",
  }).format(new Date(Number(year), Number(month) - 1, Number(day)));
});

const formatDateStr = (year, month, date) => {
  const m = month < 0 ? 11 : month > 11 ? 0 : month;
  const y = month < 0 ? year - 1 : month > 11 ? year + 1 : year;
  return `${y}-${String(m + 1).padStart(2, "0")}-${String(date).padStart(2, "0")}`;
};

const formatMinutes = (minutes) => {
  if (minutes < 60) return t("calendarPage.duration.minutes", { minutes });
  const hours = Math.floor(minutes / 60);
  const mins = minutes % 60;
  if (mins > 0)
    return t("calendarPage.duration.hourMinute", { hours, minutes: mins });
  return t("calendarPage.duration.hoursOnly", { hours });
};

const formatMinutesCompact = (minutes) => {
  if (minutes < 60)
    return t("calendarPage.duration.compactMinutes", { minutes });
  const hours = Math.round(minutes / 60);
  return t("calendarPage.duration.compactHours", { hours });
};

const getEventsForDate = (dateStr) => {
  return events.value.filter((e) => e.date === dateStr);
};

const getMonthKey = (date = currentDate.value) =>
  `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;

const isValidSavedEvent = (event) => {
  if (!event || typeof event !== "object") return false;
  const id = Number(event.id);
  const dateParts =
    typeof event.date === "string" &&
    /^(\d{4})-(\d{2})-(\d{2})$/.exec(event.date);
  const date = dateParts ? new Date(0) : null;
  if (date) {
    date.setUTCFullYear(
      Number(dateParts[1]),
      Number(dateParts[2]) - 1,
      Number(dateParts[3]),
    );
    date.setUTCHours(0, 0, 0, 0);
  }
  const isValidDate =
    date &&
    Number(dateParts[1]) >= 1 &&
    date.getUTCFullYear() === Number(dateParts[1]) &&
    date.getUTCMonth() === Number(dateParts[2]) - 1 &&
    date.getUTCDate() === Number(dateParts[3]);
  return (
    Number.isInteger(id) &&
    id > 0 &&
    typeof event.title === "string" &&
    event.title.trim().length > 0 &&
    Boolean(isValidDate) &&
    typeof event.type === "string" &&
    event.type.trim().length > 0
  );
};

const getDialogFocusableElements = () => {
  if (!addEventDialogRef.value) return [];
  return Array.from(
    addEventDialogRef.value.querySelectorAll(
      [
        "button:not([disabled])",
        "[href]",
        "input:not([disabled])",
        "select:not([disabled])",
        "textarea:not([disabled])",
        '[tabindex]:not([tabindex="-1"])',
      ].join(","),
    ),
  ).filter((element) => {
    const style = window.getComputedStyle(element);
    return (
      !element.hidden &&
      style.display !== "none" &&
      style.visibility !== "hidden"
    );
  });
};

const focusFirstAddEventControl = async () => {
  await nextTick();
  const titleInput = document.getElementById(eventTitleInputId);
  const firstFocusable = getDialogFocusableElements()[0];
  (titleInput || firstFocusable)?.focus();
};

const restoreAddEventTriggerFocus = async () => {
  await nextTick();
  addEventTriggerRef.value?.focus();
};

const openAddEvent = async () => {
  if (writeLocked.value || !current(epoch)) return;
  editingId.value = null;
  newEvent.value = {
    ...emptyDraft(),
    date:
      selectedDay.value?.dateStr ||
      formatDateStr(
        currentDate.value.getFullYear(),
        currentDate.value.getMonth(),
        1,
      ),
  };
  draftBaseline = JSON.stringify(newEvent.value);
  saveError.value = "";
  showAddEvent.value = true;
  await focusFirstAddEventControl();
};

const openEditEvent = async (event) => {
  if (writeLocked.value || !current(epoch)) return;
  editingId.value = Number(event.id);
  newEvent.value = Object.fromEntries(
    Object.keys(emptyDraft()).map((key) => [
      key,
      event[key] || (key === "type" ? "other" : ""),
    ]),
  );
  draftBaseline = JSON.stringify(newEvent.value);
  saveError.value = "";
  showAddEvent.value = true;
  await focusFirstAddEventControl();
};

const closeAddEvent = async (force = false) => {
  if (!showAddEvent.value) return;
  const scope = epoch;
  if (savingEvent.value || (force !== true && !(await confirmDiscard())))
    return;
  if (!current(scope)) return;
  showAddEvent.value = false;
  newEvent.value = emptyDraft();
  await restoreAddEventTriggerFocus();
};

const selectEventDay = (event) =>
  selectDay(calendarDays.value.find((day) => day.dateStr === event.date));

const handleAddEventDialogKeydown = (event) => {
  if (confirmingDraft) return;
  if (event.key === "Escape") {
    event.preventDefault();
    event.stopPropagation();
    closeAddEvent();
    return;
  }

  if (event.key !== "Tab") return;
  const focusableElements = getDialogFocusableElements();
  if (focusableElements.length === 0) {
    event.preventDefault();
    return;
  }

  const first = focusableElements[0];
  const last = focusableElements[focusableElements.length - 1];

  if (event.shiftKey && document.activeElement === first) {
    event.preventDefault();
    last.focus();
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault();
    first.focus();
  }
};

const prevMonth = () => {
  currentDate.value = new Date(
    currentDate.value.getFullYear(),
    currentDate.value.getMonth() - 1,
    1,
  );
  selectedDay.value = null;
  loadMonthData();
};

const nextMonth = () => {
  currentDate.value = new Date(
    currentDate.value.getFullYear(),
    currentDate.value.getMonth() + 1,
    1,
  );
  selectedDay.value = null;
  loadMonthData();
};

const goToday = () => {
  currentDate.value = new Date();
  selectedDay.value = null;
  loadMonthData();
};

const selectDay = (day) => {
  selectedDay.value = day;
};

const fetchEvents = async (date) => {
  const [year, month] = date.split("-").map(Number);
  const { data } = await http.get("/api/calendar/events", {
    params: { year, month },
    silentHttpError: true,
  });
  if (!Array.isArray(data?.data) || !data.data.every(isValidSavedEvent))
    throw new Error("Invalid calendar events");
  return data.data;
};

const normalized = (event) =>
  Object.fromEntries(
    ["title", "date", "time", "type", "note"].map((key) => [
      key,
      event[key] || "",
    ]),
  );

const sameEvent = (a, b) =>
  JSON.stringify(normalized(a)) === JSON.stringify(normalized(b));

const settleWrite = async (scope) => {
  if (!current(scope)) return;
  uncertainWrite.value = null;
  savingEvent.value = false;
  saveError.value = "";
  if (showAddEvent.value) await closeAddEvent(true);
  await loadMonthData();
};

const recheckWrite = async () => {
  if (!uncertainWrite.value || rechecking.value) return;
  const scope = epoch,
    operation = uncertainWrite.value;
  rechecking.value = true;
  try {
    const rows = await fetchEvents(operation.payload.date);
    if (!current(scope) || uncertainWrite.value !== operation) return;
    operation.reviewed = true;
    const confirmed =
      operation.kind === "delete"
        ? !rows.some((row) => Number(row.id) === operation.id)
        : !!operation.id &&
          rows.filter(
            (row) =>
              sameEvent(row, operation.payload) &&
              Number(row.id) === operation.id,
          ).length === 1;
    if (confirmed) await settleWrite(scope);
    else if (!operation.id) {
      currentDate.value = new Date(
        Number(operation.payload.date.slice(0, 4)),
        Number(operation.payload.date.slice(5, 7)) - 1,
        1,
      );
      await loadMonthData();
    }
  } catch {
    /* A failed read cannot resolve an uncertain write. */
  } finally {
    if (current(scope)) rechecking.value = false;
  }
};

const abandonUnconfirmed = async () => {
  const scope = epoch,
    operation = uncertainWrite.value;
  if (!operation?.reviewed || operation.id || operation.kind !== "create")
    return;
  if (
    !(await confirmDiscard()) ||
    !current(scope) ||
    operation !== uncertainWrite.value
  )
    return;
  uncertainWrite.value = null;
  savingEvent.value = false;
  saveError.value = "";
  if (showAddEvent.value) await closeAddEvent(true);
  await loadMonthData();
};

const definitiveRejection = (error) => {
  const status = Number(error?.response?.status),
    code = Number(error?.response?.data?.code);
  if (status >= 500 || code >= 500) return false;
  return (status >= 400 && status < 500) || (code >= 400 && code < 500);
};

const addEvent = async () => {
  if (disposed || savingEvent.value || writeLocked.value || !current(epoch))
    return;
  const payload = {
    ...newEvent.value,
    title: newEvent.value.title.trim(),
    color: eventColors[newEvent.value.type] || eventColors.other,
  };
  if (
    !isValidSavedEvent({ ...payload, id: 1 }) ||
    payload.title.length > 255 ||
    (payload.time && !/^([01]\d|2[0-3]):[0-5]\d$/.test(payload.time))
  ) {
    saveError.value = t("calendarPage.contract.validation");
    return;
  }
  const scope = epoch,
    id = editingId.value;
  const operation = {
    kind: id ? "edit" : "create",
    id,
    payload,
  };
  savingEvent.value = true;
  saveError.value = "";
  let sent = false;
  let acknowledged = false;
  try {
    monthRequestVersion += 1;
    loadingMonth.value = false;
    sent = true;
    const { data } = id
      ? await http.put(`/api/calendar/events/${id}`, payload)
      : await http.post("/api/calendar/events", payload);
    const saved = data?.data;
    if (!current(scope)) return;
    acknowledged = true;
    if (isValidSavedEvent(saved) && (!id || Number(saved.id) === id))
      operation.id = Number(saved.id);
    if (
      !isValidSavedEvent(saved) ||
      !sameEvent(saved, payload) ||
      (id && Number(saved.id) !== id)
    )
      throw new Error("Unconfirmed calendar write");
    const persisted = await fetchEvents(payload.date);
    if (!current(scope)) return;
    if (
      !persisted.some(
        (row) => Number(row.id) === operation.id && sameEvent(row, payload),
      )
    )
      throw new Error("Calendar readback did not confirm write");
    await settleWrite(scope);
  } catch (error) {
    if (!current(scope)) return;
    if (sent && (acknowledged || !definitiveRejection(error)))
      uncertainWrite.value = operation;
    saveError.value =
      error?.response?.data?.msg ||
      t(
        uncertainWrite.value
          ? "calendarPage.contract.uncertain"
          : "calendarPage.messages.saveFailed",
      );
  } finally {
    if (current(scope)) savingEvent.value = false;
  }
};

const deleteEvent = async (event) => {
  if (
    !current(epoch) ||
    writeLocked.value ||
    !Number.isInteger(Number(event?.id)) ||
    Number(event.id) <= 0
  )
    return;
  const scope = epoch,
    requestMonthKey = getMonthKey(),
    requestEventId = Number(event.id);
  deletingEventId.value = requestEventId;
  try {
    await ElMessageBox.confirm(
      t("calendarPage.messages.deleteConfirm"),
      t("calendarPage.actions.delete"),
      {
        type: "warning",
        confirmButtonText: t("calendarPage.actions.delete"),
        cancelButtonText: t("calendarPage.actions.cancel"),
      },
    );
    if (!current(scope) || requestMonthKey !== getMonthKey()) return;
    monthRequestVersion += 1;
    loadingMonth.value = false;
    try {
      await http.delete("/api/calendar/events/" + requestEventId);
      if (!current(scope)) return;
      const operation = {
        kind: "delete",
        id: requestEventId,
        payload: { ...event },
      };
      uncertainWrite.value = operation;
      const persisted = await fetchEvents(event.date);
      if (!current(scope)) return;
      if (persisted.some((row) => Number(row.id) === requestEventId))
        throw new Error("Calendar delete unconfirmed");
      await settleWrite(scope);
    } catch (error) {
      if (!current(scope)) return;
      if (uncertainWrite.value || !definitiveRejection(error))
        uncertainWrite.value = {
          kind: "delete",
          id: requestEventId,
          payload: { ...event },
        };
      notify.warning(
        error?.response?.data?.msg ||
          t(
            uncertainWrite.value
              ? "calendarPage.contract.uncertain"
              : "calendarPage.messages.deleteFailed",
          ),
      );
    }
  } catch {
    /* Confirmation cancelled. */
  } finally {
    if (current(scope)) deletingEventId.value = null;
  }
};

const loadMonthData = async () => {
  const scope = epoch;
  if (!current(scope)) return;
  const year = currentDate.value.getFullYear(),
    requestMonthKey = getMonthKey();
  const requestVersion = ++monthRequestVersion;
  loadingMonth.value = true;
  monthLoadError.value = false;
  eventsKnown.value = false;
  studyKnown.value = false;
  events.value = [];
  studyData.value = {};
  selectedDay.value = null;
  try {
    const [eventResult, studyResult] = await Promise.allSettled([
      fetchEvents(`${requestMonthKey}-01`),
      http.get("/api/stats/heatmap", {
        params: { year },
        silentHttpError: true,
      }),
    ]);
    if (
      !current(scope) ||
      requestVersion !== monthRequestVersion ||
      requestMonthKey !== getMonthKey()
    )
      return;
    if (eventResult.status === "fulfilled") {
      events.value = eventResult.value
        .filter((event) => event.date.startsWith(requestMonthKey + "-"))
        .map((event) => ({
          ...event,
          color: eventColors[event.type] || eventColors.other,
        }));
      eventsKnown.value = true;
    }
    const days =
      studyResult.status === "fulfilled"
        ? studyResult.value.data?.data?.data
        : null;
    if (
      Array.isArray(days) &&
      days.every(
        (day) =>
          typeof day.date === "string" &&
          Number.isFinite(day.count) &&
          day.count >= 0,
      )
    ) {
      studyData.value = Object.fromEntries(
        days
          .filter((day) => day.date.startsWith(requestMonthKey + "-"))
          .map((day) => [day.date, day.count]),
      );
      studyKnown.value = true;
    }
    monthLoadError.value = !eventsKnown.value && !studyKnown.value;
  } finally {
    if (current(scope) && requestVersion === monthRequestVersion)
      loadingMonth.value = false;
  }
};

const beforeUnload = (event) => {
  if (
    dirty.value ||
    savingEvent.value ||
    deletingEventId.value !== null ||
    uncertainWrite.value
  ) {
    event.preventDefault();
    event.returnValue = "";
  }
};

onBeforeRouteLeave(async () => {
  if (savingEvent.value || deletingEventId.value !== null) return false;
  return confirmDiscard();
});

onMounted(() => {
  window.addEventListener("beforeunload", beforeUnload);
  loadMonthData();
});

watch(
  () =>
    `${auth.accountRevision}:${auth.isAuthenticated}:${Boolean(auth.token)}:${auth.profile?.role}:${auth.profile?.id ?? auth.profile?.userId ?? ""}`,
  () => {
    epoch += 1;
    monthRequestVersion += 1;
    events.value = [];
    studyData.value = {};
    selectedDay.value = null;
    eventsKnown.value = false;
    studyKnown.value = false;
    loadingMonth.value = false;
    savingEvent.value = false;
    deletingEventId.value = null;
    uncertainWrite.value = null;
    rechecking.value = false;
    showAddEvent.value = false;
    newEvent.value = emptyDraft();
    editingId.value = null;
    saveError.value = "";
    loadMonthData();
  },
  { flush: "sync" },
);

onBeforeUnmount(() => {
  disposed = true;
  epoch += 1;
  window.removeEventListener("beforeunload", beforeUnload);
  monthRequestVersion += 1;
  if (showAddEvent.value) {
    showAddEvent.value = false;
  }
});

  return {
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
  };
}
