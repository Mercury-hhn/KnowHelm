const { chromium } = require("playwright");

const origin = "http://127.0.0.1:4173";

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
    const isApi =
      p.startsWith("/api/") ||
      p.startsWith("/files/") ||
      p.startsWith("/resources/") ||
      url.port === "8080";

    if (!isApi) {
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

    if (p === "/api/stats/my") {
      return route.fulfill(
        api({
          enrolled: 3,
          hours: 18.5,
          averageProgress: 77,
          cohortAverageProgress: 69,
        }),
      );
    }
    if (p === "/api/stats/trends/weekly") {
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
    }
    if (p === "/api/stats/heatmap") {
      return route.fulfill(
        api({
          data: [
            { date: "2026-03-01", count: 1 },
            { date: "2026-03-02", count: 2 },
          ],
        }),
      );
    }
    if (p === "/api/stats/knowledge-radar") {
      return route.fulfill(
        api({
          labels: ["极限", "连续", "导数", "微分", "应用题"],
          userData: [86, 79, 72, 68, 61],
          avgData: [70, 66, 63, 58, 52],
        }),
      );
    }
    if (p === "/api/leaderboard/global") {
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
    }
    if (p === "/api/enrollments") {
      return route.fulfill(
        api([
          { id: 101, title: "高等数学基础", progress: 74 },
          { id: 102, title: "机器学习导论", progress: 58 },
        ]),
      );
    }

    return route.fulfill(api({}));
  });
}

async function main() {
  const browser = await chromium.launch({ headless: true });
  const context = await browser.newContext({
    viewport: { width: 1600, height: 1200 },
    serviceWorkers: "block",
  });
  await installMocks(context);
  const page = await context.newPage();

  page.on("console", (msg) => console.log("[console]", msg.type(), msg.text()));
  page.on("pageerror", (err) => console.log("[pageerror]", err.message));

  await page.goto(`${origin}/login`, { waitUntil: "domcontentloaded" });
  await page.evaluate(() => {
    sessionStorage.clear();
    localStorage.clear();
    const now = Date.now();
    sessionStorage.setItem("learning_token", "mock-token");
    sessionStorage.setItem("learning_refresh_token", "mock-refresh");
    sessionStorage.setItem("learning_token_expire_at", String(now + 86400000));
    sessionStorage.setItem(
      "learning_refresh_expire_at",
      String(now + 604800000),
    );
    sessionStorage.setItem(
      "learning_profile",
      JSON.stringify({
        id: 7,
        username: "2024001",
        nickname: "林沐",
        role: "STUDENT",
      }),
    );
  });

  await page.goto(`${origin}/analytics`, { waitUntil: "domcontentloaded" });
  await page.waitForTimeout(3000);

  const debugInfo = await page.evaluate(() => ({
    href: location.href,
    hasAnalyticsPage: Boolean(document.querySelector(".analytics-page")),
    hasAnalyticsLayout: Boolean(document.querySelector(".analytics-layout")),
    appText: document.body.innerText.slice(0, 500),
  }));

  console.log(JSON.stringify(debugInfo, null, 2));
  await browser.close();
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
