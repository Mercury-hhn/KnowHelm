const { chromium } = require("playwright");
const fs = require("fs");
const path = require("path");

const origin = process.env.SHOT_ORIGIN || "http://127.0.0.1:4173";
const out = "D:/biyesheji/xuexitong";
const shotTarget = String(process.env.SHOT_TARGET || "all").toLowerCase();
const shouldRun = (...names) =>
  shotTarget === "all" || names.map((item) => item.toLowerCase()).includes(shotTarget);
const logFile = path.join(out, "capture-design-shots.log");
const logStep = (message) =>
  fs.appendFileSync(logFile, `${new Date().toISOString()} ${message}\n`);
const defaultViewport = { width: 1600, height: 1260 };

const studentProfile = {
  id: 7,
  username: "2024001",
  nickname: "林沐",
  role: "STUDENT",
};

const pendingProfile = {
  id: 7,
  username: "2024001",
  nickname: "林沐",
  role: "PENDING",
};

const courses = [
  {
    id: 101,
    title: "高等数学基础",
    description: "围绕极限、连续、导数与微分建立清晰的课程学习路径。",
    teacherName: "张老师",
    enrollCount: 128,
    progress: 74,
    status: "ACTIVE",
    category: "数学分析",
    aiReason: "建议本周优先完成第 3 章极限与连续练习。",
    enrolled: true,
    createdAt: "2026-03-01T08:00:00Z",
  },
  {
    id: 102,
    title: "机器学习导论",
    description: "从监督学习到模型评估，建立机器学习的完整基础。",
    teacherName: "李老师",
    enrollCount: 96,
    progress: 58,
    status: "ACTIVE",
    category: "人工智能",
    aiReason: "继续推进模型评估与过拟合控制部分。",
    enrolled: true,
    createdAt: "2026-02-25T08:00:00Z",
  },
  {
    id: 103,
    title: "大学英语写作",
    description: "强化段落结构、学术表达与常见修订策略。",
    teacherName: "王老师",
    enrollCount: 84,
    progress: 100,
    status: "COMPLETED",
    category: "语言学习",
    enrolled: true,
    createdAt: "2026-02-10T08:00:00Z",
  },
];

const courseDetail = {
  id: 101,
  title: "高等数学基础",
  description:
    "本课程聚焦极限、连续、导数与微分，在概念理解和题型训练之间建立稳定衔接。",
  teacherName: "张老师",
  category: "数学分析",
  status: "ACTIVE",
  enrollCount: 128,
  sections: [
    {
      id: 11,
      title: "极限与连续",
      resources: [
        {
          id: 201,
          title: "极限概念导学",
          type: "PDF",
          url: "/resources/math/limit-guide.pdf",
        },
        {
          id: 202,
          title: "课堂讲义与例题",
          type: "PDF",
          url: "/resources/math/lecture-notes.pdf",
        },
      ],
    },
    {
      id: 12,
      title: "导数与微分",
      resources: [
        {
          id: 203,
          title: "导数的物理意义",
          type: "VIDEO",
          url: "/resources/math/derivative-intro.mp4",
        },
        {
          id: 204,
          title: "典型习题训练",
          type: "QUIZ",
          url: "/resources/math/derivative-quiz.pdf",
        },
      ],
    },
  ],
};

const assignments = [
  {
    id: 301,
    title: "极限与连续作业",
    courseTitle: "高等数学基础",
    description: "完成极限定义、左右极限和连续性判断的练习。",
    deadline: "2026-03-22T18:00:00Z",
    submitted: false,
    graded: false,
  },
  {
    id: 302,
    title: "模型评估分析报告",
    courseTitle: "机器学习导论",
    description: "整理准确率、召回率与 F1 的使用场景。",
    deadline: "2026-03-24T20:00:00Z",
    submitted: true,
    graded: false,
  },
  {
    id: 303,
    title: "英语写作复盘",
    courseTitle: "大学英语写作",
    description: "根据教师批注完成修订稿。",
    deadline: "2026-03-18T10:00:00Z",
    submitted: true,
    graded: true,
    score: 92,
  },
];

const notices = [
  {
    id: 501,
    title: "高数课程章节更新",
    content: "第 3 章新增极限证明专题与习题解析。",
    priority: "HIGH",
    creatorName: "教务系统",
    createdAt: "2026-03-18T08:00:00Z",
  },
  {
    id: 502,
    title: "周学习提醒",
    content: "请在周五前完成高等数学基础的本周任务。",
    priority: "NORMAL",
    creatorName: "学习平台",
    createdAt: "2026-03-17T09:00:00Z",
  },
];

