import { createRouter, createWebHistory } from "vue-router";
import { useAuthStore } from "../store/auth";
import { ROLE_GUARDS, accessMeta } from "../permissions/matrix";
import { resolveSafeReturnTo } from "../utils/safeReturnTo";
import { resolveRoleHomePath } from "../utils/roleHome";
import NProgress from "nprogress";
import "nprogress/nprogress.css";

NProgress.configure({ showSpinner: false, speed: 380, minimum: 0.15 });

const routes = [
  { path: "/login", component: () => import("../views/Login.vue") },
  {
    path: "/forgot-password",
    component: () => import("../views/ForgotPassword.vue"),
  },
  {
    path: "/onboarding",
    component: () => import("../views/Onboarding.vue"),
    meta: accessMeta("rolePendingOnly"),
  },
  {
    path: "/",
    component: () => import("../views/Home.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/courses",
    component: () => import("../views/Courses.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/course/:id",
    component: () => import("../views/CourseDetail.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/course/:id/discussion",
    component: () => import("../views/CourseDiscussion.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/resources/:pathMatch(.*)*",
    component: () => import("../views/ResourceStudyDetail.vue"),
    meta: { ...accessMeta("authenticated"), immersive: true },
  },
  {
    path: "/me",
    component: () => import("../views/Me.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/assistant",
    component: () => import("../views/Assistant.vue"),
    meta: accessMeta("student"),
  },
  {
    path: "/notices",
    component: () => import("../views/Notices.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/podcasts",
    component: () => import("../views/PodcastsPage.vue"),
    meta: accessMeta("podcast"),
  },
  {
    path: "/learning-path",
    component: () => import("../views/LearningPath.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/assignments",
    component: () => import("../views/Assignments.vue"),
    meta: accessMeta("student"),
  },
  {
    path: "/peer-reviews",
    name: "StudentPeerReviews",
    component: () => import("../views/student/PeerReviewTasksPage.vue"),
    meta: accessMeta("student"),
  },
  {
    path: "/peer-reviews/:id/submit",
    name: "PeerReviewSubmit",
    component: () => import("../views/student/PeerReviewSubmitPage.vue"),
    meta: { ...accessMeta("student"), immersive: true },
  },
  {
    path: "/wrong-questions",
    component: () => import("../views/WrongQuestions.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/messages",
    component: () => import("../views/Messages.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/quiz/:id/attempt",
    component: () => import("../views/QuizAttempt.vue"),
    meta: accessMeta("student"),
  },
  {
    path: "/analytics",
    component: () => import("../views/Analytics.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/calendar",
    component: () => import("../views/LearningCalendar.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/achievements",
    component: () => import("../views/Achievements.vue"),
    meta: accessMeta("authenticated"),
  },
  {
    path: "/leaderboard",
    component: () => import("../views/Leaderboard.vue"),
    meta: accessMeta("authenticated"),
  },

  // 教师工作区 (使用 TeacherLayout)
  {
    path: "/teach",
    redirect: "/teach/overview",
    component: () => import("../layouts/TeacherLayout.vue"),
    meta: accessMeta("teacher"),
    children: [
      {
        path: "overview",
        component: () => import("../views/teach/pages/TeachOverview.vue"),
      },
      {
        path: "classes",
        component: () => import("../views/teach/pages/TeachClassesPage.vue"),
      },
      {
        path: "courses",
        component: () => import("../views/teach/pages/TeachCoursesPage.vue"),
      },
      {
        path: "courses/:id/sections",
        component: () =>
          import("../views/teach/pages/TeachCourseSectionsPage.vue"),
      },
      {
        path: "courses/:id/assistant",
        component: () =>
          import("../views/teach/pages/TeachCourseAiProfilePage.vue"),
      },
      {
        path: "resources",
        component: () => import("../views/teach/pages/TeachResourcesPage.vue"),
      },
      {
        path: "knowledge-assets",
        component: () =>
          import("../views/teach/pages/TeachKnowledgeAssetsPage.vue"),
      },
      {
        path: "assignments",
        component: () =>
          import("../views/teach/pages/TeachAssignmentsPage.vue"),
      },
      {
        path: "assignments/:id",
        component: () =>
          import("../views/teach/pages/TeachAssignmentDetailPage.vue"),
      },
      {
        path: "activity-log",
        component: () =>
          import("../views/teach/pages/TeachActivityLogPage.vue"),
      },
      {
        path: "analytics",
        component: () =>
          import("../views/teach/pages/TeachAnalyticsDashboard.vue"),
      },
      {
        path: "knowledge-graph",
        component: () =>
          import("../views/teach/pages/TeachKnowledgeGraphPage.vue"),
      },
      {
        path: "questions",
        component: () =>
          import("../views/teach/pages/TeachQuestionGeneratorPage.vue"),
      },
      {
        path: "profile",
        component: () => import("../views/teach/pages/TeachProfilePage.vue"),
      },
      {
        path: "quiz",
        component: () => import("../views/teach/pages/TeachQuizPage.vue"),
      },
      {
        path: "quiz/:id",
        component: () => import("../views/teach/pages/TeachQuizDetailPage.vue"),
      },
    ],
  },

  // 管理后台 (使用 AdminLayout)
  {
    path: "/admin",
    redirect: "/admin/dashboard",
    component: () => import("../layouts/AdminLayout.vue"),
    meta: accessMeta("admin"),
    children: [
      {
        path: "dashboard",
        component: () => import("../views/admin/pages/AdminDashboard.vue"),
      },
      {
        path: "users",
        component: () => import("../views/admin/pages/AdminUsersPage.vue"),
        props: {
          titleKey: "admin.users.pages.users.title",
          subtitleKey: "admin.users.pages.users.subtitle",
        },
      },
      {
        path: "students",
        component: () => import("../views/admin/pages/AdminUsersPage.vue"),
        props: {
          rolePreset: "STUDENT",
          titleKey: "admin.users.pages.students.title",
          subtitleKey: "admin.users.pages.students.subtitle",
        },
      },
      {
        path: "teachers",
        component: () => import("../views/admin/pages/AdminUsersPage.vue"),
        props: {
          rolePreset: "TEACHER",
          titleKey: "admin.users.pages.teachers.title",
          subtitleKey: "admin.users.pages.teachers.subtitle",
        },
      },
      {
        path: "courses",
        component: () => import("../views/admin/pages/AdminCoursesPage.vue"),
      },
      {
        path: "classes",
        component: () => import("../views/admin/pages/AdminClassesPage.vue"),
      },
      {
        path: "resources",
        component: () => import("../views/admin/pages/AdminResourcesPage.vue"),
      },
      {
        path: "assignments",
        component: () =>
          import("../views/admin/pages/AdminAssignmentsPage.vue"),
      },
      {
        path: "assignments/:id",
        component: () =>
          import("../views/admin/pages/AdminAssignmentDetailPage.vue"),
      },
      {
        path: "knowledge-graph",
        component: () =>
          import("../views/admin/pages/AdminKnowledgeGraphPage.vue"),
      },
      {
        path: "questions",
        component: () =>
          import("../views/admin/pages/AdminQuestionStudioPage.vue"),
      },
      {
        path: "notices",
        component: () => import("../views/admin/pages/AdminNoticesPage.vue"),
      },
      {
        path: "logs",
        component: () => import("../views/admin/pages/AdminLogsPage.vue"),
      },
      {
        path: "audit",
        component: () => import("../views/admin/pages/AdminAudit.vue"),
      },
      {
        path: "profile",
        component: () => import("../views/admin/pages/AdminProfilePage.vue"),
      },
      {
        path: "rag",
        component: () => import("../views/admin/pages/AdminRagPage.vue"),
      },
      {
        path: "settings",
        component: () => import("../views/admin/pages/AdminSettings.vue"),
      },
      {
        path: "integration",
        component: () =>
          import("../views/admin/pages/AdminRouteBridgePage.vue"),
      },
      {
        path: "route-bridge",
        component: () =>
          import("../views/admin/pages/AdminRouteBridgePage.vue"),
      },
      {
        path: "cms",
        component: () => import("../views/admin/pages/AdminCmsPage.vue"),
      },
    ],
  },

  // 404 catch-all — 必须放在最后
  {
    path: "/:pathMatch(.*)*",
    name: "NotFound",
    component: () => import("../views/NotFound.vue"),
  },
];

const normalizeRoutePath = (parentPath = "", routePath = "") => {
  if (!routePath) {
    return parentPath || "/";
  }
  if (routePath.startsWith("/")) {
    return routePath;
  }
  if (!parentPath || parentPath === "/") {
    return `/${routePath}`.replace(/\/+/g, "/");
  }
  return `${parentPath.replace(/\/$/, "")}/${routePath}`.replace(/\/+/g, "/");
};

const collectRouteMeta = (routeList, parentPath = "", inheritedMeta = {}) =>
  routeList.flatMap((route) => {
    const fullPath = normalizeRoutePath(parentPath, route.path);
    const mergedMeta = {
      ...inheritedMeta,
      ...(route.meta || {}),
    };
    const current = [{ path: fullPath, meta: mergedMeta }];
    const children = Array.isArray(route.children)
      ? collectRouteMeta(route.children, fullPath, mergedMeta)
      : [];
    return [...current, ...children];
  });

if (import.meta.env.DEV) {
  const routeMetaByPath = new Map(
    collectRouteMeta(routes).map((route) => [route.path, route.meta || {}]),
  );

  const expectedGuards = [
    { pathPrefix: "/teach", guard: "requiresTeacher" },
    { pathPrefix: "/admin", guard: "requiresAdmin" },
  ];
  const explicitChecks = [
    ["/assistant", "requiresStudent"],
    ["/podcasts", "requiresPodcastAccess"],
    ["/onboarding", "rolePendingOnly"],
  ];

  routeMetaByPath.forEach((meta, path) => {
    expectedGuards.forEach(({ pathPrefix, guard }) => {
      if (
        (path === pathPrefix || path.startsWith(`${pathPrefix}/`)) &&
        !meta?.[guard]
      ) {
        console.warn(
          `[PERMISSION] 路由 ${path} 缺少 ${guard} 元信息，前后端权限可能不一致。`,
        );
      }
    });
  });

  explicitChecks.forEach(([path, guard]) => {
    const meta = routeMetaByPath.get(path);
    if (!meta?.[guard]) {
      console.warn(
        `[PERMISSION] 路由 ${path} 缺少 ${guard} 元信息，前后端权限可能不一致。`,
      );
    }
  });
}

const scrollTargets = () => {
  const targets = [];
  if (typeof document !== "undefined") {
    targets.push(
      document.scrollingElement || document.documentElement || document.body,
    );
    const appMain = document.querySelector(".app-main");
    if (appMain) {
      targets.push(appMain);
    }
  }
  return targets;
};

const prefersReducedMotion = () =>
  typeof window !== "undefined" &&
  typeof window.matchMedia === "function" &&
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;

const resolveScrollBehavior = (behavior) =>
  behavior === "smooth" && prefersReducedMotion() ? "auto" : behavior;

const smoothScroll = (options = {}) => {
  if (typeof window === "undefined") {
    return;
  }
  const { left = 0, top = 0, behavior = "smooth" } = options;
  const scrollBehavior = resolveScrollBehavior(behavior);
  window.requestAnimationFrame(() => {
    scrollTargets().forEach((el) => {
      if (!el) return;
      if (typeof el.scrollTo === "function") {
        el.scrollTo({ left, top, behavior: scrollBehavior });
      } else {
        el.scrollLeft = left;
        el.scrollTop = top;
      }
    });
  });
};

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) {
      smoothScroll({ ...savedPosition, behavior: "auto" });
      return savedPosition;
    }
    smoothScroll({ left: 0, top: 0, behavior: "smooth" });
    return { left: 0, top: 0 };
  },
});

router.beforeEach(async (to, from, next) => {
  NProgress.start();
  const auth = useAuthStore();
  if (to.meta.requiresAuth && !auth.isAuthenticated && auth.canRefresh) {
    try {
      await auth.refreshSession();
    } catch {
      // Fall through to login redirect below
    }
  }
  const roleHomePath = resolveRoleHomePath(auth);
  if (to.path === "/login" && auth.isAuthenticated) {
    next(resolveSafeReturnTo(to.query?.returnTo) || roleHomePath);
    return;
  }
  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    next({ path: "/login", query: { returnTo: to.fullPath } });
    return;
  }
  if (to.path === "/" && auth.isAuthenticated && roleHomePath !== "/") {
    next(roleHomePath);
    return;
  }
  if (auth.isAuthenticated && auth.rolePending && to.path !== "/onboarding") {
    next("/onboarding");
    return;
  }
  if (to.meta.rolePendingOnly && !auth.rolePending) {
    next(roleHomePath);
    return;
  }
  for (const [guardKey, roles] of Object.entries(ROLE_GUARDS)) {
    if (to.meta?.[guardKey] && !auth.hasAnyRole(roles)) {
      next(roleHomePath);
      return;
    }
  }
  next();
});

router.afterEach(() => {
  NProgress.done();
});

export default router;
