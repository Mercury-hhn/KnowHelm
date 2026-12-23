import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

const account = { id: 9459, username: "synthetic-chart", role: "STUDENT" };
const distributionNames = ["In progress", "Completed", "Not started"];
const data = {
  weeklyStudyHours: [0, 1, 2, 1, 3, 2, 4].map((hours, index) => ({
    date: `2026-11-0${index + 1}`,
    hours,
  })),
  courseCompletion: distributionNames.map((name, index) => ({
    name,
    value: index === 0 ? 2 : 1,
  })),
  timezone: "Asia/Shanghai",
};

async function setup(page, theme, chartData = data) {
  await seedSession(page, account);
  await page.addInitScript((currentTheme) => {
    localStorage.setItem("app-theme", currentTheme);
    localStorage.setItem("locale", "en-US");
    window.__chartDraws = [];
    window.__chartArcs = [];
    window.__chartPhase = "initial";
    window.__chartWindowResizes = 0;
    window.addEventListener("resize", () => window.__chartWindowResizes++);
    const context = window.CanvasRenderingContext2D.prototype;
    const clearRect = context.clearRect;
    context.clearRect = function (...args) {
      this.canvas.__chartFrame = (this.canvas.__chartFrame || 0) + 1;
      return clearRect.apply(this, args);
    };
    const arc = context.arc;
    context.arc = function (x, y, radius, ...rest) {
      const chart = this.canvas.closest(".progress-chart .chart");
      if (chart && window.__chartArcs.length < 20000) {
        const matrix = this.getTransform();
        const scale = this.canvas.width / this.canvas.clientWidth;
        window.__chartArcs.push({
          chart: chart.getAttribute("aria-label"),
          frame: this.canvas.__chartFrame || 0,
          x: (matrix.a * x + matrix.c * y + matrix.e) / scale,
          y: (matrix.b * x + matrix.d * y + matrix.f) / scale,
          radius: (radius * Math.hypot(matrix.a, matrix.b)) / scale,
        });
      }
      return arc.call(this, x, y, radius, ...rest);
    };
    for (const method of ["fillText", "strokeText"]) {
      const original = context[method];
      context[method] = function (text, x, y, ...rest) {
        const chart = this.canvas.closest(".progress-chart .chart");
        if (chart && window.__chartDraws.length < 20000) {
          const match = this.font.match(/([\d.]+)px/);
          const metrics = this.measureText(String(text));
          const matrix = this.getTransform();
          const scale = this.canvas.width / this.canvas.clientWidth;
          const points = [
            [
              x - metrics.actualBoundingBoxLeft,
              y - metrics.actualBoundingBoxAscent,
            ],
            [
              x + metrics.actualBoundingBoxRight,
              y + metrics.actualBoundingBoxDescent,
            ],
          ].map(([left, top]) => ({
            x: (matrix.a * left + matrix.c * top + matrix.e) / scale,
            y: (matrix.b * left + matrix.d * top + matrix.f) / scale,
          }));
          window.__chartDraws.push({
            phase: window.__chartPhase,
            method,
            text: String(text),
            font: this.font,
            color: String(
              method === "strokeText" ? this.strokeStyle : this.fillStyle,
            ),
            size: match ? Number(match[1]) : null,
            x,
            y,
            frame: this.canvas.__chartFrame || 0,
            bounds: {
              left: Math.min(...points.map((point) => point.x)),
              right: Math.max(...points.map((point) => point.x)),
              top: Math.min(...points.map((point) => point.y)),
              bottom: Math.max(...points.map((point) => point.y)),
            },
            rootFont: parseFloat(
              window.getComputedStyle(document.documentElement).fontSize,
            ),
            chart: chart.getAttribute("aria-label"),
          });
        }
        return original.call(this, text, x, y, ...rest);
      };
    }
  }, theme);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const requests = [];
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    requests.push({ method: request.method(), path });
    if (request.method() !== "GET") {
      await route.abort();
      throw Error(`Unexpected chart write: ${request.method()} ${path}`);
    }
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, account);
    if (path === "/api/dashboard/chart-data")
      return fulfillApi(route, chartData);
    if (path === "/api/dashboard/stats")
      return fulfillApi(route, {
        studyHours: 0,
        pendingAssignments: 0,
        courseProgress: null,
        ranking: null,
      });
    return fulfillApi(route, []);
  });
  return requests;
}

