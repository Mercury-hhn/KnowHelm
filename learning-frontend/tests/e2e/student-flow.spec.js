import { expect, test } from '@playwright/test';
import { fulfillApi, seedSession } from './helpers';

test('学生可以提交作业', async ({ page }) => {
  await seedSession(page, {
    id: 2,
    username: 'student01',
    nickname: '学生甲',
    role: 'STUDENT'
  });

  let submitted = false;
  let submissionPayload = null;

  await page.route('**/*', async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith('/api/')) {
      return route.continue();
    }

    if (pathname === '/api/assignments/learning' && request.method() === 'GET') {
      return fulfillApi(route, [{
        id: 101,
        title: '课程论文初稿',
        courseId: 5,
        courseTitle: '机器学习导论',
        description: '上传你的初稿。',
        deadline: '2026-03-18T18:00:00',
        submitted,
        graded: false,
        score: null,
        content: submitted ? '这是重新加载后的作答内容。' : ''
      }]);
    }

    if (pathname === '/api/submissions' && request.method() === 'POST') {
      submissionPayload = await request.postData();
      submitted = true;
      return fulfillApi(route, { id: 9001 });
    }

    return fulfillApi(route, {});
  });

  await page.goto('/assignments');

  await expect(page.getByRole('heading', { name: '我的作业' })).toBeVisible();
  const assignmentRow = page.locator('.assignment-row').filter({ hasText: '课程论文初稿' });
  await assignmentRow.getByRole('button', { name: '打开提交流程' }).click();
  await page.getByPlaceholder('请输入你的作答内容').fill('这是我的作答内容。');
  await page.getByRole('dialog', { name: '提交作业 · 课程论文初稿' }).getByRole('button', { name: '提交作业' }).click();

  await expect.poll(() => submissionPayload || '').toContain('这是我的作答内容。');
  await expect(page.locator('.card-status.submitted', { hasText: '待批改' })).toBeVisible();
  await expect(page.getByRole('button', { name: '重新提交' })).toBeVisible();
});
