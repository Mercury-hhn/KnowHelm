import {
  BarChart3,
  Bell,
  BookOpen,
  Boxes,
  Cable,
  FileCog,
  FileEdit,
  FileText,
  FolderOpen,
  GraduationCap,
  NotebookPen,
  ScanSearch,
  SearchCheck,
  Settings,
  SquareUserRound,
  UserCog,
  Users,
} from "lucide-vue-next";
import { ROLE_GUARDS } from "@/permissions/matrix";

export function teacherSections(t) {
  const navItems = [
    {
      key: "overview",
      path: "/teach/overview",
      label: t("teach.layout.nav.overview"),
      iconPaths: [
        "M3.75 6A2.25 2.25 0 0 1 6 3.75h2.25A2.25 2.25 0 0 1 10.5 6v2.25a2.25 2.25 0 0 1-2.25 2.25H6a2.25 2.25 0 0 1-2.25-2.25V6ZM3.75 15.75A2.25 2.25 0 0 1 6 13.5h2.25a2.25 2.25 0 0 1 2.25 2.25V18a2.25 2.25 0 0 1-2.25 2.25H6A2.25 2.25 0 0 1 3.75 18v-2.25ZM13.5 6a2.25 2.25 0 0 1 2.25-2.25H18A2.25 2.25 0 0 1 20.25 6v2.25A2.25 2.25 0 0 1 18 10.5h-2.25a2.25 2.25 0 0 1-2.25-2.25V6ZM13.5 15.75a2.25 2.25 0 0 1 2.25-2.25H18a2.25 2.25 0 0 1 2.25 2.25V18A2.25 2.25 0 0 1 18 20.25h-2.25A2.25 2.25 0 0 1 13.5 18v-2.25Z",
      ],
    },
    {
      key: "courses",
      path: "/teach/courses",
      label: t("teach.layout.nav.courses"),
      iconPaths: [
        "M12 6.253v13m0-13C10.832 5.483 9.246 5 7.5 5A4.5 4.5 0 0 0 3 9.5v8.75A2.75 2.75 0 0 0 5.75 21H18.25A2.75 2.75 0 0 0 21 18.25V9.5A4.5 4.5 0 0 0 16.5 5c-1.746 0-3.332.483-4.5 1.253Z",
      ],
    },
    {
      key: "classes",
      path: "/teach/classes",
      label: t("teach.layout.nav.classes"),
      iconPaths: [
        "M3.75 21h16.5M4.5 3h15a.75.75 0 0 1 .75.75v16.5a.75.75 0 0 1-.75.75h-15a.75.75 0 0 1-.75-.75V3.75A.75.75 0 0 1 4.5 3Zm3 4.5h9m-9 4.5h9m-9 4.5h4.5",
      ],
    },
    {
      key: "resources",
      path: "/teach/resources",
      label: t("teach.layout.nav.resources"),
      iconPaths: [
        "M3.75 5.25A2.25 2.25 0 0 1 6 3h3.879a2.25 2.25 0 0 1 1.591.659l1.872 1.871A2.25 2.25 0 0 0 14.933 6H18A2.25 2.25 0 0 1 20.25 8.25v9A2.25 2.25 0 0 1 18 19.5H6A2.25 2.25 0 0 1 3.75 17.25v-12Z",
      ],
    },
    {
      key: "knowledgeAssets",
      path: "/teach/knowledge-assets",
      label: t("teach.layout.nav.knowledgeAssets"),
      iconPaths: [
        "M4.5 6.75h15m-15 5.25h15m-15 5.25h9M3 5.25A2.25 2.25 0 0 1 5.25 3h13.5A2.25 2.25 0 0 1 21 5.25v13.5A2.25 2.25 0 0 1 18.75 21H5.25A2.25 2.25 0 0 1 3 18.75V5.25Z",
      ],
    },
    {
      key: "assignments",
      path: "/teach/assignments",
      label: t("teach.layout.nav.assignments"),
      iconPaths: [
        "M9 12h3.75M9 15h3.75M9 18h3.75m3 .75H18a2.25 2.25 0 0 0 2.25-2.25V6.108c0-1.135-.845-2.098-1.976-2.192a48.424 48.424 0 0 0-1.123-.08m-5.801 0c-.065.21-.1.433-.1.664 0 .414.336.75.75.75h4.5a.75.75 0 0 0 .75-.75 2.25 2.25 0 0 0-.1-.664m-5.8 0A2.251 2.251 0 0 1 13.5 2.25H15c1.012 0 1.867.668 2.15 1.586m-5.8 0c-.376.023-.75.05-1.124.08C9.095 4.01 8.25 4.973 8.25 6.108V8.25m0 0H4.875c-.621 0-1.125.504-1.125 1.125v11.25c0 .621.504 1.125 1.125 1.125h9.75c.621 0 1.125-.504 1.125-1.125V9.375c0-.621-.504-1.125-1.125-1.125H8.25ZM6.75 12h.008v.008H6.75V12Zm0 3h.008v.008H6.75V15Zm0 3h.008v.008H6.75V18Z",
      ],
    },
    {
      key: "quiz",
      path: "/teach/quiz",
      label: t("teach.layout.nav.quiz"),
      iconPaths: [
        "M9 12.75 11.25 15 15 9.75M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0Z",
      ],
    },
    {
      key: "knowledgeGraph",
      path: "/teach/knowledge-graph",
      label: t("teach.layout.nav.knowledgeGraph"),
      iconPaths: [
        "M6.75 6.75h.008v.008H6.75V6.75Zm0 10.5h.008v.008H6.75V17.25Zm10.5-10.5h.008v.008H17.25V6.75Zm0 10.5h.008v.008H17.25V17.25ZM8.25 6.75h7.5m-9 10.5h9m-9-9 10.5 7.5m0-7.5-10.5 7.5",
      ],
    },
    {
      key: "questions",
      path: "/teach/questions",
      label: t("teach.layout.nav.questions"),
      iconPaths: [
        "M6.75 4.5h7.5A2.25 2.25 0 0 1 16.5 6.75v10.5a2.25 2.25 0 0 1-2.25 2.25h-7.5A2.25 2.25 0 0 1 4.5 17.25V6.75A2.25 2.25 0 0 1 6.75 4.5Z",
        "M8.25 8.25h4.5M8.25 11.25h4.5M8.25 14.25h2.25",
        "M18.75 6.75 19.5 9l2.25.75-2.25.75-.75 2.25L18 10.5l-2.25-.75L18 9l.75-2.25Z",
      ],
    },
    {
      key: "activityLog",
      path: "/teach/activity-log",
      label: t("teach.activity.title"),
      iconPaths: ["M12 6v6l4 2m5-2a9 9 0 1 1-18 0 9 9 0 0 1 18 0Z"],
    },
    {
      key: "analytics",
      path: "/teach/analytics",
      label: t("teach.layout.nav.analytics"),
      iconPaths: [
        "M3 13.125C3 12.504 3.504 12 4.125 12h2.25c.621 0 1.125.504 1.125 1.125v6.75C7.5 20.496 6.996 21 6.375 21h-2.25A1.125 1.125 0 0 1 3 19.875v-6.75ZM9.75 8.625c0-.621.504-1.125 1.125-1.125h2.25c.621 0 1.125.504 1.125 1.125v11.25c0 .621-.504 1.125-1.125 1.125h-2.25a1.125 1.125 0 0 1-1.125-1.125V8.625ZM16.5 4.125c0-.621.504-1.125 1.125-1.125h2.25C20.496 3 21 3.504 21 4.125v15.75c0 .621-.504 1.125-1.125 1.125h-2.25a1.125 1.125 0 0 1-1.125-1.125V4.125Z",
      ],
    },
    {
      key: "profile",
      path: "/teach/profile",
      label: t("teach.layout.nav.profile"),
      iconPaths: [
        "M15.75 6a3.75 3.75 0 1 1-7.5 0 3.75 3.75 0 0 1 7.5 0ZM4.501 20.118a7.5 7.5 0 0 1 14.998 0A17.933 17.933 0 0 1 12 21.75c-2.676 0-5.216-.584-7.499-1.632Z",
      ],
    },
  ];

  const navSections = [
    {
      key: "workspace",
      label: t("teach.layout.sections.workspace"),
      items: navItems.filter((item) =>
        ["overview", "assignments", "quiz", "analytics"].includes(item.key),
      ),
    },
    {
      key: "teaching",
      label: t("teach.layout.sections.teaching"),
      items: navItems.filter((item) =>
        ["courses", "classes", "resources", "knowledgeAssets"].includes(
          item.key,
        ),
      ),
    },
    {
      key: "tools",
      label: t("teach.layout.sections.tools"),
      items: navItems.filter((item) =>
        ["knowledgeGraph", "questions", "activityLog", "profile"].includes(
          item.key,
        ),
      ),
    },
  ];

  return navSections;
}

