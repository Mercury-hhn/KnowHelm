import { computed, onMounted, onUnmounted, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useRoute, onBeforeRouteLeave, onBeforeRouteUpdate } from "vue-router";
import { ElMessageBox } from "element-plus";
import { useAuthStore } from "@/store/auth";
import notify, { confirmAction } from "../../../../utils/notify";
import http from "../../../../api/http";
import { useTeachClasses } from "../../../../hooks/useTeachClasses";

export function useTeachClassesPage() {
const {
  loadClasses,
  createClass,
  updateClass,
  deleteClass,
  loadClassMembers,
  addClassMember,
  removeClassMember,
  updateClassMemberNickname,
} = useTeachClasses();

const route = useRoute();

const auth = useAuthStore();

let epoch = 0;

let active = true;

let membersRequest = 0;

let classesRequest = 0;

const current = (version) => active && version === epoch;

onUnmounted(() => {
  active = false;
  epoch += 1;
});

const { t } = useI18n();

const adminMode = computed(() => route.path.startsWith("/admin"));

const loading = ref(true);

const saving = ref(false);

const loadError = ref(false);

const saveUnknown = ref(false);

const membersError = ref(false);

let formBaseline = "";

let formVersion = 0;

const classes = ref([]);

const showCreateDialog = ref(false);

const editingClass = ref(null);

const classForm = reactive({ name: "", description: "", teacherId: null });

const teacherOptions = ref([]);

const showMembersDialog = ref(false);

const membersLoading = ref(false);

const memberSaving = ref(false);

const members = ref([]);

const memberForm = reactive({ userId: "", role: "STUDENT" });

const memberClassId = ref(null);

const memberDialogTitle = computed(() => {
  const target = classes.value.find((item) => item.id === memberClassId.value);
  return target
    ? t("teach.classroomPage.dialogs.members.titleWithName", {
        name: target.name,
      })
    : t("teach.classroomPage.dialogs.members.title");
});

const totalMembers = computed(() =>
  classes.value.reduce((sum, item) => sum + Number(item.memberCount || 0), 0),
);

const totalCourses = computed(() =>
  classes.value.reduce((sum, item) => sum + Number(item.courseCount || 0), 0),
);

const resetClassForm = () => {
  Object.assign(classForm, { name: "", description: "", teacherId: null });
};

const openCreateDialog = () => {
  if (saving.value) return;
  formVersion += 1;
  editingClass.value = null;
  resetClassForm();
  formBaseline = JSON.stringify(classForm);
  showCreateDialog.value = true;
};

const requestCloseClassDialog = async (done) => {
  if (saving.value) return;
  const version = epoch;
  const dialog = formVersion;
  if (
    JSON.stringify(classForm) !== formBaseline &&
    !(await confirmAction(t("teach.courseManager.cover.discard")))
  )
    return;
  if (!current(version) || dialog !== formVersion || saving.value) return;
  closeCreateDialog();
  if (typeof done === "function") done();
};

const closeCreateDialog = () => {
  showCreateDialog.value = false;
  editingClass.value = null;
  resetClassForm();
};

const reloadClasses = async () => {
  const version = epoch;
  const request = ++classesRequest;
  loading.value = true;
  loadError.value = false;
  try {
    const loaded = await loadClasses();
    if (current(version) && request === classesRequest)
      classes.value = loaded || [];
  } catch (error) {
    if (current(version) && request === classesRequest) {
      classes.value = [];
      loadError.value = true;
    }
    console.error("[TeachClassesPage] load classes failed", error);
  } finally {
    if (current(version) && request === classesRequest) loading.value = false;
  }
};

const handleCommand = (cmd, cls) => {
  if (!cls || saving.value) return;
  if (cmd === "edit") {
    formVersion += 1;
    editingClass.value = cls;
    Object.assign(classForm, {
      name: cls.name,
      description: cls.description || "",
      teacherId: cls.teacherId || null,
    });
    formBaseline = JSON.stringify(classForm);
    showCreateDialog.value = true;
    return;
  }
  if (cmd === "delete") {
    onDeleteClass(cls.id);
    return;
  }
  if (cmd === "members") {
    openMembersDialog(cls.id);
  }
};

const saveClass = async () => {
  if (saving.value || saveUnknown.value) return;
  const version = epoch;
  if (!classForm.name?.trim()) {
    notify.warning(t("teach.classroomPage.messages.nameRequired"));
    return;
  }
  if (adminMode.value && !classForm.teacherId) {
    notify.warning(t("teach.classroomPage.messages.teacherRequired"));
    return;
  }
  saving.value = true;
  try {
    if (editingClass.value) {
      await updateClass(editingClass.value.id, classForm);
    } else {
      await createClass(classForm);
    }
    if (!current(version)) return;
    closeCreateDialog();
    await reloadClasses();
  } catch (error) {
    if (current(version) && error?.writeOutcomeUnknown)
      saveUnknown.value = true;
    console.error("[TeachClassesPage] save class failed", error);
  } finally {
    if (current(version)) saving.value = false;
  }
};

const teachingWritesChanged = (records) => {
  saveUnknown.value = records.some(
    (record) =>
      record.state === "UNCONFIRMED" && (record.attempted || !record.rejection),
  );
};

const teachingWriteRecovered = async (receipt, record) => {
  if (receipt.state === "UNCONFIRMED") return;
  const payload = {
    name: classForm.name?.trim(),
    description: classForm.description?.trim() || "",
    teacherId: classForm.teacherId ? Number(classForm.teacherId) : null,
  };
  if (
    showCreateDialog.value &&
    !editingClass.value &&
    JSON.stringify(payload) === JSON.stringify(record?.payload)
  )
    closeCreateDialog();
  await reloadClasses();
};

const loadTeacherOptions = async () => {
  const version = epoch;
  if (!adminMode.value) {
    teacherOptions.value = [];
    return;
  }
  try {
    const { data } = await http.get("/api/admin/users", {
      params: { page: 1, size: 100, role: "TEACHER" },
    });
    if (current(version)) teacherOptions.value = data?.data?.records || [];
  } catch (error) {
    console.error("[TeachClassesPage] load teachers failed", error);
    if (current(version)) teacherOptions.value = [];
  }
};

const onDeleteClass = async (id) => {
  const version = epoch;
  try {
    await ElMessageBox.confirm(
      t("teach.classroomPage.messages.deleteConfirm", {
        name: classes.value.find((item) => item.id === id)?.name || `#${id}`,
      }),
      t("teach.classroomPage.messages.deleteTitle"),
      {
        confirmButtonText: t("teach.classroomPage.actions.deleteClass"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
      },
    );
  } catch {
    return;
  }
  if (!current(version)) return;
  try {
    await deleteClass(id);
    if (!current(version)) return;
    await reloadClasses();
  } catch (error) {
    console.error("[TeachClassesPage] delete class failed", error);
  }
};

const openMembersDialog = async (classId) => {
  members.value = [];
  memberClassId.value = classId;
  showMembersDialog.value = true;
  memberForm.userId = "";
  memberForm.role = "STUDENT";
  await reloadMembers();
};

const reloadMembers = async () => {
  const version = epoch;
  const target = memberClassId.value;
  const request = ++membersRequest;
  const valid = () =>
    current(version) &&
    request === membersRequest &&
    target === memberClassId.value &&
    showMembersDialog.value;
  if (!memberClassId.value) {
    return;
  }
  membersLoading.value = true;
  membersError.value = false;
  try {
    const loaded = await loadClassMembers(target);
    if (valid()) members.value = loaded || [];
  } catch (error) {
    console.error("[TeachClassesPage] load members failed", error);
    if (valid()) {
      members.value = [];
      membersError.value = true;
    }
  } finally {
    if (valid()) membersLoading.value = false;
  }
};

const addMember = async () => {
  if (memberSaving.value || membersError.value || membersLoading.value) return;
  const version = epoch;
  const classId = memberClassId.value;
  const userId = Number(memberForm.userId);
  if (!classId || !Number.isFinite(userId) || userId <= 0) {
    notify.warning(t("teach.classroomPage.messages.memberIdInvalid"));
    return;
  }
  memberSaving.value = true;
  try {
    await addClassMember(classId, userId, memberForm.role);
    if (
      !current(version) ||
      classId !== memberClassId.value ||
      !showMembersDialog.value
    )
      return;
    memberForm.userId = "";
    if (
      !current(version) ||
      classId !== memberClassId.value ||
      !showMembersDialog.value
    )
      return;
    await reloadMembers();
    if (!current(version)) return;
    await reloadClasses();
  } catch (error) {
    console.error("[TeachClassesPage] add member failed", error);
  } finally {
    if (current(version)) memberSaving.value = false;
  }
};

const resolveMemberId = (item) => item.id || item.memberId;

const removeMember = async (item) => {
  const version = epoch;
  const classId = memberClassId.value;
  const memberId = resolveMemberId(item);
  if (!classId || !memberId) {
    return;
  }

  try {
    await ElMessageBox.confirm(
      t("teach.classroomPage.messages.removeConfirm", {
        name: item.nickname || item.username || `#${memberId}`,
      }),
      t("teach.classroomPage.messages.removeTitle"),
      {
        confirmButtonText: t("teach.classroomPage.actions.removeMember"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
      },
    );
  } catch {
    return;
  }
  try {
    if (
      !current(version) ||
      classId !== memberClassId.value ||
      !showMembersDialog.value
    )
      return;
    await removeClassMember(classId, memberId);
    if (
      !current(version) ||
      classId !== memberClassId.value ||
      !showMembersDialog.value
    )
      return;
    await reloadMembers();
    if (!current(version)) return;
    await reloadClasses();
  } catch (error) {
    console.error("[TeachClassesPage] remove member failed", error);
  }
};

const changeNickname = async (item) => {
  const version = epoch;
  const classId = memberClassId.value;
  const memberId = resolveMemberId(item);
  if (!classId || !memberId) {
    return;
  }

  try {
    const { value } = await ElMessageBox.prompt(
      t("teach.classroomPage.messages.nicknamePrompt"),
      t("teach.classroomPage.messages.nicknameTitle"),
      {
        confirmButtonText: t("teach.classroomPage.actions.saveNickname"),
        cancelButtonText: t("common.cancel"),
        inputValue: item.nickname || "",
        inputPlaceholder: t(
          "teach.classroomPage.dialogs.members.placeholders.nickname",
        ),
        inputPattern: /^.{0,30}$/,
        inputErrorMessage: t("teach.classroomPage.messages.nicknameLength"),
      },
    );

    if (
      !current(version) ||
      classId !== memberClassId.value ||
      !showMembersDialog.value
    )
      return;
    await updateClassMemberNickname(classId, memberId, value ?? "");
    if (
      !current(version) ||
      classId !== memberClassId.value ||
      !showMembersDialog.value
    )
      return;
    await reloadMembers();
  } catch (error) {
    if (error === "cancel" || error === "close") {
      return;
    }
    console.error("[TeachClassesPage] update nickname failed", error);
  }
};

const roleLabel = (role) => {
  if (role === "TEACHER") {
    return t("common.roles.teacher");
  }
  if (role === "STUDENT") {
    return t("common.roles.student");
  }
  return role || "-";
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.isAuthenticated,
  ],
  () => {
    epoch += 1;
    saveUnknown.value = false;
    formVersion += 1;
    membersRequest += 1;
    classes.value = [];
    members.value = [];
    teacherOptions.value = [];
    showCreateDialog.value = false;
    showMembersDialog.value = false;
    memberClassId.value = null;
    saving.value = false;
    membersLoading.value = false;
    memberSaving.value = false;
    resetClassForm();
    if (auth.isAuthenticated) {
      void reloadClasses();
      void loadTeacherOptions();
    }
  },
  { flush: "sync" },
);

const allowNavigation = async () => {
  const version = epoch;
  if (saving.value) return false;
  if (!(showCreateDialog.value && JSON.stringify(classForm) !== formBaseline))
    return true;
  const confirmed = await confirmAction(t("teach.courseManager.cover.discard"));
  return current(version) && confirmed;
};

onBeforeRouteLeave(allowNavigation);

onBeforeRouteUpdate(allowNavigation);

const warnBeforeUnload = (event) => {
  if (
    saving.value ||
    (showCreateDialog.value && JSON.stringify(classForm) !== formBaseline)
  ) {
    event.preventDefault();
    event.returnValue = "";
  }
};

window.addEventListener("beforeunload", warnBeforeUnload);

onUnmounted(() => window.removeEventListener("beforeunload", warnBeforeUnload));

onMounted(async () => {
  await Promise.all([reloadClasses(), loadTeacherOptions()]);
});

  return {
    loadClasses,
    createClass,
    updateClass,
    deleteClass,
    loadClassMembers,
    addClassMember,
    removeClassMember,
    updateClassMemberNickname,
    route,
    auth,
    epoch,
    active,
    membersRequest,
    classesRequest,
    current,
    t,
    adminMode,
    loading,
    saving,
    loadError,
    saveUnknown,
    membersError,
    formBaseline,
    formVersion,
    classes,
    showCreateDialog,
    editingClass,
    classForm,
    teacherOptions,
    showMembersDialog,
    membersLoading,
    memberSaving,
    members,
    memberForm,
    memberClassId,
    memberDialogTitle,
    totalMembers,
    totalCourses,
    resetClassForm,
    openCreateDialog,
    requestCloseClassDialog,
    closeCreateDialog,
    reloadClasses,
    handleCommand,
    saveClass,
    teachingWritesChanged,
    teachingWriteRecovered,
    loadTeacherOptions,
    onDeleteClass,
    openMembersDialog,
    reloadMembers,
    addMember,
    resolveMemberId,
    removeMember,
    changeNickname,
    roleLabel,
    allowNavigation,
    warnBeforeUnload,
  };
}
