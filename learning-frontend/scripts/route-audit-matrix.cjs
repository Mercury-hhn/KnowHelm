const fs = require("node:fs");
const path = require("node:path");

const VIEWPORTS = [
  { name: "desktop", width: 1440, height: 900 },
  { name: "tablet", width: 768, height: 1024 },
  { name: "mobile", width: 390, height: 844 },
];

const ROLE_ACCOUNTS = {
  public: null,
  pending: {
    synthetic: true,
    account: "pending_demo",
    password:
      process.env.AUDIT_PENDING_PASSWORD ||
      process.env.CAPTURE_PENDING_PASSWORD ||
      "123456",
    profile: {
      role: "PENDING",
      username: "pending_demo",
      nickname: "待分配用户",
    },
  },
  student: {
    account: "student_demo",
    password:
      process.env.AUDIT_STUDENT_PASSWORD ||
      process.env.CAPTURE_STUDENT_PASSWORD ||
      "Student#12345",
    profile: { role: "STUDENT", username: "student_demo", nickname: "顾同学" },
  },
  teacher: {
    account: "teacher_demo",
    password:
      process.env.AUDIT_TEACHER_PASSWORD ||
      process.env.CAPTURE_TEACHER_PASSWORD ||
      "Teacher#12345",
    profile: { role: "TEACHER", username: "teacher_demo", nickname: "陈老师" },
  },
  admin: {
    account: "admin_demo",
    password:
      process.env.AUDIT_ADMIN_PASSWORD ||
      process.env.CAPTURE_ADMIN_PASSWORD ||
      "Admin#12345",
    profile: { role: "ADMIN", username: "admin_demo", nickname: "平台管理员" },
  },
};

const ALL_SUITES = ["system", "responsive", "capture"];

const page = (
  role,
  title,
  routePath,
  route,
  component,
  sampleReason = "static route",
) => ({
  id: `${role}:${routePath}`,
  role,
  title,
  routePath,
  route,
  component,
  sampleReason,
  suites: ALL_SUITES,
});

