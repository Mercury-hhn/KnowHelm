import fs from 'node:fs/promises';
import path from 'node:path';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import { chromium, request } from '@playwright/test';

const require = createRequire(import.meta.url);
const {
  ROLE_ACCOUNTS,
  getAuditPagesByRole,
  ROUTE_AUDIT_EXCLUSIONS
} = require('./route-audit-matrix.cjs');

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const repoRoot = path.resolve(__dirname, '..', '..');
const outputRoot = path.join(
  repoRoot,
  'output',
  `playwright-audit-${new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)}`
);
const baseUrl = process.env.AUDIT_BASE_URL || 'http://127.0.0.1:5173';

const accounts = ROLE_ACCOUNTS;
const pagesByRole = getAuditPagesByRole('system');

const delay = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function ensureDir(target) {
  await fs.mkdir(target, { recursive: true });
}

function createSessionPayload(loginData, profile) {
  return {
    learning_token: loginData.accessToken || '',
    learning_refresh_token: loginData.refreshToken || '',
    learning_token_expire_at: String(loginData.expiresAt || 0),
    learning_refresh_expire_at: String(loginData.refreshExpiresAt || 0),
    learning_profile: JSON.stringify(profile || loginData.profile || {})
  };
}

async function loginAndBuildSession(apiContext, credentials) {
  if (!credentials) {
    return null;
  }
  if (credentials.synthetic) {
    const now = Date.now();
    return createSessionPayload({
      accessToken: 'audit-pending-token',
      refreshToken: 'audit-pending-refresh',
      expiresAt: now + 60 * 60 * 1000,
      refreshExpiresAt: now + 24 * 60 * 60 * 1000
    }, credentials.profile);
  }
  const loginResponse = await apiContext.post(`${baseUrl}/api/auth/password/login`, {
    data: credentials
  });
  if (!loginResponse.ok()) {
    throw new Error(`登录失败: ${loginResponse.status()} ${loginResponse.statusText()}`);
  }
  const loginJson = await loginResponse.json();
  if (Number(loginJson.code) !== 0 || !loginJson.data?.accessToken) {
    throw new Error(`登录返回异常: ${JSON.stringify(loginJson)}`);
  }

  const token = loginJson.data.accessToken;
  const profileResponse = await apiContext.get(`${baseUrl}/api/auth/profile`, {
    headers: { Authorization: `Bearer ${token}` }
  });
  const profileJson = profileResponse.ok() ? await profileResponse.json() : { data: null };
  const profile = profileJson.data?.data || profileJson.data || loginJson.data.profile || {
    role: loginJson.data.role
  };
  return createSessionPayload(loginJson.data, profile);
}

async function seedSession(page, session) {
  await page.goto(`${baseUrl}/login`, { waitUntil: 'domcontentloaded' });
  await page.evaluate((payload) => {
    window.sessionStorage.clear();
    if (!payload) {
      return;
    }
    Object.entries(payload).forEach(([key, value]) => {
      if (value !== null && value !== undefined) {
        window.sessionStorage.setItem(key, value);
      }
    });
  }, session);
}

function shouldIgnoreFailedRequest(requestEvent) {
  const url = requestEvent.url();
  const method = requestEvent.method();
  const errorText = requestEvent.failure()?.errorText || '';

  if (
    errorText.includes('ERR_ABORTED') &&
    (
      /\/node_modules\/\.vite\/deps\/[^/]+\.js(?:\?.*)?$/i.test(url) ||
      /\/node_modules\/element-plus\/theme-chalk\/[^/]+\.css(?:\?.*)?$/i.test(url) ||
      /\/src\/views\/[^/]+\.vue(?:\?.*)?$/i.test(url) ||
      (['GET', 'HEAD'].includes(method) && /\/files\/[^?]+/i.test(url)) ||
      // Headless Chromium reports its built-in PDF viewer handoff as an
      // aborted GET/HEAD even after the deterministic local asset returned
      // HTTP 200. Keep that browser artifact out of product request failures.
      (['GET', 'HEAD'].includes(method) &&
        /\/audit-assets\/resource-study-placeholder\.pdf(?:\?.*)?$/i.test(url))
    )
  ) {
    return true;
  }

  return false;
}