async function checkDrawnLayout(page, chart, names, info, label) {
  await page.evaluate(
    () =>
      new Promise((resolve) =>
        requestAnimationFrame(() => requestAnimationFrame(resolve)),
      ),
  );
  const layout = await chart.evaluate((element, names) => {
    const aria = element.getAttribute("aria-label");
    const all = window.__chartDraws.filter((row) => row.chart === aria);
    const lastFrame = Math.max(...all.map((row) => row.frame));
    const rows = all.filter(
      (row) =>
        row.frame === lastFrame &&
        row.size === 24 &&
        (!names || names.includes(row.text)),
    );
    const arcs = window.__chartArcs.filter(
      (row) => row.chart === aria && row.frame === lastFrame && row.radius > 20,
    );
    const ring = arcs.sort((a, b) => b.radius - a.radius)[0];
    const probe = document.createElement("canvas");
    probe.width = probe.height = 1;
    const context = probe.getContext("2d", { willReadFrequently: true });
    const rgba = (color) => {
      context.clearRect(0, 0, 1, 1);
      context.fillStyle = color;
      context.fillRect(0, 0, 1, 1);
      return [...context.getImageData(0, 0, 1, 1).data];
    };
    const backgrounds = [];
    for (let parent = element; parent; parent = parent.parentElement) {
      const color = rgba(window.getComputedStyle(parent).backgroundColor);
      backgrounds.push(color);
      if (color[3] === 255) break;
    }
    const blend = (front, back) =>
      front
        .slice(0, 3)
        .map(
          (channel, index) =>
            (channel * front[3]) / 255 + back[index] * (1 - front[3] / 255),
        );
    const background = backgrounds
      .reverse()
      .reduce((back, front) => blend(front, back), [255, 255, 255]);
    const luminance = (rgb) =>
      rgb
        .map((value) => {
          const normalized = value / 255;
          return normalized <= 0.04045
            ? normalized / 12.92
            : ((normalized + 0.055) / 1.055) ** 2.4;
        })
        .reduce(
          (result, value, index) =>
            result + value * [0.2126, 0.7152, 0.0722][index],
          0,
        );
    const colors = [
      ...new Set(
        all.filter((row) => row.rootFont === 32).map((row) => row.color),
      ),
    ].map((color) => {
      const foreground = blend(rgba(color), background);
      const levels = [luminance(foreground), luminance(background)].sort(
        (a, b) => b - a,
      );
      return {
        color,
        foreground,
        background,
        ratio: (levels[0] + 0.05) / (levels[1] + 0.05),
      };
    });
    return {
      rows,
      ring,
      colors,
      width: element.clientWidth,
      height: element.clientHeight,
    };
  }, names);
  writeFileSync(
    info.outputPath(`${label}-drawn-layout.json`),
    JSON.stringify(layout, null, 2),
  );
  expect(layout.rows.length).toBeGreaterThan(0);
  for (const color of layout.colors)
    expect
      .soft(color.ratio, `actual drawn ${color.color} contrast`)
      .toBeGreaterThanOrEqual(4.5);
  for (const row of layout.rows) {
    expect.soft(row.bounds.left, `${row.text} left`).toBeGreaterThanOrEqual(-1);
    expect
      .soft(row.bounds.right, `${row.text} right`)
      .toBeLessThanOrEqual(layout.width + 1);
    expect.soft(row.bounds.top, `${row.text} top`).toBeGreaterThanOrEqual(-1);
    expect
      .soft(row.bounds.bottom, `${row.text} bottom`)
      .toBeLessThanOrEqual(layout.height + 1);
    if (names) {
      expect(layout.ring).toBeTruthy();
      const { x, y, radius } = layout.ring;
      expect
        .soft(
          row.bounds.right < x - radius ||
            row.bounds.left > x + radius ||
            row.bounds.bottom < y - radius ||
            row.bounds.top > y + radius,
          `${row.text} does not cover the ring`,
        )
        .toBe(true);
    }
  }
}

async function drawn(page, phase, text, size) {
  await expect
    .poll(() =>
      page.evaluate(
        ({ phase, text, size }) =>
          window.__chartDraws.some(
            (row) =>
              row.phase === phase && row.text === text && row.size === size,
          ),
        { phase, text, size },
      ),
    )
    .toBe(true);
}