export function adminSections(t) {
  const navItems = [
    {
      key: "dashboard",
      path: "/admin/dashboard",
      label: t("admin.layout.nav.dashboard"),
      icon: BarChart3,
    },
    {
      key: "users",
      path: "/admin/users",
      label: t("admin.layout.nav.users"),
      icon: Users,
    },
    {
      key: "students",
      path: "/admin/students",
      label: t("admin.layout.nav.students"),
      icon: GraduationCap,
    },
    {
      key: "teachers",
      path: "/admin/teachers",
      label: t("admin.layout.nav.teachers"),
      icon: UserCog,
    },
    {
      key: "courses",
      path: "/admin/courses",
      label: t("admin.layout.nav.courses"),
      icon: BookOpen,
    },
    {
      key: "classes",
      path: "/admin/classes",
      label: t("admin.layout.nav.classes"),
      icon: Boxes,
    },
    {
      key: "resources",
      path: "/admin/resources",
      label: t("admin.layout.nav.resources"),
      icon: FolderOpen,
    },
    {
      key: "assignments",
      path: "/admin/assignments",
      label: t("admin.layout.nav.assignments"),
      icon: NotebookPen,
    },
    {
      key: "knowledgeGraph",
      path: "/admin/knowledge-graph",
      label: t("admin.layout.nav.knowledgeGraph"),
      icon: ScanSearch,
    },
    {
      key: "questions",
      path: "/admin/questions",
      label: t("admin.layout.nav.questions"),
      icon: SearchCheck,
    },
    {
      key: "notices",
      path: "/admin/notices",
      label: t("admin.layout.nav.notices"),
      icon: Bell,
    },
    {
      key: "logs",
      path: "/admin/logs",
      label: t("admin.layout.nav.logs"),
      icon: FileText,
    },
    {
      key: "audit",
      path: "/admin/audit",
      label: t("admin.layout.nav.audit"),
      icon: FileCog,
    },
    {
      key: "rag",
      path: "/admin/rag",
      label: t("admin.layout.nav.rag"),
      icon: SearchCheck,
    },
    {
      key: "settings",
      path: "/admin/settings",
      label: t("admin.layout.nav.settings"),
      icon: Settings,
    },
    {
      key: "profile",
      path: "/admin/profile",
      label: t("admin.layout.nav.profile"),
      icon: SquareUserRound,
    },
    {
      key: "integration",
      path: "/admin/integration",
      label: t("admin.layout.nav.integration"),
      icon: Cable,
    },
    {
      key: "cms",
      path: "/admin/cms",
      label: t("admin.layout.nav.cms"),
      icon: FileEdit,
    },
  ];

  const navSections = [
    {
      key: "overview",
      label: t("admin.layout.sections.overview"),
      items: navItems.filter((item) => ["dashboard"].includes(item.key)),
    },
    {
      key: "users",
      label: t("admin.layout.sections.users"),
      items: navItems.filter((item) =>
        ["users", "students", "teachers"].includes(item.key),
      ),
    },
    {
      key: "content",
      label: t("admin.layout.sections.content"),
      items: navItems.filter((item) =>
        ["courses", "classes", "resources", "assignments"].includes(item.key),
      ),
    },
    {
      key: "governance",
      label: t("admin.layout.sections.governance"),
      items: navItems.filter((item) =>
        [
          "notices",
          "audit",
          "logs",
          "questions",
          "knowledgeGraph",
          "rag",
        ].includes(item.key),
      ),
    },
    {
      key: "system",
      label: t("admin.layout.sections.system"),
      items: navItems.filter((item) =>
        ["settings", "integration", "cms", "profile"].includes(item.key),
      ),
    },
  ];

  return navSections;
}