const ROUTE_AUDIT_MATRIX = [
  page("public", "登录", "/login", "/login", "../views/Login.vue"),
  page(
    "public",
    "忘记密码",
    "/forgot-password",
    "/forgot-password",
    "../views/ForgotPassword.vue",
  ),
  page(
    "pending",
    "角色选择",
    "/onboarding",
    "/onboarding",
    "../views/Onboarding.vue",
  ),

  page("student", "学生首页", "/", "/", "../views/Home.vue"),
  page("student", "课程中心", "/courses", "/courses", "../views/Courses.vue"),
  page(
    "student",
    "课程详情",
    "/course/:id",
    "/course/1",
    "../views/CourseDetail.vue",
    "course id 1 is the stable seeded course sample",
  ),
  page(
    "student",
    "课程讨论",
    "/course/:id/discussion",
    "/course/1/discussion",
    "../views/CourseDiscussion.vue",
    "course id 1 keeps discussion tied to the stable course sample",
  ),
  page(
    "student",
    "资源学习详情",
    "/resources/:pathMatch(.*)*",
    "/resources/audit/resource-study-placeholder.pdf?sourceUrl=/audit-assets/resource-study-placeholder.pdf",
    "../views/ResourceStudyDetail.vue",
    "local deterministic PDF placeholder keeps resource preview audit independent of demo MP4 uploads or external media",
  ),
  page("student", "个人中心", "/me", "/me", "../views/Me.vue"),
  page(
    "student",
    "AI 助手",
    "/assistant",
    "/assistant",
    "../views/Assistant.vue",
  ),
  page("student", "通知", "/notices", "/notices", "../views/Notices.vue"),
  page(
    "student",
    "课程音频",
    "/podcasts",
    "/podcasts",
    "../views/PodcastsPage.vue",
  ),
  page(
    "student",
    "学习路径",
    "/learning-path",
    "/learning-path",
    "../views/LearningPath.vue",
  ),
  page(
    "student",
    "学生作业",
    "/assignments",
    "/assignments",
    "../views/Assignments.vue",
  ),
  page(
    "student",
    "互评任务",
    "/peer-reviews",
    "/peer-reviews",
    "../views/student/PeerReviewTasksPage.vue",
  ),
  page(
    "student",
    "互评提交",
    "/peer-reviews/:id/submit",
    "/peer-reviews/1/submit?submissionId=6",
    "../views/student/PeerReviewSubmitPage.vue",
    "peer review task id 1 and submission id 6 are seeded as an assigned student_demo peer-review pair",
  ),
  page(
    "student",
    "错题本",
    "/wrong-questions",
    "/wrong-questions",
    "../views/WrongQuestions.vue",
  ),
  page(
    "student",
    "消息中心",
    "/messages",
    "/messages",
    "../views/Messages.vue",
  ),
  page(
    "student",
    "测验作答",
    "/quiz/:id/attempt",
    "/quiz/1/attempt",
    "../views/QuizAttempt.vue",
    "quiz id 1 is the stable seeded quiz sample",
  ),
  page(
    "student",
    "学习分析",
    "/analytics",
    "/analytics",
    "../views/Analytics.vue",
  ),
  page(
    "student",
    "学习日历",
    "/calendar",
    "/calendar",
    "../views/LearningCalendar.vue",
  ),
  page(
    "student",
    "成就",
    "/achievements",
    "/achievements",
    "../views/Achievements.vue",
  ),
  page(
    "student",
    "排行榜",
    "/leaderboard",
    "/leaderboard",
    "../views/Leaderboard.vue",
  ),

  page(
    "teacher",
    "教学概览",
    "/teach/overview",
    "/teach/overview",
    "../views/teach/pages/TeachOverview.vue",
  ),
  page(
    "teacher",
    "班级管理",
    "/teach/classes",
    "/teach/classes",
    "../views/teach/pages/TeachClassesPage.vue",
  ),
  page(
    "teacher",
    "课程管理",
    "/teach/courses",
    "/teach/courses",
    "../views/teach/pages/TeachCoursesPage.vue",
  ),
  page(
    "teacher",
    "课程章节",
    "/teach/courses/:id/sections",
    "/teach/courses/1/sections",
    "../views/teach/pages/TeachCourseSectionsPage.vue",
    "course id 1 is the stable teaching course sample",
  ),
  page(
    "teacher",
    "课程 AI 助教",
    "/teach/courses/:id/assistant",
    "/teach/courses/1/assistant",
    "../views/teach/pages/TeachCourseAiProfilePage.vue",
    "course id 1 is the stable teaching course sample",
  ),
  page(
    "teacher",
    "资源管理",
    "/teach/resources",
    "/teach/resources",
    "../views/teach/pages/TeachResourcesPage.vue",
  ),
  page(
    "teacher",
    "知识资产",
    "/teach/knowledge-assets",
    "/teach/knowledge-assets",
    "../views/teach/pages/TeachKnowledgeAssetsPage.vue",
  ),
  page(
    "teacher",
    "作业管理",
    "/teach/assignments",
    "/teach/assignments",
    "../views/teach/pages/TeachAssignmentsPage.vue",
  ),
  page(
    "teacher",
    "作业详情",
    "/teach/assignments/:id",
    "/teach/assignments/1",
    "../views/teach/pages/TeachAssignmentDetailPage.vue",
    "assignment id 1 is the stable assignment sample",
  ),
  page(
    "teacher",
    "教学活动动态",
    "/teach/activity-log",
    "/teach/activity-log",
    "../views/teach/pages/TeachActivityLogPage.vue",
  ),
  page(
    "teacher",
    "数据分析",
    "/teach/analytics",
    "/teach/analytics",
    "../views/teach/pages/TeachAnalyticsDashboard.vue",
  ),
  page(
    "teacher",
    "知识图谱",
    "/teach/knowledge-graph",
    "/teach/knowledge-graph",
    "../views/teach/pages/TeachKnowledgeGraphPage.vue",
  ),
  page(
    "teacher",
    "AI 出题",
    "/teach/questions",
    "/teach/questions",
    "../views/teach/pages/TeachQuestionGeneratorPage.vue",
  ),
  page(
    "teacher",
    "教师画像",
    "/teach/profile",
    "/teach/profile",
    "../views/teach/pages/TeachProfilePage.vue",
  ),
  page(
    "teacher",
    "在线测验",
    "/teach/quiz",
    "/teach/quiz",
    "../views/teach/pages/TeachQuizPage.vue",
  ),
  page(
    "teacher",
    "测验详情",
    "/teach/quiz/:id",
    "/teach/quiz/1",
    "../views/teach/pages/TeachQuizDetailPage.vue",
    "quiz id 1 is the stable teacher quiz sample",
  ),

  page(
    "admin",
    "系统概览",
    "/admin/dashboard",
    "/admin/dashboard",
    "../views/admin/pages/AdminDashboard.vue",
  ),
  page(
    "admin",
    "用户管理",
    "/admin/users",
    "/admin/users",
    "../views/admin/pages/AdminUsersPage.vue",
  ),
  page(
    "admin",
    "学生管理",
    "/admin/students",
    "/admin/students",
    "../views/admin/pages/AdminUsersPage.vue",
    "same component as admin users with STUDENT rolePreset",
  ),
  page(
    "admin",
    "教师管理",
    "/admin/teachers",
    "/admin/teachers",
    "../views/admin/pages/AdminUsersPage.vue",
    "same component as admin users with TEACHER rolePreset",
  ),
  page(
    "admin",
    "课程管理",
    "/admin/courses",
    "/admin/courses",
    "../views/admin/pages/AdminCoursesPage.vue",
  ),
  page(
    "admin",
    "班级管理",
    "/admin/classes",
    "/admin/classes",
    "../views/admin/pages/AdminClassesPage.vue",
  ),
  page(
    "admin",
    "资源管理",
    "/admin/resources",
    "/admin/resources",
    "../views/admin/pages/AdminResourcesPage.vue",
  ),
  page(
    "admin",
    "作业管理",
    "/admin/assignments",
    "/admin/assignments",
    "../views/admin/pages/AdminAssignmentsPage.vue",
  ),
  page(
    "admin",
    "作业详情",
    "/admin/assignments/:id",
    "/admin/assignments/1",
    "../views/admin/pages/AdminAssignmentDetailPage.vue",
    "assignment id 1 is the stable admin assignment sample",
  ),
  page(
    "admin",
    "知识图谱",
    "/admin/knowledge-graph",
    "/admin/knowledge-graph",
    "../views/admin/pages/AdminKnowledgeGraphPage.vue",
  ),
  page(
    "admin",
    "AI 出题",
    "/admin/questions",
    "/admin/questions",
    "../views/admin/pages/AdminQuestionStudioPage.vue",
  ),
  page(
    "admin",
    "公告管理",
    "/admin/notices",
    "/admin/notices",
    "../views/admin/pages/AdminNoticesPage.vue",
  ),
  page(
    "admin",
    "活动日志",
    "/admin/logs",
    "/admin/logs",
    "../views/admin/pages/AdminLogsPage.vue",
  ),
  page(
    "admin",
    "内容审核",
    "/admin/audit",
    "/admin/audit",
    "../views/admin/pages/AdminAudit.vue",
  ),
  page(
    "admin",
    "管理员画像",
    "/admin/profile",
    "/admin/profile",
    "../views/admin/pages/AdminProfilePage.vue",
  ),
  page(
    "admin",
    "RAG 管理",
    "/admin/rag",
    "/admin/rag",
    "../views/admin/pages/AdminRagPage.vue",
  ),
  page(
    "admin",
    "系统设置",
    "/admin/settings",
    "/admin/settings",
    "../views/admin/pages/AdminSettings.vue",
  ),
  page(
    "admin",
    "接口联调",
    "/admin/integration",
    "/admin/integration",
    "../views/admin/pages/AdminRouteBridgePage.vue",
  ),
  page(
    "admin",
    "内容管理",
    "/admin/cms",
    "/admin/cms",
    "../views/admin/pages/AdminCmsPage.vue",
  ),
];