async function phase(page, name) {
  await page.evaluate((name) => (window.__chartPhase = name), name);
}

async function lockSize(chart) {
  await chart.evaluate((element) => {
    const container = element.parentElement;
    const box = container.getBoundingClientRect();
    container.style.width = `${box.width}px`;
    container.style.height = `${box.height}px`;
    container.style.minHeight = `${box.height}px`;
    for (const sibling of container.querySelectorAll(".chart"))
      sibling.style.height = `${element.getBoundingClientRect().height}px`;
  });
}

async function unlockSize(page) {
  await page.locator(".chart-container").evaluate((element) => {
    element.style.width = "";
    element.style.height = "";
    element.style.minHeight = "";
    for (const chart of element.querySelectorAll(".chart"))
      chart.style.height = "";
  });
}

async function enlargeLoadedCanvas(page, chart, label, sentinel, cssRule) {
  await lockSize(chart);
  // Let the explicit size lock settle before measuring the font-only mutation.
  await page.evaluate(
    () =>
      new Promise((resolve) =>
        requestAnimationFrame(() => requestAnimationFrame(resolve)),
      ),
  );
  const before = await chart.evaluate((element) => {
    window.__chartCanvas = element.querySelector("canvas");
    window.__chartWindowResizes = 0;
    const box = element.parentElement.getBoundingClientRect();
    return {
      width: box.width,
      height: box.height,
      rootStyle: document.documentElement.getAttribute("style"),
    };
  });
  await phase(page, `${label}-enlarged`);
  await page.evaluate((useRule) => {
    if (useRule) {
      const style = document.createElement("style");
      style.id = "synthetic-chart-font-scale";
      style.textContent = "html { font-size: 200% !important; }";
      document.head.append(style);
    } else {
      document.documentElement.style.fontSize = "200%";
    }
  }, cssRule);
  await drawn(page, `${label}-enlarged`, sentinel, 24);
  const after = await chart.evaluate((element) => {
    const box = element.parentElement.getBoundingClientRect();
    return {
      width: box.width,
      height: box.height,
      rootStyle: document.documentElement.getAttribute("style"),
      sameCanvas: element.querySelector("canvas") === window.__chartCanvas,
      windowResizes: window.__chartWindowResizes,
    };
  });
  expect(after.width).toBeCloseTo(before.width, 1);
  expect(after.height).toBeCloseTo(before.height, 1);
  expect(after.sameCanvas).toBe(true);
  expect(after.windowResizes).toBe(0);
  if (cssRule) expect(after.rootStyle).toBe(before.rootStyle);
  await unlockSize(page);
  return { before, after, method: cssRule ? "stylesheet" : "root-style" };
}

async function hoverPieLabel(page, chart, phaseName, size) {
  await phase(page, phaseName);
  await chart.scrollIntoViewIfNeeded();
  const box = await chart.boundingBox();
  // Exercise actual pointer interaction without relying on ECharts internals.
  for (const y of [0.4, 0.5, 0.25, 0.65])
    for (const x of [0.75, 0.6, 0.35, 0.5, 0.2]) {
      await page.mouse.move(box.x + box.width * x, box.y + box.height * y);
      await page.waitForTimeout(25);
      const found = await page.evaluate(
        ({ phaseName, size, names }) => {
          const rows = window.__chartDraws.filter(
            (row) =>
              row.phase === phaseName &&
              row.size === size &&
              /bold/.test(row.font),
          );
          const lastFrame = Math.max(...rows.map((row) => row.frame));
          const text = rows
            .filter((row) => row.frame === lastFrame)
            .map((row) => row.text)
            .join("")
            .replace(/\s/g, "");
          return names.some((name) => name.replace(/\s/g, "") === text);
        },
        { phaseName, size, names: distributionNames },
      );
      if (found) return;
    }
  throw Error(`No actual ${size}px emphasized pie label was drawn`);
}