const notifications = [
  {
    id: 601,
    type: "ASSIGNMENT",
    title: "高数作业待提交",
    content: "极限与连续作业将在 3 月 22 日 18:00 截止。",
    createdAt: "2026-03-19T08:30:00Z",
    read: false,
  },
  {
    id: 602,
    type: "GRADE",
    title: "英语写作已评分",
    content: "你的英语写作复盘已评分，当前得分 92 分。",
    createdAt: "2026-03-18T18:10:00Z",
    read: true,
  },
  {
    id: 603,
    type: "SYSTEM",
    title: "学习路径已更新",
    content: "系统已根据最近学习记录调整高数课程的下一步推荐。",
    createdAt: "2026-03-18T12:00:00Z",
    read: false,
  },
];

const assistantSessions = [
  {
    id: "session-1",
    title: "请帮我梳理极限与连续的重点",
    createdAt: "2026-03-18T10:00:00Z",
    updatedAt: "2026-03-18T10:12:00Z",
    courseId: 101,
    messages: [
      {
        role: "user",
        content: "请帮我梳理极限与连续的重点",
        timestamp: "2026-03-18T10:01:00Z",
      },
      {
        role: "assistant",
        content:
          "可以从三个层面复习：1. 极限定义与运算规则。2. 连续性的判定条件。3. 典型题型中的夹逼、左右极限与间断点分析。",
        timestamp: "2026-03-18T10:02:00Z",
      },
    ],
  },
];

const api = (data) => ({
  status: 200,
  contentType: "application/json",
  body: JSON.stringify({ code: 0, msg: "ok", data }),
});

async function installMocks(context) {
  await context.route("**/*", async (route) => {
    const req = route.request();
    const url = new URL(req.url());
    const p = url.pathname;
    const method = req.method();
    const isAppDocumentResourceRoute =
      req.isNavigationRequest() &&
      url.origin === origin &&
      p.startsWith("/resources/");
    const isApi =
      p.startsWith("/api/") ||
      p.startsWith("/files/") ||
      p.startsWith("/resources/") ||
      url.port === "8080";

    if (!isApi) {
      await route.continue();
      return;
    }

    if (isAppDocumentResourceRoute) {
      await route.continue();
      return;
    }

    if (
      p.startsWith("/files/") ||
      p.startsWith("/resources/") ||
      url.port === "8080"
    ) {
      await route.fulfill({
        status: 200,
        contentType: "application/octet-stream",
        body: "mock-resource",
      });
      return;
    }

    if (p === "/api/courses") return route.fulfill(api({ records: courses }));
    if (p === "/api/enrollments") return route.fulfill(api(courses));
    if (p === "/api/courses/101") return route.fulfill(api(courseDetail));
    if (p === "/api/courses/101/sections")
      return route.fulfill(api(courseDetail.sections));
    if (p === "/api/enroll/101/status")
      return route.fulfill(api({ enrolled: true }));
    if (p === "/api/assignments/learning")
      return route.fulfill(api(assignments));
    if (p === "/api/notices") return route.fulfill(api(notices));
    if (p === "/api/notifications/history")
      return route.fulfill(api(notifications));
    if (p === "/api/notifications/unread-count")
      return route.fulfill(api({ count: 2 }));
    if (p === "/api/notifications/missed")
      return route.fulfill(
        api([
          { id: 701, title: "离线期间新增学习提醒" },
          { id: 702, title: "教师发布了新的作业说明" },
        ]),
      );
    if (p === "/api/stats/my")
      return route.fulfill(
        api({
          enrolled: 3,
          hours: 18.5,
          averageProgress: 77,
          cohortAverageProgress: 69,
        }),
      );
    if (p === "/api/stats/trends/weekly")
      return route.fulfill(
        api({
          dates: [
            "03-13",
            "03-14",
            "03-15",
            "03-16",
            "03-17",
            "03-18",
            "03-19",
          ],
          personalProgress: [42, 58, 65, 74, 88, 80, 76],
          cohortProgress: [35, 44, 50, 57, 62, 66, 68],
        }),
      );
    if (p === "/api/stats/heatmap")
      return route.fulfill(
        api({
          data: [
            { date: "2026-03-01", count: 1 },
            { date: "2026-03-02", count: 2 },
            { date: "2026-03-03", count: 3 },
            { date: "2026-03-05", count: 2 },
            { date: "2026-03-07", count: 4 },
            { date: "2026-03-09", count: 2 },
            { date: "2026-03-11", count: 3 },
            { date: "2026-03-13", count: 5 },
            { date: "2026-03-15", count: 4 },
            { date: "2026-03-17", count: 3 },
            { date: "2026-03-18", count: 4 },
            { date: "2026-03-19", count: 2 },
          ],
        }),
      );
    if (p === "/api/stats/knowledge-radar")
      return route.fulfill(
        api({
          labels: ["极限", "连续", "导数", "微分", "应用题"],
          userData: [86, 79, 72, 68, 61],
          avgData: [70, 66, 63, 58, 52],
        }),
      );
    if (p === "/api/leaderboard/global")
      return route.fulfill(
        api({
          rankings: [
            { rank: 1, userName: "林沐", score: 96 },
            { rank: 2, userName: "苏晴", score: 91 },
            { rank: 3, userName: "周屿", score: 88 },
          ],
          currentUser: { rank: 1, score: 96 },
        }),
      );
    if (p === "/api/stats/course/101")
      return route.fulfill(api({ enrollCount: 128, finishRate: 78 }));
    if (p === "/api/courses/101/comments")
      return route.fulfill(
        api({
          items: [
            {
              id: 801,
              content: "极限证明部分如果能再补一份步骤模板会更容易复习。",
              createdAt: "2026-03-18T09:00:00Z",
              userId: 7,
              nickname: "林沐",
            },
            {
              id: 802,
              content: "建议先把左右极限和连续性定义一起记。",
              createdAt: "2026-03-17T16:20:00Z",
              userId: 8,
              nickname: "苏晴",
            },
          ],
          total: 2,
          page: 1,
        }),
      );
    if (p === "/api/courses/101/rating")
      return route.fulfill(api({ average: 4.8, count: 128, userScore: 5 }));
    if (p === "/api/learning-paths/course/101")
      return route.fulfill(
        api({
          id: 901,
          totalCount: 4,
          masteredCount: 3,
          progressPercent: 75,
          aiReason: "基于最近练习结果，建议先巩固极限证明与连续性判定。",
          path: [
            {
              id: 11,
              name: "极限与连续",
              description: "完成极限与连续重点训练",
              status: "pending",
            },
            {
              id: 12,
              name: "导数与微分",
              description: "理解导数定义和基本运算",
              status: "mastered",
            },
          ],
        }),
      );
    if (p === "/api/knowledge-graph/search") return route.fulfill(api([]));
    if (p === "/api/progress") return route.fulfill(api({ success: true }));
    if (p === "/api/learn/video/201/progress" && method === "GET")
      return route.fulfill(
        api({ currentTime: 0, duration: 600, completed: false }),
      );
    if (p === "/api/learn/video/201/progress" && method === "POST")
      return route.fulfill(api({ success: true }));
    if (p === "/api/ai/assistant/chat")
      return route.fulfill(
        api({
          answer:
            "建议先按“定义-性质-题型”三层结构梳理极限与连续内容，再用 3 道典型题验证掌握情况。",
        }),
      );

    return route.fulfill(api({ success: true }));
  });
}

