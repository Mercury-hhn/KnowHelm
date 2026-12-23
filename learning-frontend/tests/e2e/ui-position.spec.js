import fs from 'node:fs';
import path from 'node:path';
import { expect, test } from '@playwright/test';
import { fulfillApi, seedSession } from './helpers';

const auditDir = path.join(process.cwd(), 'ui-audit');

const ensureAuditDir = () => {
  fs.mkdirSync(auditDir, { recursive: true });
};

const expectInViewport = async (page, locator, padding = 4) => {
  const box = await locator.boundingBox();
  expect(box).not.toBeNull();
  const viewport = page.viewportSize();
  expect(viewport).not.toBeNull();
  expect(box.x).toBeGreaterThanOrEqual(0 - padding);
  expect(box.y).toBeGreaterThanOrEqual(0 - padding);
  expect(box.x + box.width).toBeLessThanOrEqual(viewport.width + padding);
  expect(box.y + box.height).toBeLessThanOrEqual(viewport.height + padding);
};

test('登录页提示和输入图标位置正常', async ({ page }) => {
  ensureAuditDir();
  await page.addInitScript(() => {
    window.localStorage.setItem('locale', 'zh-CN');
  });
  await page.goto('/login');

  await page.locator('.submit-btn').click();

  const warningMessage = page.locator('.premium-message').first();
  await expect(warningMessage).toBeVisible();
  await expectInViewport(page, warningMessage, 12);

  const accountIcon = page.locator('#login-account').locator('xpath=ancestor::div[contains(@class,"input-field")]//*[contains(@class,"input-icon")]').first();
  const accountInput = page.locator('#login-account');
  await expect(accountIcon).toBeVisible();

  const iconBox = await accountIcon.boundingBox();
  const inputBox = await accountInput.boundingBox();
  expect(iconBox).not.toBeNull();
  expect(inputBox).not.toBeNull();
  expect(iconBox.height).toBeGreaterThan(12);
  expect(iconBox.height).toBeLessThan(28);
  expect(iconBox.x).toBeGreaterThanOrEqual(inputBox.x - 36);
  expect(iconBox.x).toBeLessThan(inputBox.x + 20);

  await page.screenshot({ path: path.join(auditDir, 'login-warning.png'), fullPage: true });
});

test('管理员页 EP 下拉位置正常', async ({ page }) => {
  ensureAuditDir();
  await seedSession(page, {
    id: 99,
    username: 'admin01',
    nickname: '管理员丙',
    role: 'ADMIN'
  });

  await page.route('**/*', async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith('/api/')) {
      return route.continue();
    }

    if (pathname === '/api/admin/users' && request.method() === 'GET') {
      return fulfillApi(route, {
        records: [
          { id: 1, username: 'alice', nickname: 'Alice', email: 'alice@example.com', role: 'STUDENT', enabled: true, createdAt: '2026-03-11T09:00:00' },
          { id: 2, username: 'bob', nickname: 'Bob', email: 'bob@example.com', role: 'TEACHER', enabled: true, createdAt: '2026-03-11T10:00:00' }
        ],
        total: 2
      });
    }

    return fulfillApi(route, {});
  });

  await page.goto('/admin/users');

  const roleSelect = page.getByRole('region', { name: '账号治理' }).getByRole('combobox', { name: '角色筛选' });
  await expect(roleSelect).toBeVisible();
  await roleSelect.click();

  const dropdown = page.getByRole('listbox').last();
  await expect(dropdown).toBeVisible();
  await expectInViewport(page, dropdown, 12);

  const firstOption = page.getByRole('option', { name: '学生' }).first();
  await expect(firstOption).toBeVisible();

  await page.screenshot({ path: path.join(auditDir, 'admin-users-select.png'), fullPage: true });
});