const ROUTE_AUDIT_EXCLUSIONS = [
  {
    routePath: "/teach",
    type: "redirect-alias",
    target: "/teach/overview",
    reason: "workspace root redirects to the audited overview page",
  },
  {
    routePath: "/admin",
    type: "redirect-alias",
    target: "/admin/dashboard",
    reason: "workspace root redirects to the audited dashboard page",
  },
  {
    routePath: "/admin/route-bridge",
    type: "redirect-alias",
    target: "/admin/integration",
    reason:
      "legacy alias renders the same AdminRouteBridgePage component as /admin/integration",
  },
  {
    routePath: "/:pathMatch(.*)*",
    type: "intentional-not-found",
    target: null,
    reason: "404 is intentionally excluded from success-state all-pages audits",
  },
];

const getAuditPages = (suite = "system") =>
  ROUTE_AUDIT_MATRIX.filter((entry) => entry.suites.includes(suite)).map(
    (entry) => ({ ...entry }),
  );

const getAuditPagesByRole = (suite = "system") =>
  getAuditPages(suite).reduce((groups, entry) => {
    groups[entry.role] = groups[entry.role] || [];
    groups[entry.role].push(entry);
    return groups;
  }, {});

const toSafeAuditArtifactName = (value) =>
  String(value || "route")
    .replace(/[^A-Za-z0-9._-]+/g, "-")
    .replace(/^-+|-+$/g, "") || "route";

