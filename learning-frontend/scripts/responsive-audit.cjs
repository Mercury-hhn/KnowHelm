const fs = require("node:fs");
const path = require("node:path");
const { chromium } = require("@playwright/test");
const {
  ROLE_ACCOUNTS,
  VIEWPORTS,
  getAuditPagesByRole,
  ROUTE_AUDIT_EXCLUSIONS,
  toSafeAuditArtifactName,
} = require("./route-audit-matrix.cjs");

const APP_BASE = process.env.AUDIT_APP_BASE || "http://localhost:5173";
const API_BASE = process.env.AUDIT_API_BASE || "http://localhost:8080/api";
const viewportFilter = new Set(
  (process.env.AUDIT_VIEWPORTS || "")
    .split(",")
    .map((name) => name.trim())
    .filter(Boolean),
);
const AUDIT_VIEWPORTS = [
  ...VIEWPORTS,
  { name: "mobile-200-text", width: 390, height: 844, textScale: 2 },
].filter(
  (viewport) => !viewportFilter.size || viewportFilter.has(viewport.name),
);
if (AUDIT_VIEWPORTS.length === 0) {
  throw new Error(
    `AUDIT_VIEWPORTS did not match any audit viewport: ${Array.from(
      viewportFilter,
    ).join(",")}`,
  );
}
const routeLimit = Number(process.env.AUDIT_ROUTE_LIMIT || 0);
const captureAll = process.env.AUDIT_CAPTURE_ALL === "1";
const roleFilter = new Set(
  (process.env.AUDIT_ROLES || "")
    .split(",")
    .map((role) => role.trim())
    .filter(Boolean),
);
const pagesByRole = getAuditPagesByRole("responsive");
const ROLES = Object.entries(pagesByRole)
  .filter(([name]) => roleFilter.size === 0 || roleFilter.has(name))
  .map(([name, routes]) => ({
    name,
    ...(ROLE_ACCOUNTS[name] || {}),
    routes: routeLimit > 0 ? routes.slice(0, routeLimit) : routes,
  }))
  .filter((role) => role.routes.length);

const outDir = path.resolve(
  __dirname,
  "..",
  "ui-audit",
  `responsive-${new Date().toISOString().replace(/[:.]/g, "-")}`,
);
fs.mkdirSync(outDir, { recursive: true });
const screenshotDir = captureAll ? path.join(outDir, "screenshots") : outDir;
if (captureAll) {
  fs.mkdirSync(screenshotDir, { recursive: true });
}

const postJson = async (url, body, headers = {}) => {
  const response = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...headers },
    body: JSON.stringify(body),
  });
  const json = await response.json().catch(() => null);
  if (!response.ok || json?.code !== 0) {
    throw new Error(
      `${url} failed: HTTP ${response.status} ${JSON.stringify(json)}`,
    );
  }
  return json.data;
};

const getJson = async (url, headers = {}) => {
  const response = await fetch(url, { headers });
  const json = await response.json().catch(() => null);
  if (!response.ok || json?.code !== 0) {
    throw new Error(
      `${url} failed: HTTP ${response.status} ${JSON.stringify(json)}`,
    );
  }
  return json.data;
};

const assertAuditRuntime = async () => {
  const healthBase = API_BASE.replace(/\/api\/?$/, "");
  const probes = [
    { name: "frontend", url: `${APP_BASE}/login` },
    { name: "backend", url: `${healthBase}/actuator/health` },
  ];
  for (const probe of probes) {
    let response;
    try {
      response = await fetch(probe.url, {
        signal: globalThis.AbortSignal.timeout(5000),
      });
    } catch (error) {
      throw new Error(
        `${probe.name} audit runtime unavailable at ${probe.url}: ${error.message}`,
      );
    }
    if (!response.ok) {
      throw new Error(
        `${probe.name} audit runtime returned HTTP ${response.status} at ${probe.url}`,
      );
    }
  }
  const auditStudent = ROLE_ACCOUNTS.student;
  const proxySession = await postJson(`${APP_BASE}/api/auth/password/login`, {
    account: auditStudent.account,
    password: auditStudent.password,
  }).catch((error) => {
    throw new Error(`frontend API proxy login failed: ${error.message}`);
  });
  await getJson(`${APP_BASE}/api/enrollments`, {
    Authorization: `Bearer ${proxySession.accessToken}`,
  }).catch((error) => {
    throw new Error(`frontend API proxy data probe failed: ${error.message}`);
  });
};

