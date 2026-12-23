import { computed, nextTick, onMounted, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { ElMessageBox } from "element-plus";
import {
  MoreHorizontal,
  Plus,
  RefreshCw,
  Search,
  Upload,
} from "lucide-vue-next";
import http from "@/api/http";
import { extractPaginationInfo } from "@/utils/apiHelpers";
import notify from "@/utils/notify";

export const ADMINUSERSPAGE_CONTEXT_KEY = Symbol("AdminUsersPageContext");

export function useAdminUsers(props) {
const { t, locale } = useI18n();

const usersTable = ref(null);

const loading = ref(false);

const loadError = ref(false);

const saving = ref(false);

const batchRunning = ref(false);

const users = ref([]);

const selectedUsers = ref([]);

const total = ref(0);

const currentPage = ref(1);

const pageSize = ref(10);

const searchQuery = ref("");

const roleFilter = ref("");

const lastLoadedAt = ref(null);

const showDialog = ref(false);

const editingUser = ref(null);

const showBulkImport = ref(false);

const rowDropdownRefs = new Map();

const rowMenuTriggerRefs = new Map();

const editForm = reactive({
  username: "",
  nickname: "",
  email: "",
  phone: "",
  role: "STUDENT",
  password: "",
});

const fixedRole = computed(() => props.rolePreset || "");

const title = computed(() => t(props.titleKey));

const subtitle = computed(() => t(props.subtitleKey));

const dialogTitle = computed(() =>
  t(
    editingUser.value
      ? "admin.users.dialog.editTitle"
      : "admin.users.dialog.createTitle",
  ),
);

const hasActiveFilters = computed(() =>
  Boolean(searchQuery.value.trim() || effectiveRole.value),
);

const emptyDescription = computed(() =>
  hasActiveFilters.value
    ? t("admin.users.empty.filteredDescription")
    : t("admin.users.empty.description"),
);

const getRoleLabel = (role) =>
  ({
    STUDENT: t("common.roles.student"),
    TEACHER: t("common.roles.teacher"),
    ADMIN: t("common.roles.admin"),
    PENDING: t("admin.users.roles.pending"),
  })[role] || t("admin.users.roles.user");

const roleOptions = computed(() => [
  { label: t("common.roles.student"), value: "STUDENT" },
  { label: t("common.roles.teacher"), value: "TEACHER" },
  { label: t("common.roles.admin"), value: "ADMIN" },
]);

const effectiveRole = computed(() => fixedRole.value || roleFilter.value || "");

const heroBadge = computed(() => t("admin.users.hero.badge"));

const currentScopeLabel = computed(() => {
  if (fixedRole.value) {
    return getRoleLabel(fixedRole.value);
  }
  if (roleFilter.value) {
    return getRoleLabel(roleFilter.value);
  }
  return t("admin.users.hero.highlights.all");
});

const lastLoadedLabel = computed(() =>
  lastLoadedAt.value
    ? t("admin.users.results.updatedAt", {
        time: formatTime(lastLoadedAt.value),
      })
    : t("admin.users.results.updatedUnknown"),
);

const tableFooterTitle = computed(() => {
  const count = users.value.length || 0;
  return t("admin.users.results.footerTitle", {
    count,
    total: total.value || 0,
  });
});

const tableFooterHint = computed(() => {
  if (selectedUsers.value.length) {
    return t("admin.users.results.selectionHint", {
      count: selectedUsers.value.length,
    });
  }
  return t("admin.users.results.footerHint");
});

const confirmDanger = (message) =>
  ElMessageBox.confirm(message, t("common.confirm.title"), {
    confirmButtonText: t("common.confirm.confirm"),
    cancelButtonText: t("common.confirm.cancel"),
    type: "warning",
    center: true,
    autofocus: false,
  });

const resetForm = () => {
  Object.assign(editForm, {
    username: "",
    nickname: "",
    email: "",
    phone: "",
    role: fixedRole.value || "STUDENT",
    password: "",
  });
};

const clearSelection = () => {
  selectedUsers.value = [];
  usersTable.value?.clearSelection?.();
};

const handleSelectionChange = (selection) => {
  selectedUsers.value = selection;
};

const isUserSelected = (user) =>
  selectedUsers.value.some((item) => Number(item.id) === Number(user.id));

const toggleUserSelection = (user) => {
  selectedUsers.value = isUserSelected(user)
    ? selectedUsers.value.filter((item) => Number(item.id) !== Number(user.id))
    : [...selectedUsers.value, user];
};

const setRowDropdownRef = (userId, instance) => {
  if (instance) {
    rowDropdownRefs.set(userId, instance);
  } else {
    rowDropdownRefs.delete(userId);
  }
};

const setRowMenuTriggerRef = (userId, element) => {
  if (element) {
    rowMenuTriggerRefs.set(userId, element);
  } else {
    rowMenuTriggerRefs.delete(userId);
  }
};

const focusRowMenuTrigger = async (userId) => {
  await nextTick();
  rowMenuTriggerRefs.get(userId)?.focus?.();
};

const openRowDropdown = (userId) => {
  // Element Plus wires its keyboard trigger to the generated wrapper. Calling
  // the actual button click keeps Enter/Space behavior stable across the
  // Element Plus minor versions used by the app.
  rowMenuTriggerRefs.get(userId)?.click?.();
};

const closeRowDropdown = (userId) => {
  rowDropdownRefs.get(userId)?.handleClose?.();
  focusRowMenuTrigger(userId);
};

const handleRowDropdownVisibility = (visible, userId) => {
  if (!visible) {
    focusRowMenuTrigger(userId);
  }
};

let searchDebounce = null;

const handleSearch = () => {
  clearTimeout(searchDebounce);
  searchDebounce = setTimeout(() => {
    currentPage.value = 1;
    loadUsers();
  }, 300);
};

const handleRoleChange = () => {
  currentPage.value = 1;
  loadUsers();
};

const resetFilters = () => {
  searchQuery.value = "";
  roleFilter.value = "";
  currentPage.value = 1;
  loadUsers();
};

const openCreateDialog = () => {
  editingUser.value = null;
  resetForm();
  showDialog.value = true;
};

const editUser = (user) => {
  editingUser.value = user;
  Object.assign(editForm, {
    username: user.username || "",
    nickname: user.nickname || "",
    email: user.email || "",
    phone: user.phone || "",
    role: fixedRole.value || user.role || "STUDENT",
    password: "",
  });
  showDialog.value = true;
};

const saveUser = async () => {
  if (!editingUser.value && !editForm.username.trim()) {
    notify.warning(t("admin.users.messages.usernameRequired"));
    return;
  }
  if (!editingUser.value && editForm.password && editForm.password.length < 6) {
    notify.warning(t("admin.users.messages.passwordTooShort"));
    return;
  }
  saving.value = true;
  try {
    if (editingUser.value) {
      await http.put(`/api/admin/users/${editingUser.value.id}`, {
        nickname: editForm.nickname,
        email: editForm.email,
        role: fixedRole.value || editForm.role,
      });
      notify.success(t("admin.users.messages.updated"));
    } else {
      await http.post("/api/admin/users", {
        username: editForm.username,
        nickname: editForm.nickname,
        email: editForm.email,
        phone: editForm.phone,
        role: fixedRole.value || editForm.role,
        password: editForm.password || null,
      });
      notify.success(t("admin.users.messages.created"));
    }
    showDialog.value = false;
    await loadUsers();
  } catch {
    notify.error(
      t(
        editingUser.value
          ? "admin.users.messages.saveFailed"
          : "admin.users.messages.createFailed",
      ),
    );
  } finally {
    saving.value = false;
  }
};

const updateUserStatus = async (user, enabled) => {
  if (!enabled) {
    const name = user.nickname || user.username || t("admin.users.roles.user");
    try {
      await confirmDanger(t("admin.users.messages.disableConfirm", { name }));
    } catch {
      return;
    }
  }
  try {
    await http.put(`/api/admin/users/${user.id}/status`, { enabled });
    notify.success(
      t(
        enabled
          ? "admin.users.messages.enabled"
          : "admin.users.messages.disabled",
      ),
    );
    await loadUsers();
  } catch {
    notify.error(t("admin.users.messages.statusFailed"));
  }
};

const removeUser = async (user) => {
  const userName =
    user.nickname || user.username || t("admin.users.roles.user");
  try {
    await ElMessageBox.confirm(
      t("admin.users.messages.deleteConfirm", { name: userName }),
      t("admin.users.actions.delete"),
      {
        confirmButtonText: t("admin.users.actions.delete"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
        center: true,
        customClass: "admin-users-delete-message-box",
        autofocus: false,
      },
    );
  } catch {
    return;
  }
  try {
    await http.delete(`/api/admin/users/${user.id}`);
    notify.success(t("admin.users.messages.deleted"));
    await loadUsers();
  } catch {
    notify.error(t("admin.users.messages.deleteFailed"));
  }
};

const handleRowCommand = async (command, user) => {
  if (command === "toggle") {
    await updateUserStatus(user, !user.enabled);
    return;
  }
  if (command === "delete") {
    await removeUser(user);
  }
};

const applyBatchStatus = async (enabled) => {
  if (!selectedUsers.value.length) {
    return;
  }
  batchRunning.value = true;
  const rows = [...selectedUsers.value];
  try {
    if (!enabled) {
      try {
        await confirmDanger(
          t("admin.users.messages.batchDisableConfirm", { count: rows.length }),
        );
      } catch {
        batchRunning.value = false;
        return;
      }
    }
    const results = await Promise.allSettled(
      rows.map((user) =>
        http.put(`/api/admin/users/${user.id}/status`, { enabled }),
      ),
    );
    const successCount = results.filter(
      (result) => result.status === "fulfilled",
    ).length;
    if (!successCount) {
      notify.error(t("admin.users.messages.statusFailed"));
    } else if (successCount < rows.length) {
      notify.warning(
        t("admin.users.messages.batchPartial", {
          success: successCount,
          total: rows.length,
        }),
      );
    } else {
      notify.success(
        t(
          enabled
            ? "admin.users.messages.batchEnabled"
            : "admin.users.messages.batchDisabled",
          { count: successCount },
        ),
      );
    }
    await loadUsers();
  } finally {
    batchRunning.value = false;
  }
};

const removeSelectedUsers = async () => {
  if (!selectedUsers.value.length) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      t("admin.users.messages.batchDeleteConfirm", {
        count: selectedUsers.value.length,
      }),
      t("admin.users.actions.delete"),
      {
        confirmButtonText: t("admin.users.actions.delete"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
        autofocus: false,
      },
    );
  } catch {
    return;
  }

  batchRunning.value = true;
  const rows = [...selectedUsers.value];
  try {
    const results = await Promise.allSettled(
      rows.map((user) => http.delete(`/api/admin/users/${user.id}`)),
    );
    const successCount = results.filter(
      (result) => result.status === "fulfilled",
    ).length;
    if (!successCount) {
      notify.error(t("admin.users.messages.deleteFailed"));
    } else if (successCount < rows.length) {
      notify.warning(
        t("admin.users.messages.batchPartial", {
          success: successCount,
          total: rows.length,
        }),
      );
    } else {
      notify.success(
        t("admin.users.messages.batchDeleted", { count: successCount }),
      );
    }
    await loadUsers();
  } finally {
    batchRunning.value = false;
  }
};

const formatTime = (value) => {
  if (!value) {
    return "-";
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return new Intl.DateTimeFormat(locale.value === "zh-CN" ? "zh-CN" : "en-US", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
};

const loadUsers = async () => {
  loading.value = true;
  loadError.value = false;
  try {
    const { data } = await http.get("/api/admin/users", {
      params: {
        page: currentPage.value,
        size: pageSize.value,
        keyword: searchQuery.value,
        role: effectiveRole.value,
      },
      silentHttpError: true,
    });
    const page = extractPaginationInfo(data.data);
    users.value = page.records.map((item) => ({
      ...item,
      enabled: item.enabled !== false,
    }));
    total.value = page.total;
    lastLoadedAt.value = new Date();
    await nextTick();
    clearSelection();
  } catch {
    users.value = [];
    total.value = 0;
    loadError.value = true;
    clearSelection();
  } finally {
    loading.value = false;
  }
};

watch(
  () => props.rolePreset,
  () => {
    roleFilter.value = "";
    currentPage.value = 1;
    resetForm();
    loadUsers();
  },
);

onMounted(() => {
  resetForm();
  loadUsers();
});

  return {
    t,
    locale,
    usersTable,
    loading,
    loadError,
    saving,
    batchRunning,
    users,
    selectedUsers,
    total,
    currentPage,
    pageSize,
    searchQuery,
    roleFilter,
    lastLoadedAt,
    showDialog,
    editingUser,
    showBulkImport,
    rowDropdownRefs,
    rowMenuTriggerRefs,
    editForm,
    fixedRole,
    title,
    subtitle,
    dialogTitle,
    hasActiveFilters,
    emptyDescription,
    getRoleLabel,
    roleOptions,
    effectiveRole,
    heroBadge,
    currentScopeLabel,
    lastLoadedLabel,
    tableFooterTitle,
    tableFooterHint,
    confirmDanger,
    resetForm,
    clearSelection,
    handleSelectionChange,
    isUserSelected,
    toggleUserSelection,
    setRowDropdownRef,
    setRowMenuTriggerRef,
    focusRowMenuTrigger,
    openRowDropdown,
    closeRowDropdown,
    handleRowDropdownVisibility,
    searchDebounce,
    handleSearch,
    handleRoleChange,
    resetFilters,
    openCreateDialog,
    editUser,
    saveUser,
    updateUserStatus,
    removeUser,
    handleRowCommand,
    applyBatchStatus,
    removeSelectedUsers,
    formatTime,
    loadUsers,
  };
}