async function setAuth(page, profile, extras = {}) {
  await page.addInitScript(
    ({ profile, extras }) => {
      sessionStorage.clear();
      localStorage.clear();
      const now = Date.now();
      sessionStorage.setItem("learning_token", "mock-token");
      sessionStorage.setItem("learning_refresh_token", "mock-refresh");
      sessionStorage.setItem(
        "learning_token_expire_at",
        String(now + 86400000),
      );
      sessionStorage.setItem(
        "learning_refresh_expire_at",
        String(now + 604800000),
      );
      sessionStorage.setItem("learning_profile", JSON.stringify(profile));
      Object.entries(extras.local || {}).forEach(([key, value]) =>
        localStorage.setItem(
          key,
          typeof value === "string" ? value : JSON.stringify(value),
        ),
      );
    },
    { profile, extras },
  );
}

async function createContext(browser, viewport = defaultViewport) {
  const context = await browser.newContext({
    viewport,
    serviceWorkers: "block",
  });
  await installMocks(context);
  return context;
}

async function captureShot(browser, config) {
  logStep(`[START] ${config.file}`);
  const viewport = config.viewport || defaultViewport;
  const context = await createContext(browser, viewport);
  const page = await context.newPage();

  if (config.profile) {
    logStep(`[AUTH] ${config.file}`);
    await setAuth(page, config.profile, config.extras || {});
  }

  if (config.navigate) {
    logStep(`[GOTO] ${config.file} ${config.navigate}`);
    await page.goto(`${origin}${config.navigate}`, {
      waitUntil: config.waitUntil || "domcontentloaded",
    });
  }

  if (config.prepare) {
    logStep(`[PREPARE] ${config.file}`);
    try {
      await config.prepare(page);
      logStep(`[PREPARED] ${config.file}`);
    } catch (error) {
      const debug = await page
        .evaluate(() => ({
          href: window.location.href,
          title: document.title,
          text: document.body?.innerText?.slice(0, 500) || "",
          hasApp: Boolean(document.querySelector("#app")),
          bodyClass: document.body?.className || "",
        }))
        .catch(() => ({
          href: page.url(),
          title: "",
          text: "",
          hasApp: false,
          bodyClass: "",
        }));
      console.error(`[SHOT_DEBUG] ${config.file} ${JSON.stringify(debug)}`);
      throw error;
    }
  }

  await page.waitForTimeout(config.settleMs || 700);
  logStep(`[SHOT] ${config.file}`);
  if (config.captureLocator) {
    await page.locator(config.captureLocator).screenshot({
      path: path.join(out, config.file),
      animations: "disabled",
      timeout: 15000,
    });
  } else {
    await page.screenshot({
      path: path.join(out, config.file),
      clip: {
        x: 0,
        y: 0,
        width: viewport.width,
        height: viewport.height,
      },
      animations: "disabled",
      timeout: 15000,
    });
  }

  logStep(`[DONE] ${config.file}`);
  await context.close();
}