const login = async (role) => {
  if (role.synthetic) {
    const now = Date.now();
    return {
      accessToken: `audit-${role.name}-token`,
      refreshToken: `audit-${role.name}-refresh`,
      expiresAt: now + 60 * 60 * 1000,
      refreshExpiresAt: now + 24 * 60 * 60 * 1000,
      profile: role.profile,
    };
  }
  if (!role.account) {
    return null;
  }
  const session = await postJson(`${API_BASE}/auth/password/login`, {
    account: role.account,
    password: role.password,
  }).catch((error) => {
    throw new Error(
      `login failed for ${role.name}/${role.account}: ${error.message}`,
    );
  });
  const profile = await getJson(`${API_BASE}/auth/profile`, {
    Authorization: `Bearer ${session.accessToken}`,
  });
  return { ...session, profile };
};

const injectSession = async (context, session) => {
  if (!session) {
    return;
  }
  await context.addInitScript((payload) => {
    const write = (storage) => {
      storage.setItem("learning_token", payload.accessToken);
      storage.setItem("learning_refresh_token", payload.refreshToken);
      storage.setItem(
        "learning_token_expire_at",
        String(payload.expiresAt || 0),
      );
      storage.setItem(
        "learning_refresh_expire_at",
        String(payload.refreshExpiresAt || 0),
      );
      storage.setItem("learning_profile", JSON.stringify(payload.profile));
    };
    write(window.sessionStorage);
    write(window.localStorage);
  }, session);
};

const isSameOriginUrl = (url, base) => {
  try {
    return new URL(url).origin === new URL(base).origin;
  } catch {
    return false;
  }
};

