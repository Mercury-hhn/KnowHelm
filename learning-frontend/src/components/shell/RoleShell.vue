<template>
  <div class="role-shell" :class="`role-shell--${workspace}`">
    <a class="skip-link" href="#role-shell-main">
      {{ t("layout.actions.skipToContent") }}
    </a>
    <aside
      v-if="!mobile"
      class="role-shell__sidebar"
      :class="{ 'is-collapsed': sidebarCollapsed }"
      :inert="drawerOpen ? '' : undefined"
    >
      <div class="role-shell__brand-row">
        <RouterLink :to="homePath" class="role-shell__brand">
          <span class="role-shell__mark" aria-hidden="true">{{ t("layout.brand.title").slice(0, 1) || "知" }}</span>
          <span v-if="!sidebarCollapsed" class="role-shell__brand-name">{{ t("layout.brand.title") }}</span>
        </RouterLink>
        <button
          type="button"
          class="role-shell__collapse-btn"
          :aria-label="sidebarCollapsed ? t('layout.header.openNav') : t('layout.header.closeNav')"
          :aria-expanded="!sidebarCollapsed"
          @click="sidebarCollapsed = !sidebarCollapsed"
        >
          <PanelLeftOpen v-if="sidebarCollapsed" :size="16" aria-hidden="true" />
          <PanelLeftClose v-else :size="16" aria-hidden="true" />
        </button>
      </div>

      <ShellNavigation
        :sections="sections"
        :selected-path="selectedPath"
        :collapsed="sidebarCollapsed"
      />

      <div class="role-shell__identity" :class="{ 'is-collapsed': sidebarCollapsed }">
        <span class="role-shell__identity-avatar" aria-hidden="true">
          <AccountAvatar decorative />
        </span>
        <div v-if="!sidebarCollapsed" class="role-shell__identity-meta">
          <strong>{{ displayName }}</strong>
          <span>{{ roleLabel }}</span>
        </div>
      </div>
    </aside>

    <div class="role-shell__body" :inert="drawerOpen ? '' : undefined">
      <header class="role-shell__header">
        <el-button
          v-if="mobile"
          ref="navTrigger"
          class="role-shell__nav-trigger"
          :aria-label="t('layout.header.openNav')"
          :aria-expanded="drawerOpen"
          aria-controls="role-shell-mobile-nav"
          @click="drawerOpen = true"
        >
          <MenuIcon :size="18" aria-hidden="true" />
        </el-button>

        <div class="role-shell__heading">
          <el-breadcrumb separator="/">
            <el-breadcrumb-item>
              <RouterLink :to="homePath">{{ t("layout.nav.home") }}</RouterLink>
            </el-breadcrumb-item>
            <el-breadcrumb-item v-if="activeItem && activeItem.path !== homePath">
              {{ activeItem.label }}
            </el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="role-shell__actions">
          <GlobalSearch :key="sessionIdentity" />

          <el-button
            class="role-shell__theme-btn"
            :aria-label="isDark ? t('common.theme.light') : t('common.theme.dark')"
            @click="toggleTheme"
          >
            <Sun v-if="isDark" :size="16" aria-hidden="true" />
            <Moon v-else :size="16" aria-hidden="true" />
          </el-button>

          <RouterLink
            v-if="noticeDestination && canNavigate(router, auth, noticeDestination)"
            class="role-shell__notice"
            :to="noticeDestination"
            :aria-label="t('layout.header.notifications')"
          >
            <Bell :size="18" aria-hidden="true" />
            <span class="role-shell__notice-dot" aria-hidden="true"></span>
          </RouterLink>

          <el-dropdown
            trigger="click"
            popper-class="role-shell-popup"
            @visible-change="accountOpen = $event"
            @command="handleAccountAction"
          >
            <el-button
              ref="accountTrigger"
              class="role-shell__account"
              :aria-label="`${displayName} · ${roleLabel}`"
              aria-haspopup="menu"
              :aria-expanded="accountOpen"
            >
              <span class="role-shell__avatar" aria-hidden="true">
                <AccountAvatar decorative />
              </span>
              <span class="role-shell__account-name">{{ displayName }}</span>
              <ChevronDown :size="14" aria-hidden="true" />
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="home">
                  <RouterLink :to="homePath" class="role-shell__menu-link">
                    {{ t("layout.actions.goHome") }}
                  </RouterLink>
                </el-dropdown-item>
                <el-dropdown-item command="profile">
                  <RouterLink :to="profilePath" class="role-shell__menu-link">
                    {{ t("layout.nav.me") }}
                  </RouterLink>
                </el-dropdown-item>
                <el-dropdown-item command="nickname">
                  {{ t("layout.actions.editNickname") }}
                </el-dropdown-item>
                <el-dropdown-item divided command="zh-CN">
                  {{ t("layout.locale.zh") }}
                </el-dropdown-item>
                <el-dropdown-item command="en-US">
                  {{ t("layout.locale.en") }}
                </el-dropdown-item>
                <el-dropdown-item divided command="signout" class="is-danger">
                  {{ t("layout.actions.signOut") }}
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main id="role-shell-main" class="role-shell__content app-main" tabindex="-1">
        <div class="role-shell__content-inner"><slot /></div>
      </main>
    </div>

    <el-drawer
      v-model="drawerOpen"
      :z-index="1100"
      direction="ltr"
      size="min(88vw, 340px)"
      :title="t('layout.brand.title')"
      :close-on-press-escape="true"
      :destroy-on-close="true"
      class="role-shell-drawer"
      @opened="afterDrawerChange(true)"
      @closed="afterDrawerChange(false)"
    >
      <div
        id="role-shell-mobile-nav"
        ref="drawerPanel"
        @keydown="trapDrawerFocus"
      >
        <ShellNavigation
          :sections="sections"
          :selected-path="selectedPath"
          @navigate="drawerOpen = false"
        />
      </div>
      <template #footer>
        <el-button class="role-shell__drawer-signout" @click="logout">
          {{ t("layout.actions.signOut") }}
        </el-button>
      </template>
    </el-drawer>

    <el-dialog
      v-model="nicknameOpen"
      :title="t('layout.actions.editNickname')"
      width="min(420px, calc(100vw - 32px))"
      :close-on-click-modal="false"
      :show-close="!nicknameSaving"
      :close-on-press-escape="!nicknameSaving"
      class="role-shell-nickname-dialog"
      @closed="
        nickname = '';
        nicknameError = '';
      "
    >
      <div class="role-shell__nickname-form">
        <label for="shell-nickname">{{ t("me.nickname.field") }}</label>
        <el-input
          id="shell-nickname"
          v-model="nickname"
          :disabled="nicknameSaving"
          :maxlength="50"
          :placeholder="t('me.nickname.placeholder')"
          @keydown.enter="saveNickname"
        />
        <p v-if="nicknameError" role="alert" class="role-shell__nickname-error">
          {{ nicknameError }}
        </p>
      </div>
      <template #footer>
        <el-button
          class="role-shell-nickname-cancel"
          :disabled="nicknameSaving"
          @click="
            nicknameOpen = false;
            nickname = '';
            nicknameError = '';
          "
        >
          {{ t("common.cancel") }}
        </el-button>
        <el-button
          type="primary"
          class="role-shell-nickname-save"
          :loading="nicknameSaving"
          @click="saveNickname"
        >
          {{ t("common.save") }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from "vue";
import { RouterLink, useRoute, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import {
  ElBreadcrumb,
  ElBreadcrumbItem,
  ElButton,
  ElDialog,
  ElDrawer,
  ElDropdown,
  ElDropdownItem,
  ElDropdownMenu,
  ElInput,
} from "element-plus";
import {
  Bell,
  ChevronDown,
  Menu as MenuIcon,
  Moon,
  PanelLeftClose,
  PanelLeftOpen,
  Sun,
} from "lucide-vue-next";
import { useAuthStore } from "@/store/auth";
import { useTheme } from "@/hooks/useTheme";
import { useWebSocket } from "@/hooks/useWebSocket";
import { resolveRoleHomePath } from "@/utils/roleHome";
import http from "@/api/http";
import notify from "@/utils/notify";
import { setLocale } from "@/i18n";
import GlobalSearch from "@/components/common/GlobalSearch.vue";
import AccountAvatar from "@/components/common/AccountAvatar.vue";
import ShellNavigation from "./ShellNavigation.vue";
import { mobileNavigationOpen as drawerOpen } from "./shellOverlayState";
import {
  activeNavigationPath,
  adminSections,
  canNavigate,
  commonBlueprint,
  teacherSections,
} from "./shellNavigation";
import "./shell.css";

const auth = useAuthStore();
useWebSocket();
const route = useRoute();
const router = useRouter();
const { t } = useI18n();
const { isDark, toggleTheme } = useTheme();

const accountOpen = ref(false);
const accountTrigger = ref(null);
const navTrigger = ref(null);
const drawerPanel = ref(null);
const sidebarCollapsed = ref(false);
const mobile = ref(window.innerWidth <= 992);

const nicknameOpen = ref(false);
const nickname = ref("");
const nicknameError = ref("");
const nicknameSaving = ref(false);
let nicknameRequest;
let previousOverflow;

const releaseScroll = () => {
  if (previousOverflow !== undefined) {
    document.body.style.overflow = previousOverflow;
    previousOverflow = undefined;
  }
};

const sessionIdentity = computed(
  () =>
    `${auth.accountRevision || 0}:${auth.profile?.id || ""}:${auth.profile?.role || ""}:${!!auth.token}`,
);

const workspace = computed(() =>
  route.path.startsWith("/admin")
    ? "admin"
    : route.path.startsWith("/teach")
      ? "teacher"
      : "student",
);

const homePath = computed(() => resolveRoleHomePath(auth));
const profilePath = computed(() =>
  workspace.value === "admin"
    ? "/admin/profile"
    : workspace.value === "teacher"
      ? "/teach/profile"
      : "/me",
);

const displayName = computed(
  () =>
    auth.profile?.nickname ||
    auth.profile?.username ||
    auth.profile?.email ||
    auth.profile?.phone ||
    t("layout.identity.guest"),
);

const roleLabel = computed(() =>
  t(
    `layout.identity.role${auth.isAdmin ? "Admin" : auth.isTeacher ? "Teacher" : "Student"}`,
  ),
);

const sections = computed(() => {
  const common = commonBlueprint.map(([path, labelKey]) => ({
    path,
    label: t(labelKey),
  }));
  const groups =
    workspace.value === "admin"
      ? adminSections(t)
      : workspace.value === "teacher"
        ? teacherSections(t)
        : [
            {
              key: "primary",
              label: t("layout.brand.title"),
              items: common.slice(0, 4),
            },
            {
              key: "more",
              label: t("layout.nav.more"),
              items: common.slice(4),
            },
          ];
  if (workspace.value !== "student")
    groups.push({
      key: "common",
      label: t("layout.nav.more"),
      items: common.filter((item) => item.path !== "/"),
    });
  const workspaceLinks = [
    { path: "/teach/overview", label: t("layout.nav.teach") },
    { path: "/admin/dashboard", label: t("admin.layout.brandTitle") },
    { path: "/teach/profile", label: t("teach.layout.nav.profile") },
  ].filter(
    (item) =>
      !groups.some((group) =>
        group.items.some(({ path }) => path === item.path),
      ),
  );
  groups.push({
    key: "workspaces",
    label: t("layout.identity.roleLabel"),
    items: workspaceLinks,
  });
  return groups
    .map((group) => ({
      ...group,
      items: group.items.filter((item) => canNavigate(router, auth, item.path)),
    }))
    .filter((group) => group.items.length);
});

const allItems = computed(() => sections.value.flatMap((group) => group.items));
const noticeDestination = computed(() => {
  if (workspace.value === "admin") return "/admin/notices";
  if (workspace.value === "teacher") return "/teach/activity";
  return "/notices";
});
const selectedPath = computed(() =>
  activeNavigationPath(allItems.value, route.path),
);
const activeItem = computed(() =>
  allItems.value.find((item) => item.path === selectedPath.value),
);

const updateViewport = () => {
  mobile.value = window.innerWidth <= 992;
  if (!mobile.value) drawerOpen.value = false;
};

const afterDrawerChange = async (open) => {
  await nextTick();
  if (!open) {
    releaseScroll();
    (navTrigger.value?.$el || navTrigger.value)?.focus?.();
  } else {
    drawerPanel.value?.querySelector("a[href]")?.focus?.();
  }
};

const trapDrawerFocus = (event) => {
  if (event.key === "Escape") {
    drawerOpen.value = false;
    return;
  }
  if (event.key !== "Tab") return;
  const panel = drawerPanel.value?.closest(".el-drawer");
  const controls = Array.from(
    panel?.querySelectorAll(
      'a[href],button:not([disabled]),input:not([disabled]),[tabindex="0"]',
    ) || [],
  ).filter((el) => el.getClientRects().length);
  const first = controls[0];
  const last = controls.at(-1);
  if (event.shiftKey && document.activeElement === first) {
    event.preventDefault();
    last?.focus();
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault();
    first?.focus();
  }
};

const logout = async () => {
  drawerOpen.value = false;
  accountOpen.value = false;
  await auth.logout();
  await router.push("/login");
};

const handleAccountAction = (key) => {
  accountOpen.value = false;
  if (key === "home") {
    void router.push(homePath.value);
    return;
  }
  if (key === "profile") {
    void router.push(profilePath.value);
    return;
  }
  if (key === "signout") {
    void logout();
    return;
  }
  if (key === "nickname") {
    nickname.value = auth.profile?.nickname || auth.profile?.username || "";
    nicknameError.value = "";
    nicknameOpen.value = true;
    return;
  }
  if (key === "zh-CN" || key === "en-US") {
    setLocale(key)
      .then((changed) => {
        if (changed) localStorage.setItem("locale", key);
      })
      .catch(() => notify.error(t("common.errors.networkError")));
  }
};

const saveNickname = async () => {
  if (nicknameSaving.value) return;
  const value = nickname.value.trim();
  if (!value) {
    nicknameError.value = t("me.toast.nicknameRequired");
    return;
  }
  const identity = sessionIdentity.value;
  const userId = auth.profile?.id;
  nicknameSaving.value = true;
  const request = new window.AbortController();
  nicknameRequest = request;
  const isCurrent = () =>
    identity === sessionIdentity.value &&
    nicknameRequest === request &&
    !request.signal.aborted;
  try {
    await http.put(
      "/auth/profile",
      { nickname: value },
      { signal: request.signal },
    );
    if (!isCurrent()) return;
    const { data } = await http.get("/auth/profile", {
      signal: request.signal,
    });
    if (!isCurrent()) return;
    const profile = data?.data;
    if (
      !profile ||
      String(profile.id) !== String(userId) ||
      profile.nickname !== value
    )
      throw new Error(t("me.toast.nicknameFailed"));
    auth.mergeProfile({ nickname: profile.nickname });
    nicknameOpen.value = false;
    notify.success(t("me.toast.nicknameSuccess"));
  } catch (error) {
    if (isCurrent())
      nicknameError.value =
        error?.response?.data?.msg || t("me.toast.nicknameFailed");
  } finally {
    if (isCurrent()) nicknameSaving.value = false;
  }
};

const closeAccountOnEscape = async (event) => {
  if (event.key !== "Escape") return;
  event.preventDefault();
  event.stopPropagation();
  accountOpen.value = false;
  await nextTick();
  (accountTrigger.value?.$el || accountTrigger.value)?.focus?.();
};

watch(accountOpen, (open) => {
  if (open) document.addEventListener("keydown", closeAccountOnEscape, true);
  else document.removeEventListener("keydown", closeAccountOnEscape, true);
});

const containDrawerFocus = (event) => {
  const panel = drawerPanel.value?.closest(".el-drawer");
  if (drawerOpen.value && panel && !panel.contains(event.target)) {
    panel.querySelector("button, a[href]")?.focus();
  }
};

watch(drawerOpen, (open, previous) => {
  if (open) {
    document.addEventListener("keydown", trapDrawerFocus, true);
    document.addEventListener("focusin", containDrawerFocus);
    if (previousOverflow === undefined) {
      previousOverflow = document.body.style.overflow;
      document.body.style.overflow = "hidden";
    }
    nextTick(() => {
      drawerPanel.value?.querySelector("a[href]")?.focus?.();
    });
  } else {
    document.removeEventListener("keydown", trapDrawerFocus, true);
    document.removeEventListener("focusin", containDrawerFocus);
    if (previous) {
      releaseScroll();
      nextTick(() => {
        (navTrigger.value?.$el || navTrigger.value)?.focus?.();
      });
    }
  }
});

watch(
  () => route.fullPath,
  () => {
    drawerOpen.value = false;
    accountOpen.value = false;
  },
);

watch(sessionIdentity, () => {
  nicknameRequest?.abort();
  nicknameSaving.value = false;
  nicknameOpen.value = false;
  nickname.value = "";
  nicknameError.value = "";
  drawerOpen.value = false;
  accountOpen.value = false;
});

onMounted(() =>
  window.addEventListener("resize", updateViewport, { passive: true }),
);

onBeforeUnmount(() => {
  drawerOpen.value = false;
  document.removeEventListener("keydown", closeAccountOnEscape, true);
  document.removeEventListener("keydown", trapDrawerFocus, true);
  document.removeEventListener("focusin", containDrawerFocus);
  releaseScroll();
  nicknameRequest?.abort();
  window.removeEventListener("resize", updateViewport);
});
</script>