async function main() {
  fs.writeFileSync(logFile, "");
  logStep(`[MAIN] target=${shotTarget}`);
  const browser = await chromium.launch({ headless: true });

  if (shouldRun("login")) {
    await captureShot(browser, {
      file: "login-page-redesign-20260320.png",
      navigate: "/login",
      fullPage: true,
    });
  }

  if (shouldRun("onboarding", "role-selection")) {
    await captureShot(browser, {
      file: "role-selection-page-20260320.png",
      profile: pendingProfile,
      navigate: "/onboarding",
      fullPage: true,
    });
  }

  if (shouldRun("courses")) {
    await captureShot(browser, {
      file: "courses-page-20260320.png",
      profile: studentProfile,
      navigate: "/courses",
      locator: ".courses-page",
      prepare: async (page) => {
        await page.waitForSelector(".course-card", { timeout: 10000 });
      },
    });
  }

  if (shouldRun("course-detail", "detail")) {
    await captureShot(browser, {
      file: "course-detail-page-20260320.png",
      profile: studentProfile,
      navigate: "/course/101",
      prepare: async (page) => {
        const firstSection = page.locator(".section-header").first();
        if ((await firstSection.count()) > 0) {
          await firstSection.click();
          await page.waitForTimeout(400);
        }
      },
    });
  }

  if (shouldRun("resource-study", "resource")) {
    await captureShot(browser, {
      file: "resource-study-page-20260320.png",
      profile: studentProfile,
      navigate: "/course/101",
      prepare: async (page) => {
        await page.evaluate(() => {
          window.open = (targetUrl) => {
            const app = document.querySelector("#app")?.__vue_app__;
            const router = app?.config?.globalProperties?.$router;
            if (router && typeof targetUrl === "string") {
              router.push(targetUrl);
            }
            return null;
          };
        });
        const firstSection = page.locator(".section-header").first();
        if ((await firstSection.count()) > 0) {
          await firstSection.click();
        }
        const firstResource = page.locator(".resource-item").first();
        await firstResource.waitFor({ timeout: 10000 });
        await firstResource.dispatchEvent("click");
        await page.waitForSelector(".resource-study-page", { timeout: 10000 });
      },
      locator: ".resource-study-page",
      settleMs: 1000,
    });
  }

  if (shouldRun("analytics")) {
    await captureShot(browser, {
      file: "analytics-dashboard-page-20260320.png",
      profile: studentProfile,
      viewport: { width: 1440, height: 960 },
      captureLocator: ".app-layout",
      navigate: "/analytics",
      prepare: async (page) => {
        await page.waitForTimeout(2200);
      },
      settleMs: 1200,
    });
  }

  if (shouldRun("assignments", "assignment")) {
    await captureShot(browser, {
      file: "assignments-flow-page-20260320.png",
      profile: studentProfile,
      navigate: "/assignments",
      prepare: async (page) => {
        await page.waitForTimeout(1800);
        await page.waitForSelector(".assignment-card", { timeout: 10000 });
        await page.locator(".submit-btn").first().click();
        await page.waitForTimeout(450);
        const textarea = page.locator(".el-dialog textarea").first();
        if ((await textarea.count()) > 0) {
          await textarea.fill(
            "我已整理极限与连续作业的证明过程，并补充了关键步骤说明。",
          );
        }
        await page.waitForSelector(".ep-overlay-dialog,.el-overlay-dialog", {
          timeout: 10000,
        });
      },
      settleMs: 700,
    });
  }

  if (shouldRun("notices", "notice")) {
    await captureShot(browser, {
      file: "notices-page-20260320.png",
      profile: studentProfile,
      navigate: "/notices",
      prepare: async (page) => {
        await page.waitForTimeout(1800);
      },
    });
  }

  if (shouldRun("assistant")) {
    await captureShot(browser, {
      file: "assistant-page-20260320.png",
      profile: studentProfile,
      extras: {
        local: {
        assistant_sessions_v1: assistantSessions,
        assistant_active_session_v1: "session-1",
      },
    },
      navigate: "/assistant",
      prepare: async (page) => {
        await page.waitForTimeout(2000);
      },
      settleMs: 900,
    });
  }

  console.log("screenshots created");
  await browser.close();
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