const extractRouterComponentRoutes = (routerSource) => {
  const sections = [
    {
      prefix: "",
      source: routerSource.slice(0, routerSource.indexOf("// 教师工作区")),
    },
    {
      prefix: "/teach",
      source: routerSource.slice(
        routerSource.indexOf("// 教师工作区"),
        routerSource.indexOf("// 管理后台"),
      ),
    },
    {
      prefix: "/admin",
      source: routerSource.slice(
        routerSource.indexOf("// 管理后台"),
        routerSource.indexOf("// 404 catch-all"),
      ),
    },
  ];
  const routePattern =
    /\{\s*path:\s*['"]([^'"]+)['"][\s\S]*?component:\s*\(\)\s*=>\s*import\(['"]([^'"]+)['"]\)/g;
  const routes = [];
  for (const section of sections) {
    let match;
    while ((match = routePattern.exec(section.source))) {
      const routePath = normalizeRoutePath(section.prefix, match[1]);
      const component = match[2];
      if (component.includes("/layouts/")) continue;
      routes.push({ routePath, component });
    }
  }
  return routes;
};

const normalizeRoutePath = (parentPath, routePath) => {
  if (!routePath) return parentPath || "/";
  if (routePath.startsWith("/")) return routePath;
  if (!parentPath || parentPath === "/")
    return `/${routePath}`.replace(/\/+/g, "/");
  return `${parentPath.replace(/\/$/, "")}/${routePath}`.replace(/\/+/g, "/");
};

const validateRouteAuditMatrix = (
  routerFile = path.resolve(__dirname, "..", "src", "router", "index.js"),
) => {
  const routerSource = fs.readFileSync(routerFile, "utf8");
  const routerRoutes = extractRouterComponentRoutes(routerSource);
  const audited = getAuditPages("system").map(({ routePath, component }) => ({
    routePath,
    component,
  }));
  const excludedPaths = new Set(
    ROUTE_AUDIT_EXCLUSIONS.map((item) => item.routePath),
  );
  const notFound =
    /name:\s*["']NotFound["']/.test(routerSource) &&
    routerSource.includes("../views/NotFound.vue");
  const comparableRouterRoutes = routerRoutes.filter(
    (route) =>
      route.component !== "../views/NotFound.vue" &&
      !excludedPaths.has(route.routePath),
  );

  const key = ({ routePath, component }) => `${routePath} -> ${component}`;
  const auditedKeys = new Set(audited.map(key));
  const routerKeys = new Set(comparableRouterRoutes.map(key));
  const duplicateAuditIds = ROUTE_AUDIT_MATRIX.map((entry) => entry.id).filter(
    (id, index, ids) => ids.indexOf(id) !== index,
  );
  const missingFromAudit = comparableRouterRoutes.filter(
    (route) => !auditedKeys.has(key(route)),
  );
  const staleAuditEntries = audited.filter(
    (route) => !routerKeys.has(key(route)),
  );
  const sampledDynamicWithoutReason = ROUTE_AUDIT_MATRIX.filter(
    (entry) =>
      entry.routePath.includes(":") &&
      (!entry.route ||
        entry.route === entry.routePath ||
        entry.sampleReason === "static route"),
  );

  return {
    ok:
      duplicateAuditIds.length === 0 &&
      missingFromAudit.length === 0 &&
      staleAuditEntries.length === 0 &&
      sampledDynamicWithoutReason.length === 0 &&
      notFound &&
      excludedPaths.has("/:pathMatch(.*)*"),
    totalAudited: audited.length,
    totalRouterComparable: comparableRouterRoutes.length,
    exclusions: ROUTE_AUDIT_EXCLUSIONS.length,
    duplicateAuditIds,
    missingFromAudit,
    staleAuditEntries,
    sampledDynamicWithoutReason,
    notFoundExcluded: notFound && excludedPaths.has("/:pathMatch(.*)*"),
  };
};

module.exports = {
  VIEWPORTS,
  ROLE_ACCOUNTS,
  ROUTE_AUDIT_MATRIX,
  ROUTE_AUDIT_EXCLUSIONS,
  getAuditPages,
  getAuditPagesByRole,
  toSafeAuditArtifactName,
  validateRouteAuditMatrix,
};