// Navigation reads the same metadata and role matrix as the router guard.
export function canNavigate(router, auth, path) {
  const resolved = router.resolve(path);
  if (
    !auth.isAuthenticated ||
    auth.rolePending ||
    !resolved.matched.length ||
    resolved.name === "NotFound"
  )
    return false;
  return resolved.matched.every(
    ({ meta = {} }) =>
      !meta.rolePendingOnly &&
      Object.entries(ROLE_GUARDS).every(
        ([guard, roles]) => !meta[guard] || auth.hasAnyRole(roles),
      ),
  );
}

export const commonBlueprint = [
  ["/courses", "layout.nav.courses"],
  ["/assignments", "layout.nav.assignments"],
  ["/assistant", "layout.nav.assistant"],
  ["/", "layout.nav.home"],
  ["/learning-path", "layout.nav.learningPath"],
  ["/peer-reviews", "studentPeerReview.actions.openTasks"],
  ["/wrong-questions", "wrongQuestionsPage.hero.title"],
  ["/calendar", "calendarPage.hero.title"],
  ["/analytics", "layout.nav.analytics"],
  ["/achievements", "achievementsPage.hero.title"],
  ["/leaderboard", "layout.nav.leaderboard"],
  ["/podcasts", "layout.nav.podcasts"],
  ["/messages", "layout.nav.messages"],
  ["/notices", "layout.nav.notices"],
  ["/me", "layout.nav.me"],
];

export function activeNavigationPath(items, path) {
  if (path.startsWith("/course/")) return "/courses";
  if (path.startsWith("/quiz/")) return "/assignments";
  return [...items]
    .sort((a, b) => b.path.length - a.path.length)
    .find((item) => path === item.path || path.startsWith(`${item.path}/`))
    ?.path;
}