const auditPage = async (page) => {
  return page.evaluate(() => {
    const doc = document.documentElement;
    const body = document.body;
    const viewportWidth = window.innerWidth;
    const viewportHeight = window.innerHeight;
    const scrollWidth = Math.max(doc.scrollWidth, body?.scrollWidth || 0);
    const pageText = document.body?.innerText || "";
    const allowedTextTokens = new Set([
      "admin.demo",
      "teacher.demo",
      "student.demo",
    ]);
    const leakedKeys = Array.from(
      new Set(
        pageText.match(
          /\b(?:admin|teach|common|layout|courseDetailPage|learningPathPage|assignmentsPage|analyticsPage|calendarPage|messagesPage|wrongQuestionsPage|quizAttempt)\.[A-Za-z0-9_.-]+/g,
        ) || [],
      ),
    ).filter((key) => !allowedTextTokens.has(key));
    const horizontalOffenders = Array.from(document.querySelectorAll("body *"))
      .map((el) => {
        const rect = el.getBoundingClientRect();
        return {
          tag: el.tagName.toLowerCase(),
          className: String(el.className || "").slice(0, 100),
          width: Math.round(rect.width),
          right: Math.round(rect.right),
          text: (el.textContent || "").trim().replace(/\s+/g, " ").slice(0, 80),
        };
      })
      .filter((item) => item.right > viewportWidth + 3 && item.width > 20)
      .slice(0, 8);
    const leftOverflowOffenders = Array.from(
      document.querySelectorAll("body *"),
    )
      .map((el) => {
        const rect = el.getBoundingClientRect();
        return {
          tag: el.tagName.toLowerCase(),
          className: String(el.className || "").slice(0, 100),
          left: Math.round(rect.left),
          width: Math.round(rect.width),
          text: (el.textContent || "").trim().replace(/\s+/g, " ").slice(0, 80),
        };
      })
      .filter((item) => item.left < -3 && item.width > 20)
      .slice(0, 8);
    const fixedOffenders = Array.from(document.querySelectorAll("body *"))
      .map((el) => {
        const rect = el.getBoundingClientRect();
        const style = window.getComputedStyle(el);
        return {
          tag: el.tagName.toLowerCase(),
          className: String(el.className || "").slice(0, 100),
          left: Math.round(rect.left),
          right: Math.round(rect.right),
          top: Math.round(rect.top),
          bottom: Math.round(rect.bottom),
          position: style.position,
        };
      })
      .filter(
        (item) =>
          item.position === "fixed" &&
          (item.left < -3 ||
            item.right > viewportWidth + 3 ||
            item.top < -3 ||
            item.bottom > viewportHeight + 3),
      )
      .slice(0, 8);
    const fixedDescendantOffenders = Array.from(
      document.querySelectorAll("body *"),
    )
      .map((el) => {
        const rect = el.getBoundingClientRect();
        const style = window.getComputedStyle(el);
        let fixedAncestor = el.parentElement;

        while (
          fixedAncestor &&
          window.getComputedStyle(fixedAncestor).position !== "fixed"
        ) {
          fixedAncestor = fixedAncestor.parentElement;
        }

        return {
          tag: el.tagName.toLowerCase(),
          className: String(el.className || "").slice(0, 100),
          left: Math.round(rect.left),
          right: Math.round(rect.right),
          top: Math.round(rect.top),
          bottom: Math.round(rect.bottom),
          visible:
            style.display !== "none" &&
            style.visibility !== "hidden" &&
            Number.parseFloat(style.opacity || "1") > 0.01 &&
            rect.width > 2 &&
            rect.height > 2,
          fixedAncestor,
        };
      })
      .filter(
        (item) =>
          item.fixedAncestor &&
          item.visible &&
          (item.left < -3 ||
            item.right > viewportWidth + 3 ||
            item.top < -3 ||
            item.bottom > viewportHeight + 3),
      )
      .map((item) => ({
        tag: item.tag,
        className: item.className,
        left: item.left,
        right: item.right,
        top: item.top,
        bottom: item.bottom,
      }))
      .slice(0, 8);
    const interactiveSelector = [
      "a[href]",
      "button",
      'input:not([type="hidden"])',
      "select",
      "textarea",
      '[role="button"]',
      '[role="link"]',
      '[role="tab"]',
      '[role="checkbox"]',
      '[role="radio"]',
      '[role="combobox"]',
      "[aria-haspopup]",
      '[tabindex]:not([tabindex="-1"])',
      '[contenteditable="true"]',
      "details > summary",
    ].join(",");
    const interactiveElements = Array.from(
      document.querySelectorAll(interactiveSelector),
    ).filter((el) => {
      const rect = el.getBoundingClientRect();
      const style = window.getComputedStyle(el);
      return (
        !el.hasAttribute("disabled") &&
        el.getAttribute("aria-hidden") !== "true" &&
        style.display !== "none" &&
        style.visibility !== "hidden" &&
        Number.parseFloat(style.opacity || "1") > 0.01 &&
        rect.width > 4 &&
        rect.height > 4 &&
        rect.right > 0 &&
        rect.left < viewportWidth &&
        rect.bottom > 0 &&
        rect.top < viewportHeight
      );
    });
    const occludedInteractiveOffenders = interactiveElements
      .map((el) => {
        const rect = el.getBoundingClientRect();
        const style = window.getComputedStyle(el);
        let fixedAncestor = el.parentElement;

        while (
          fixedAncestor &&
          window.getComputedStyle(fixedAncestor).position !== "fixed"
        ) {
          fixedAncestor = fixedAncestor.parentElement;
        }
        const insetX = Math.min(6, Math.max(1, rect.width / 4));
        const insetY = Math.min(6, Math.max(1, rect.height / 4));
        const points = [
          [rect.left + rect.width / 2, rect.top + rect.height / 2],
          [rect.left + insetX, rect.top + insetY],
          [rect.right - insetX, rect.top + insetY],
          [rect.left + insetX, rect.bottom - insetY],
          [rect.right - insetX, rect.bottom - insetY],
        ].filter(
          ([x, y]) =>
            x >= 0 && x <= viewportWidth && y >= 0 && y <= viewportHeight,
        );
        const blockersByPoint = points.map(([x, y]) => {
          const stack = document.elementsFromPoint(x, y);
          const relatedIndex = stack.findIndex(
            (candidate) =>
              candidate === el ||
              el.contains(candidate) ||
              candidate.contains(el),
          );
          if (relatedIndex <= 0) {
            return null;
          }
          return (
            stack.slice(0, relatedIndex).find((candidate) => {
              const candidateStyle = window.getComputedStyle(candidate);
              return (
                candidateStyle.pointerEvents !== "none" &&
                candidateStyle.visibility !== "hidden" &&
                Number.parseFloat(candidateStyle.opacity || "1") > 0.01
              );
            }) || null
          );
        });
        const blockers = blockersByPoint.filter(Boolean);
        const centerBlocked = Boolean(blockersByPoint[0]);
        const substantiallyBlocked = blockers.length >= 3;
        const blocker = blockers[0];
        return {
          tag: el.tagName.toLowerCase(),
          className: String(el.className || "").slice(0, 100),
          text: (el.textContent || "").trim().replace(/\s+/g, " ").slice(0, 80),
          blocker: blocker
            ? `${blocker.tagName.toLowerCase()}.${String(
                blocker.className || "?",
              ).slice(0, 80)}`
            : "",
          blockedByMobileNav: Boolean(blocker?.closest?.(".mobile-bottom-nav")),
          position: style.position,
          insideFixed: Boolean(fixedAncestor),
          blocked: centerBlocked || substantiallyBlocked,
        };
      })
      .filter((item) => item.blocked)
      .map((item) => ({
        tag: item.tag,
        className: item.className,
        text: item.text,
        blocker: item.blocker,
        blockedByMobileNav: item.blockedByMobileNav,
        position: item.position,
        insideFixed: item.insideFixed,
      }))
      .slice(0, 8);
    const controlTextOverflowOffenders = interactiveElements
      .map((el) => {
        const text = (el.textContent || "").trim().replace(/\s+/g, " ");
        const controlRect = el.getBoundingClientRect();
        const range = document.createRange();
        range.selectNodeContents(el);
        const textRect = range.getBoundingClientRect();
        const className = String(el.className || "");
        const intentionallyContained = [el, ...el.querySelectorAll("*")].some(
          (node) => {
            const nodeStyle = window.getComputedStyle(node);
            return (
              nodeStyle.textOverflow === "ellipsis" ||
              Number.parseInt(nodeStyle.webkitLineClamp || "0", 10) > 0 ||
              /(?:sr-only|visually-hidden)/i.test(String(node.className || ""))
            );
          },
        );
        const overflows =
          text &&
          textRect.width > 0 &&
          textRect.height > 0 &&
          (textRect.left < controlRect.left - 3 ||
            textRect.right > controlRect.right + 3 ||
            textRect.top < controlRect.top - 3 ||
            textRect.bottom > controlRect.bottom + 3);
        return {
          tag: el.tagName.toLowerCase(),
          className: className.slice(0, 100),
          text: text.slice(0, 80),
          overflows,
          intentionallyContained,
        };
      })
      .filter((item) => item.overflows && !item.intentionallyContained)
      .map((item) => ({
        tag: item.tag,
        className: item.className,
        text: item.text,
      }))
      .slice(0, 8);
    const brokenImages = Array.from(document.images)
      .filter(
        (image) => image.src && image.complete && image.naturalWidth === 0,
      )
      .map((image) => image.src.slice(0, 180))
      .slice(0, 8);
    const clippedTextOffenders = Array.from(document.querySelectorAll("body *"))
      .map((el) => {
        const rect = el.getBoundingClientRect();
        const style = window.getComputedStyle(el);
        const text = (el.textContent || "").trim().replace(/\s+/g, " ");
        const className = String(el.className || "");
        const clipsX = ["hidden", "clip"].includes(style.overflowX);
        const clipsY = ["hidden", "clip"].includes(style.overflowY);
        const hasUnexpectedClip =
          (clipsX && el.scrollWidth > el.clientWidth + 3) ||
          (clipsY && el.scrollHeight > el.clientHeight + 3);
        const intentionalTextClip =
          Number.parseInt(style.webkitLineClamp || "0", 10) > 0 ||
          style.textOverflow === "ellipsis" ||
          /(?:sr-only|visually-hidden)/i.test(className);
        return {
          tag: el.tagName.toLowerCase(),
          className: className.slice(0, 100),
          text: text.slice(0, 80),
          visible: rect.width > 0 && rect.height > 0,
          hasUnexpectedClip,
          intentionalTextClip,
        };
      })
      .filter(
        (item) =>
          item.visible &&
          item.text &&
          item.hasUnexpectedClip &&
          !item.intentionalTextClip,
      )
      .slice(0, 8);
    return {
      title: document.title,
      finalUrl: location.href,
      viewportWidth,
      viewportHeight,
      scrollWidth,
      rootFontSize:
        doc.ownerDocument.defaultView.getComputedStyle(doc).fontSize,
      hasHorizontalOverflow: scrollWidth > viewportWidth + 3,
      leakedKeys,
      horizontalOffenders,
      leftOverflowOffenders,
      fixedOffenders,
      fixedDescendantOffenders,
      occludedInteractiveOffenders,
      controlTextOverflowOffenders,
      brokenImages,
      clippedTextOffenders,
      emptyBody: !pageText.trim(),
    };
  });
};