async function visitAndCapture(page, entry, targetDir) {
  const route = entry.route;
  const consoleEntries = [];
  const pageErrors = [];
  const failedRequests = [];

  const onConsole = (message) => {
    if (message.type() === 'error' || message.type() === 'warning') {
      consoleEntries.push({
        type: message.type(),
        text: message.text()
      });
    }
  };
  const onPageError = (error) => {
    pageErrors.push(error.message);
  };
  const onRequestFailed = (requestEvent) => {
    if (shouldIgnoreFailedRequest(requestEvent)) {
      return;
    }
    failedRequests.push({
      url: requestEvent.url(),
      method: requestEvent.method(),
      error: requestEvent.failure()?.errorText || 'unknown'
    });
  };

  page.on('console', onConsole);
  page.on('pageerror', onPageError);
  page.on('requestfailed', onRequestFailed);

  try {
    await page.goto(`${baseUrl}${route}`, { waitUntil: 'domcontentloaded' });
    await page.waitForLoadState('networkidle').catch(() => null);
    await delay(1200);
    await page.screenshot({
      path: path.join(
        targetDir,
        route
          .replace(/^\//, '')
          .replace(/[/?=&]/g, '-')
          .replace(/-+/g, '-') || 'home'
      ) + '.png',
      fullPage: true
    });
  } finally {
    page.off('console', onConsole);
    page.off('pageerror', onPageError);
    page.off('requestfailed', onRequestFailed);
  }

  return {
    route,
    routePath: entry.routePath,
    title: entry.title,
    component: entry.component,
    sampleReason: entry.sampleReason,
    consoleEntries,
    pageErrors,
    failedRequests
  };
}

async function runStudentInteractions(page, targetDir) {
  const results = [];
  const dialogLocator = page.locator('.ep-dialog, .el-dialog, [role="dialog"]');

  await page.goto(`${baseUrl}/podcasts`, { waitUntil: 'domcontentloaded' });
  await page.waitForLoadState('networkidle').catch(() => null);
  await delay(1200);
  const detailButton = page.getByRole('button', { name: /查看详情|detail/i }).first();
  const scriptButton = page.getByRole('button', { name: /查看脚本|review/i }).first();
  if (await detailButton.isVisible().catch(() => false)) {
    await detailButton.click();
    await page.waitForTimeout(400);
    const detailDialog = await dialogLocator.first().isVisible().catch(() => false);
    results.push({ name: 'student-podcasts-detail-dialog', passed: detailDialog });
    await page.keyboard.press('Escape').catch(() => null);
  }
  if (await scriptButton.isVisible().catch(() => false)) {
    await scriptButton.click();
    await page.waitForTimeout(400);
    const scriptDialog = await dialogLocator.first().isVisible().catch(() => false);
    results.push({ name: 'student-podcasts-script-dialog', passed: scriptDialog });
    await page.keyboard.press('Escape').catch(() => null);
  }

  await page.goto(`${baseUrl}/assignments`, { waitUntil: 'domcontentloaded' });
  await page.waitForLoadState('networkidle').catch(() => null);
  await delay(1200);
  const submitFlowButton = page.getByRole('button', { name: /打开提交流程|Open Flow/i }).first();
  if (await submitFlowButton.isVisible().catch(() => false)) {
    await submitFlowButton.click();
    await page.waitForTimeout(400);
    const dialogVisible = await dialogLocator.first().isVisible().catch(() => false);
    results.push({ name: 'student-assignments-submit-dialog', passed: dialogVisible });
    await page.keyboard.press('Escape').catch(() => null);
  }

  await page.goto(`${baseUrl}/analytics`, { waitUntil: 'domcontentloaded' });
  await page.waitForLoadState('networkidle').catch(() => null);
  await delay(1200);
  const csvButton = page.getByRole('button', { name: /导出 CSV|Export CSV/i }).first();
  if (await csvButton.isVisible().catch(() => false)) {
    const downloadPromise = page.waitForEvent('download', { timeout: 12000 }).catch(() => null);
    await csvButton.click();
    const download = await downloadPromise;
    results.push({ name: 'student-analytics-export-csv', passed: !!download });
    if (download) {
      const filename = await download.suggestedFilename();
      await download.saveAs(path.join(targetDir, filename));
    }
  }

  const queueItems = page.locator('.course-queue__item');
  const queueCount = await queueItems.count();
  if (queueCount > 1) {
    const currentCourseTitle = page.locator('.course-queue__item.is-active strong').first();
    const tagBefore = await currentCourseTitle.textContent({ timeout: 3000 }).catch(() => '');
    await queueItems.nth(1).click();
    await delay(500);
    const tagAfter = await page
      .locator('.course-queue__item.is-active strong')
      .first()
      .textContent({ timeout: 3000 })
      .catch(() => '');
    results.push({
      name: 'student-analytics-course-switch',
      passed: Boolean(tagBefore && tagAfter && tagBefore.trim() !== tagAfter.trim()),
      detail: { before: tagBefore?.trim(), after: tagAfter?.trim() }
    });
  }

  await page.goto(`${baseUrl}/me`, { waitUntil: 'domcontentloaded' });
  await page.waitForLoadState('networkidle').catch(() => null);
  await delay(800);
  const content = await page.textContent('body');
  results.push({
    name: 'student-me-placeholders',
    passed: !/\bvisual\b|\[\]/i.test(content || '')
  });

  return results;
}

async function runRoleAudit(browser, apiContext, role, credentials) {
  const session = await loginAndBuildSession(apiContext, credentials);
  const roleDir = path.join(outputRoot, role);
  await ensureDir(roleDir);
  const context = await browser.newContext({
    viewport: { width: 1440, height: 1200 },
    acceptDownloads: true
  });
  const page = await context.newPage();
  if (session) {
    await seedSession(page, session);
  }

  const pages = [];
  for (const entry of pagesByRole[role]) {
    pages.push(await visitAndCapture(page, entry, roleDir));
  }

  const interactions =
    role === 'student' ? await runStudentInteractions(page, roleDir) : [];

  await context.close();
  return {
    role,
    pages,
    interactions
  };
}

async function main() {
  await ensureDir(outputRoot);
  const browser = await chromium.launch({ headless: true });
  const apiContext = await request.newContext();

  try {
    const report = [];
    for (const [role, credentials] of Object.entries(accounts)) {
      if (!pagesByRole[role]?.length) {
        continue;
      }
      report.push(await runRoleAudit(browser, apiContext, role, credentials));
    }
    const auditMatrix = {
      totalPages: Object.values(pagesByRole).reduce((sum, pages) => sum + pages.length, 0),
      exclusions: ROUTE_AUDIT_EXCLUSIONS
    };
    const reportPath = path.join(outputRoot, 'report.json');
    await fs.writeFile(reportPath, JSON.stringify(report, null, 2), 'utf8');
    await fs.writeFile(path.join(outputRoot, 'audit-matrix.json'), JSON.stringify(auditMatrix, null, 2), 'utf8');
    console.log(reportPath);
  } finally {
    await apiContext.dispose();
    await browser.close();
  }
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