async function checkEmphasizedLabel(chart, size, info, label) {
  const layout = await chart.evaluate((element, size) => {
    const aria = element.getAttribute("aria-label");
    const all = window.__chartDraws.filter((row) => row.chart === aria);
    const frame = Math.max(...all.map((row) => row.frame));
    const tooltip = element.querySelector('div[style*="z-index: 9999999"]');
    const chartBox = element.getBoundingClientRect();
    const tooltipBox = tooltip?.getBoundingClientRect();
    const ring = window.__chartArcs
      .filter(
        (row) => row.chart === aria && row.frame === frame && row.radius > 20,
      )
      .sort((a, b) => b.radius - a.radius)[0];
    return {
      width: element.clientWidth,
      height: element.clientHeight,
      ring,
      tooltip:
        tooltipBox && tooltipBox.width
          ? {
              left: tooltipBox.left - chartBox.left,
              right: tooltipBox.right - chartBox.left,
              top: tooltipBox.top - chartBox.top,
              bottom: tooltipBox.bottom - chartBox.top,
              text: tooltip.textContent,
            }
          : null,
      rows: all.filter(
        (row) =>
          row.frame === frame && row.size === size && /bold/.test(row.font),
      ),
    };
  }, size);
  writeFileSync(
    info.outputPath(`${label}-emphasis-layout.json`),
    JSON.stringify(layout, null, 2),
  );
  await chart.screenshot({ path: info.outputPath(`${label}-emphasis.png`) });
  await chart.page().screenshot({
    path: info.outputPath(`${label}-emphasis-viewport.png`),
  });
  expect(layout.rows.length).toBeGreaterThan(0);
  expect(layout.ring).toBeTruthy();
  // The old pointer sweep can emphasize a sector through its legend. That
  // interaction need not open a tooltip; actual touch and the 390px sweep do.
  if (label === "touch" || info.title.includes("390"))
    expect(layout.tooltip).toBeTruthy();
  if (layout.tooltip) {
    expect
      .soft(layout.tooltip.left, `${label}: tooltip left`)
      .toBeGreaterThanOrEqual(-1);
    expect
      .soft(layout.tooltip.right, `${label}: tooltip right`)
      .toBeLessThanOrEqual(layout.width + 1);
    expect
      .soft(layout.tooltip.top, `${label}: tooltip top`)
      .toBeGreaterThanOrEqual(-1);
    expect
      .soft(layout.tooltip.bottom, `${label}: tooltip bottom`)
      .toBeLessThanOrEqual(layout.height + 1);
  }
  for (const row of layout.rows) {
    expect
      .soft(row.bounds.left, `${label}: ${row.text} left`)
      .toBeGreaterThanOrEqual(-1);
    expect
      .soft(row.bounds.right, `${label}: ${row.text} right`)
      .toBeLessThanOrEqual(layout.width + 1);
    expect
      .soft(row.bounds.top, `${label}: ${row.text} top`)
      .toBeGreaterThanOrEqual(-1);
    expect
      .soft(row.bounds.bottom, `${label}: ${row.text} bottom`)
      .toBeLessThanOrEqual(layout.height + 1);
    for (const x of [row.bounds.left, row.bounds.right])
      for (const y of [row.bounds.top, row.bounds.bottom])
        expect
          .soft(
            Math.hypot(x - layout.ring.x, y - layout.ring.y),
            `${label}: ${row.text} stays inside the ring hole`,
          )
          .toBeLessThanOrEqual((layout.ring.radius * 5) / 7 + 1);
  }
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`canvas fonts loaded before text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const browserIssues = [];
      page.on("pageerror", (error) =>
        browserIssues.push({ kind: "pageerror", text: error.message }),
      );
      page.on("console", (message) => {
        if (["warning", "error"].includes(message.type()))
          browserIssues.push({
            kind: message.type(),
            text: message.text(),
            url: message.location().url,
          });
      });
      const requests = await setup(page, theme);
      const geometry = {};
      try {
        await page.goto("/");
        const root = page.locator(".progress-chart");
        const trend = root.locator(".chart").nth(0);
        const pie = root.locator(".chart").nth(1);
        const tabs = root.locator(".chart-tabs button");
        await drawn(page, "initial", "Hours", 12);
        await expect(trend).toHaveAttribute(
          "aria-label",
          data.weeklyStudyHours
            .map((item) => `${item.date}: ${item.hours}h`)
            .join("; "),
        );
        geometry.trend = await enlargeLoadedCanvas(
          page,
          trend,
          "trend",
          "Hours",
          theme === "dark",
        );
        await drawn(page, "trend-enlarged", "11/1", 24);
        await drawn(page, "trend-enlarged", "0", 24);
        await checkDrawnLayout(page, trend, null, info, "trend");
        await root.screenshot({ path: info.outputPath("trend-text200.png") });

        await phase(page, "trend-reset");
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "";
          document.getElementById("synthetic-chart-font-scale")?.remove();
        });
        await drawn(page, "trend-reset", "Hours", 12);
        await phase(page, "pie-initial");
        await tabs.nth(1).click();
        await expect(tabs.nth(1)).toHaveAttribute("aria-pressed", "true");
        await expect(trend).toBeHidden();
        for (const name of distributionNames)
          await drawn(page, "pie-initial", name, 12);
        await hoverPieLabel(page, pie, "pie-emphasis-before", 14);
        await checkEmphasizedLabel(pie, 14, info, "normal");
        await page.mouse.move(0, 0);
        geometry.pie = await enlargeLoadedCanvas(
          page,
          pie,
          "pie",
          distributionNames[0],
          theme === "dark",
        );
        for (const name of distributionNames)
          await drawn(page, "pie-enlarged", name, 24);
        await hoverPieLabel(page, pie, "pie-emphasis-enlarged", 28);
        await checkEmphasizedLabel(pie, 28, info, "text200");
        await page.mouse.move(0, 0);
        await checkDrawnLayout(page, pie, distributionNames, info, "pie");
        await root.screenshot({ path: info.outputPath("pie-text200.png") });

        await tabs.first().focus();
        await page.keyboard.press("Enter");
        await expect(tabs.first()).toHaveAttribute("aria-pressed", "true");
        await expect(trend).toBeVisible();
        await expect(pie).toBeHidden();
        await expect(root.locator(".chart-empty")).toHaveCount(0);
        expect(
          requests.filter(
            (request) => request.path === "/api/dashboard/chart-data",
          ),
        ).toHaveLength(1);
        expect(requests.every((request) => request.method === "GET")).toBe(
          true,
        );
        // The fixture intentionally blocks the shell's WebSocket transport.
        // Keep those diagnostics, but reject observer/ECharts/application errors.
        expect(
          browserIssues.filter(
            (issue) =>
              issue.kind === "pageerror" ||
              (!/WebSocket|sockjs|STOMP/i.test(issue.text) &&
                issue.text !==
                  "Service Worker registration blocked by Playwright" &&
                !/\/ws\//.test(issue.url || "")),
          ),
        ).toEqual([]);
      } finally {
        writeFileSync(
          info.outputPath("browser-console.json"),
          JSON.stringify(browserIssues, null, 2),
        );
        writeFileSync(
          info.outputPath("canvas-draws.json"),
          JSON.stringify(
            await page.evaluate(() => window.__chartDraws),
            null,
            2,
          ),
        );
        writeFileSync(
          info.outputPath("geometry.json"),
          JSON.stringify(geometry, null, 2),
        );
        writeFileSync(
          info.outputPath("canvas-arcs.json"),
          JSON.stringify(
            await page.evaluate(() => window.__chartArcs),
            null,
            2,
          ),
        );
        writeFileSync(
          info.outputPath("requests.json"),
          JSON.stringify(requests, null, 2),
        );
      }
    });

test.describe("touch tooltip", () => {
  test.use({ hasTouch: true, viewport: { width: 390, height: 844 } });

  for (const theme of ["light", "dark"])
    test(`trend and distribution readable ${theme}`, async ({ page }, info) => {
      const requests = await setup(page, theme);
      const errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      const touchEvents = [];
      await page.exposeFunction("recordChartTouch", (event) =>
        touchEvents.push(event),
      );
      await page.addInitScript(() => {
        document.addEventListener("touchstart", (event) => {
          if (event.target.closest(".progress-chart"))
            window.recordChartTouch({
              type: event.type,
              trusted: event.isTrusted,
              points: event.touches.length,
            });
        });
      });
      const chartResponse = page.waitForResponse(
        (response) =>
          new URL(response.url()).pathname === "/api/dashboard/chart-data",
      );
      await page.goto("/");
      const receivedChart = await chartResponse;
      const mockResponse = {
        status: receivedChart.status(),
        payload: await receivedChart.json(),
      };
      expect(mockResponse.status).toBe(200);
      expect(mockResponse.payload.data).toEqual(data);
      const root = page.locator(".progress-chart");
      const trend = root.locator(".chart").nth(0);
      const pie = root.locator(".chart").nth(1);
      const observations = [];
      try {
        await drawn(page, "initial", "Hours", 12);
        await trend.scrollIntoViewIfNeeded();
        const box = await trend.boundingBox();
        await page.touchscreen.tap(
          box.x + box.width * 0.65,
          box.y + box.height * 0.5,
        );
        const trendTip = trend.locator('div[style*="z-index: 9999999"]');
        await expect(trendTip).toBeVisible();
        await expect(trendTip).toContainText("Study time:");
        await expect(trendTip).toContainText(/11\/[1-7]/);
        const trendObservation = await readTouchTooltip(trendTip, "trend");
        const day = Number(trendObservation.text.match(/11\/([1-7])/)[1]);
        expect(trendObservation.text).toContain(
          `Study time: ${data.weeklyStudyHours[day - 1].hours}h`,
        );
        observations.push(trendObservation);
        await page.screenshot({ path: info.outputPath("trend-touch.png") });

        await root.locator(".chart-tabs button").nth(1).tap();
        await drawn(page, "initial", "In progress", 12);
        await pie.scrollIntoViewIfNeeded();
        const ring = await pie.evaluate((element) => {
          const aria = element.getAttribute("aria-label");
          return window.__chartArcs
            .filter((row) => row.chart === aria && row.radius > 20)
            .sort((a, b) => b.radius - a.radius)[0];
        });
        expect(ring).toBeTruthy();
        const pieBox = await pie.boundingBox();
        await page.touchscreen.tap(
          pieBox.x + ring.x + ring.radius * 0.85,
          pieBox.y + ring.y,
        );
        const pieTip = pie.locator('div[style*="z-index: 9999999"]');
        await expect(pieTip).toBeVisible();
        await expect(pieTip).toContainText("Course completion");
        await expect(pieTip).toContainText("In progress: 2 (50%)");
        observations.push(await readTouchTooltip(pieTip, "pie"));
        await checkEmphasizedLabel(pie, 14, info, "touch");
        await page.screenshot({ path: info.outputPath("pie-touch.png") });

        for (const observation of observations) {
          expect(observation.left).toBeGreaterThanOrEqual(0);
          expect(observation.right).toBeLessThanOrEqual(390);
          expect(observation.top).toBeGreaterThanOrEqual(0);
          expect(observation.bottom).toBeLessThanOrEqual(844);
          expect(observation.minimumFont).toBeGreaterThanOrEqual(14);
          expect(observation.minimumContrast).toBeGreaterThanOrEqual(4.5);
          expect(observation.clippedText).toEqual([]);
        }
        expect(touchEvents.length).toBeGreaterThanOrEqual(3);
        expect(
          touchEvents.every((event) => event.trusted && event.points === 1),
        ).toBe(true);
        expect(errors).toEqual([]);
        expect(requests.every((request) => request.method === "GET")).toBe(
          true,
        );
        expect(
          requests.filter(
            (request) => request.path === "/api/dashboard/chart-data",
          ),
        ).toHaveLength(1);
      } finally {
        writeFileSync(
          info.outputPath("touch-tooltips.json"),
          JSON.stringify(
            {
              theme,
              observations,
              touchEvents,
              errors,
              requests,
              fixture: data,
              mockResponse,
              scope:
                "mock Chromium touch simulation; not physical device evidence",
            },
            null,
            2,
          ),
        );
      }
    });
});

async function readTouchTooltip(tooltip, chart) {
  return tooltip.evaluate((element, chart) => {
    const box = element.getBoundingClientRect();
    const canvas = document.createElement("canvas");
    canvas.width = canvas.height = 1;
    const context = canvas.getContext("2d", { willReadFrequently: true });
    const rgba = (color) => {
      context.clearRect(0, 0, 1, 1);
      context.fillStyle = color;
      context.fillRect(0, 0, 1, 1);
      return [...context.getImageData(0, 0, 1, 1).data];
    };
    const blend = (front, back) =>
      front
        .slice(0, 3)
        .map(
          (value, index) =>
            (value * front[3]) / 255 + back[index] * (1 - front[3] / 255),
        );
    const luminance = (rgb) =>
      rgb
        .map((value) => {
          const normalized = value / 255;
          return normalized <= 0.04045
            ? normalized / 12.92
            : ((normalized + 0.055) / 1.055) ** 2.4;
        })
        .reduce(
          (sum, value, index) => sum + value * [0.2126, 0.7152, 0.0722][index],
          0,
        );
    const walker = document.createTreeWalker(
      element,
      window.NodeFilter.SHOW_TEXT,
    );
    const texts = [];
    while (walker.nextNode()) {
      const node = walker.currentNode;
      if (!node.textContent.trim()) continue;
      const parent = node.parentElement;
      const style = window.getComputedStyle(parent);
      const backgrounds = [];
      for (let ancestor = parent; ancestor; ancestor = ancestor.parentElement) {
        const color = rgba(window.getComputedStyle(ancestor).backgroundColor);
        backgrounds.push(color);
        if (color[3] === 255) break;
      }
      const background = backgrounds
        .reverse()
        .reduce((back, front) => blend(front, back), [255, 255, 255]);
      const foreground = blend(rgba(style.color), background);
      const levels = [luminance(foreground), luminance(background)].sort(
        (a, b) => b - a,
      );
      const range = document.createRange();
      range.selectNodeContents(node);
      const bounds = [...range.getClientRects()].map((rect) => ({
        left: rect.left,
        right: rect.right,
        top: rect.top,
        bottom: rect.bottom,
      }));
      texts.push({
        text: node.textContent.trim(),
        font: parseFloat(style.fontSize),
        color: style.color,
        background,
        contrast: (levels[0] + 0.05) / (levels[1] + 0.05),
        bounds,
      });
    }
    return {
      chart,
      text: element.textContent,
      left: box.left,
      right: box.right,
      top: box.top,
      bottom: box.bottom,
      minimumFont: Math.min(...texts.map((text) => text.font)),
      minimumContrast: Math.min(...texts.map((text) => text.contrast)),
      texts,
      clippedText: texts.filter((text) =>
        text.bounds.some(
          (rect) =>
            rect.left < box.left ||
            rect.right > box.right ||
            rect.top < box.top ||
            rect.bottom > box.bottom,
        ),
      ),
    };
  }, chart);
}

for (const mode of ["empty", "zero", "unavailable"])
  test(`chart data contract ${mode}`, async ({ page }, info) => {
    await page.setViewportSize({ width: 390, height: 1000 });
    const response =
      mode === "unavailable"
        ? null
        : {
            weeklyStudyHours:
              mode === "zero" ? [{ date: "2026-11-07", hours: 0 }] : [],
            courseCompletion:
              mode === "zero" ? [{ name: "Completed", value: 0 }] : [],
            timezone: null,
          };
    const requests = await setup(page, "dark", response);
    await page.goto("/");
    await page.evaluate(
      () => (document.documentElement.style.fontSize = "200%"),
    );
    const root = page.locator(".progress-chart");
    if (mode === "unavailable") {
      await expect(root).toHaveCount(0);
      await expect(page.locator(".block-error")).toBeVisible();
    } else {
      await expect(root).toBeVisible();
      if (mode === "zero") {
        await expect(root.locator(".chart").first()).toBeVisible();
        await expect(root.locator(".chart").first()).toHaveAttribute(
          "aria-label",
          "2026-11-07: 0h",
        );
        await drawn(page, "initial", "Hours", 24);
      } else {
        await expect(root.locator(".chart-empty")).toBeVisible();
        await expect(root.locator("canvas")).toHaveCount(0);
      }
      await root.locator(".chart-tabs button").nth(1).click();
      await expect(root.locator(".chart-empty")).toBeVisible();
      await expect(root.locator(".chart-container")).toBeHidden();
      await root.locator(".chart-tabs button").first().click();
      await expect(root.locator(".chart-empty")).toHaveCount(
        mode === "empty" ? 1 : 0,
      );
    }
    expect(requests.every((request) => request.method === "GET")).toBe(true);
    await page.screenshot({
      path: info.outputPath(`${mode}-text200.png`),
      fullPage: true,
    });
    writeFileSync(
      info.outputPath("requests.json"),
      JSON.stringify(requests, null, 2),
    );
  });