(async () => {
  await assertAuditRuntime();
  const browser = await chromium.launch({ headless: true });
  const results = [];
  try {
    for (const role of ROLES) {
      const session = await login(role);
      for (const viewport of AUDIT_VIEWPORTS) {
        const context = await browser.newContext({
          viewport: { width: viewport.width, height: viewport.height },
          deviceScaleFactor: 1,
          isMobile: viewport.name.startsWith("mobile"),
        });
        await injectSession(context, session);
        const page = await context.newPage();
        const consoleErrors = [];
        const networkErrors = [];
        const verifiedPdfViewerHandoffs = new Set();
        const requestGenerations = new WeakMap();
        let activeRouteGeneration = 0;
        page.on("request", (request) => {
          requestGenerations.set(request, activeRouteGeneration);
        });
        page.on("console", (msg) => {
          if (msg.type() === "error") {
            consoleErrors.push(msg.text());
          }
        });
        page.on("pageerror", (err) => {
          consoleErrors.push(err.message);
        });
        page.on("response", (response) => {
          if (
            requestGenerations.get(response.request()) !== activeRouteGeneration
          ) {
            return;
          }
          const contentType = String(
            response.headers()["content-type"] || "",
          ).toLowerCase();
          if (
            response.status() === 200 &&
            isSameOriginUrl(response.url(), APP_BASE) &&
            contentType.includes("application/pdf")
          ) {
            verifiedPdfViewerHandoffs.add(response.url());
          }
          if (response.status() >= 400) {
            networkErrors.push(`${response.status()}:${response.url()}`);
          }
        });
        page.on("requestfailed", (request) => {
          if (requestGenerations.get(request) !== activeRouteGeneration) {
            return;
          }
          const errorText = request.failure()?.errorText || "unknown";
          if (
            errorText === "net::ERR_ABORTED" &&
            verifiedPdfViewerHandoffs.has(request.url())
          ) {
            return;
          }
          networkErrors.push(`request-failed:${request.url()}:${errorText}`);
        });

        for (const entry of role.routes) {
          activeRouteGeneration += 1;
          consoleErrors.length = 0;
          networkErrors.length = 0;
          verifiedPdfViewerHandoffs.clear();
          const route = entry.route;
          const startedAt = Date.now();
          const record = {
            role: role.name,
            viewport: viewport.name,
            route,
            routePath: entry.routePath,
            title: entry.title,
            component: entry.component,
            sampleReason: entry.sampleReason,
            textScale: viewport.textScale || 1,
            ok: false,
            durationMs: 0,
            issues: [],
          };
          try {
            await page.goto(`${APP_BASE}${route}`, {
              waitUntil: "domcontentloaded",
              timeout: 20000,
            });
            if (viewport.textScale) {
              await page.addStyleTag({
                content: `html { font-size: ${16 * viewport.textScale}px !important; }`,
              });
            }
            await page.waitForTimeout(1200);
            await page
              .locator("#nprogress")
              .waitFor({ state: "detached", timeout: 2000 })
              .catch(() => {});
            const metrics = await auditPage(page);
            const maxScroll = await page.evaluate(() =>
              Math.max(
                0,
                Math.max(
                  document.documentElement.scrollHeight,
                  document.body?.scrollHeight || 0,
                ) - window.innerHeight,
              ),
            );
            let scrolledMetrics = null;
            if (maxScroll > 0) {
              await page.evaluate((target) => {
                document.documentElement.style.scrollBehavior = "auto";
                if (document.body) {
                  document.body.style.scrollBehavior = "auto";
                }
                window.scrollTo(0, target);
              }, maxScroll);
              await page.waitForTimeout(180);
              const afterScroll = await auditPage(page);
              scrolledMetrics = {
                fixedOffenders: afterScroll.fixedOffenders,
                fixedDescendantOffenders: afterScroll.fixedDescendantOffenders,
                occludedTerminalInteractiveOffenders:
                  afterScroll.occludedInteractiveOffenders.filter(
                    (item) =>
                      item.position === "fixed" ||
                      item.insideFixed ||
                      item.blockedByMobileNav,
                  ),
              };
              await page.evaluate(() => window.scrollTo(0, 0));
              await page.waitForTimeout(60);
            }
            record.durationMs = Date.now() - startedAt;
            record.metrics = metrics;
            record.scrolledMetrics = scrolledMetrics;
            if (role.name !== "public" && metrics.finalUrl.includes("/login")) {
              record.issues.push("redirected-to-login");
            }
            if (metrics.hasHorizontalOverflow) {
              record.issues.push(
                `horizontal-overflow:${metrics.scrollWidth}>${metrics.viewportWidth}`,
              );
            }
            if (metrics.leftOverflowOffenders.length) {
              record.issues.push(
                `left-overflow:${metrics.leftOverflowOffenders
                  .map((item) => `${item.tag}.${item.className || "?"}`)
                  .join(",")}`,
              );
            }
            if (metrics.fixedOffenders.length) {
              record.issues.push(
                `fixed-out-of-viewport:${metrics.fixedOffenders
                  .map((item) => `${item.tag}.${item.className || "?"}`)
                  .join(",")}`,
              );
            }
            if (metrics.fixedDescendantOffenders.length) {
              record.issues.push(
                `fixed-descendant-out-of-viewport:${metrics.fixedDescendantOffenders
                  .map((item) => `${item.tag}.${item.className || "?"}`)
                  .join(",")}`,
              );
            }
            const initialOcclusionOffenders =
              metrics.occludedInteractiveOffenders.filter(
                (item) => !item.blockedByMobileNav,
              );
            if (initialOcclusionOffenders.length) {
              record.issues.push(
                `interactive-occlusion:${initialOcclusionOffenders
                  .map(
                    (item) =>
                      `${item.tag}.${item.className || "?"}<-${item.blocker || "?"}`,
                  )
                  .join(",")}`,
              );
            }
            if (metrics.controlTextOverflowOffenders.length) {
              record.issues.push(
                `control-text-overflow:${metrics.controlTextOverflowOffenders
                  .map((item) => `${item.tag}.${item.className || "?"}`)
                  .join(",")}`,
              );
            }
            if (scrolledMetrics?.fixedOffenders.length) {
              record.issues.push(
                `scrolled-fixed-out-of-viewport:${scrolledMetrics.fixedOffenders
                  .map((item) => `${item.tag}.${item.className || "?"}`)
                  .join(",")}`,
              );
            }
            if (scrolledMetrics?.fixedDescendantOffenders.length) {
              record.issues.push(
                `scrolled-fixed-descendant-out-of-viewport:${scrolledMetrics.fixedDescendantOffenders
                  .map((item) => `${item.tag}.${item.className || "?"}`)
                  .join(",")}`,
              );
            }
            if (scrolledMetrics?.occludedTerminalInteractiveOffenders.length) {
              record.issues.push(
                `scrolled-terminal-interactive-occlusion:${scrolledMetrics.occludedTerminalInteractiveOffenders
                  .map(
                    (item) =>
                      `${item.tag}.${item.className || "?"}<-${item.blocker || "?"}`,
                  )
                  .join(",")}`,
              );
            }
            if (metrics.brokenImages.length) {
              record.issues.push(
                `broken-image:${metrics.brokenImages.join(",")}`,
              );
            }
            if (metrics.clippedTextOffenders.length) {
              record.issues.push(
                `clipped-text:${metrics.clippedTextOffenders
                  .map((item) => `${item.tag}.${item.className || "?"}`)
                  .join(",")}`,
              );
            }
            if (metrics.emptyBody) {
              record.issues.push("empty-body");
            }
            if (metrics.leakedKeys.length) {
              record.issues.push(
                `i18n-key-leak:${metrics.leakedKeys.join(",")}`,
              );
            }
            if (consoleErrors.length) {
              record.issues.push(
                `console-error:${consoleErrors.slice(-3).join(" | ")}`,
              );
            }
            if (networkErrors.length) {
              record.issues.push(
                `network-error:${Array.from(new Set(networkErrors)).slice(-5).join(" | ")}`,
              );
            }
            if (captureAll || record.issues.length) {
              const shotName = `${role.name}-${viewport.name}-${toSafeAuditArtifactName(route)}.png`;
              await page.screenshot({
                path: path.join(screenshotDir, shotName),
                fullPage: true,
              });
              record.screenshot = path.relative(
                outDir,
                path.join(screenshotDir, shotName),
              );
            }
            record.ok = record.issues.length === 0;
          } catch (error) {
            record.durationMs = Date.now() - startedAt;
            record.issues.push(error.message);
          }
          results.push(record);
        }
        await context.close();
      }
    }
  } finally {
    await browser.close();
  }

  const summary = {
    generatedAt: new Date().toISOString(),
    appBase: APP_BASE,
    apiBase: API_BASE,
    total: results.length,
    passed: results.filter((item) => item.ok).length,
    failed: results.filter((item) => !item.ok).length,
    auditMatrix: {
      totalPages: Object.values(pagesByRole).reduce(
        (sum, pages) => sum + pages.length,
        0,
      ),
      routeLimit: routeLimit || null,
      roleFilter: roleFilter.size ? Array.from(roleFilter) : null,
      viewportCount: AUDIT_VIEWPORTS.length,
      captureAll,
      viewports: AUDIT_VIEWPORTS.map(
        ({ name, width, height, textScale = 1 }) => ({
          name,
          width,
          height,
          textScale,
        }),
      ),
      exclusions: ROUTE_AUDIT_EXCLUSIONS,
    },
    results,
  };
  fs.writeFileSync(
    path.join(outDir, "responsive-audit.json"),
    JSON.stringify(summary, null, 2),
  );
  const markdown = [
    "# Responsive UI Audit",
    "",
    `- Generated: ${summary.generatedAt}`,
    `- Total: ${summary.total}`,
    `- Passed: ${summary.passed}`,
    `- Failed: ${summary.failed}`,
    "",
    "| Role | Viewport | Route | Status | Issues |",
    "| --- | --- | --- | --- | --- |",
    ...results.map(
      (item) =>
        `| ${item.role} | ${item.viewport} | \`${item.route}\` | ${item.ok ? "PASS" : "FAIL"} | ${item.issues.join("<br>") || "-"} |`,
    ),
    "",
  ].join("\n");
  fs.writeFileSync(path.join(outDir, "RESPONSIVE_AUDIT.md"), markdown);
  console.log(
    JSON.stringify(
      {
        outDir,
        total: summary.total,
        passed: summary.passed,
        failed: summary.failed,
        failedRoutes: results
          .filter((item) => !item.ok)
          .map((item) => ({
            role: item.role,
            viewport: item.viewport,
            route: item.route,
            issues: item.issues,
            screenshot: item.screenshot,
          })),
      },
      null,
      2,
    ),
  );
  process.exit(summary.failed ? 1 : 0);
})().catch((error) => {
  console.error(error);
  process.exit(1);
});
