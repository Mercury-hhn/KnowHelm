import { expect, test } from '@playwright/test';
import { fulfillApi, seedSession } from './helpers';

// This suite verifies mocked HTTP layout, so PWA fetches must not bypass its routes.
test.use({ serviceWorkers: 'block' });

const analyticsData = {
  stats: {
    enrolled: 4,
    hours: 12.5,
    averageProgress: 68
  },
  trends: {
    dates: ['2026-08-11', '2026-08-12', '2026-08-13', '2026-08-14', '2026-08-15', '2026-08-16', '2026-08-17'],
    personalProgress: [18, 24, 30, 46, 58, 72, 84],
    cohortProgress: [26, 28, 34, 42, 55, 61, 66]
  },
  enrollments: [
    { id: 11, title: 'Vue 3 前端工程', progress: 84 },
    { id: 12, title: '数据库系统原理', progress: 56 },
    { id: 13, title: '机器学习基础', progress: 31 }
  ],
  learningPaths: [
    { courseId: 11, totalPoints: 100, completedPoints: 84, status: 'IN_PROGRESS' },
    { courseId: 12, totalPoints: 100, completedPoints: 56, status: 'IN_PROGRESS' },
    { courseId: 13, totalPoints: 100, completedPoints: 31, status: 'IN_PROGRESS' }
  ],
  heatmap: {
    data: [
      { date: '2026-08-11', count: 1 },
      { date: '2026-08-12', count: 3 },
      { date: '2026-08-13', count: 2 },
      { date: '2026-08-14', count: 4 },
      { date: '2026-08-15', count: 5 },
      { date: '2026-08-16', count: 3 },
      { date: '2026-08-17', count: 6 }
    ]
  },
  radar: {
    labels: ['阅读', '练习', '复习'],
    userData: [72, 54, 68],
    avgData: [60, 61, 63]
  },
  leaderboard: {
    rankings: [
      { rank: 1, username: 'alice', value: 96 },
      { rank: 2, username: 'bob', value: 91 },
      { rank: 3, username: 'charlie', value: 88 }
    ],
    currentUser: { rank: 12, value: 72 }
  }
};

const courseData = {
  records: [
    {
      id: 11,
      title: 'Vue 3 前端工程',
      description: '围绕组件、状态与布局的完整课程。',
      category: '前端',
      status: 1,
      enrollCount: 128,
      teacherName: '王老师',
      progress: 84,
      enrolled: true
    },
    {
      id: 12,
      title: '数据库系统原理',
      description: '覆盖模型、索引与事务。',
      category: '后端',
      status: 1,
      enrollCount: 96,
      teacherName: '李老师',
      progress: 100,
      enrolled: true
    },
    {
      id: 13,
      title: '机器学习基础',
      description: '模型、训练与验证的入门路径。',
      category: 'AI',
      status: 1,
      enrollCount: 74,
      teacherName: '陈老师',
      progress: 28,
      enrolled: false
    },
    {
      id: 14,
      title: '数据结构与算法',
      description: '常见结构与复杂度分析。',
      category: '基础',
      status: 1,
      enrollCount: 143,
      teacherName: '赵老师',
      progress: 62,
      enrolled: true
    },
    {
      id: 15,
      title: '产品设计实践',
      description: '从需求到交互的设计流程。',
      category: '设计',
      status: 1,
      enrollCount: 41,
      teacherName: '孙老师',
      progress: 0,
      enrolled: false
    }
  ]
};

const enrollmentData = {
  records: [
    { courseId: 11, progress: 84 },
    { courseId: 12, progress: 100 },
    { courseId: 14, progress: 62 }
  ]
};

const noticesData = {
  notifications: [
    {
      id: 201,
      type: 'SYSTEM',
      title: '系统维护通知',
      content: '周末晚间会进行一次短时维护。',
      createdAt: '2026-08-17T08:00:00',
      read: false
    },
    {
      id: 202,
      type: 'ASSIGNMENT',
      title: '作业截止提醒',
      content: '请在今晚前提交课程论文初稿。',
      createdAt: '2026-08-16T12:00:00',
      read: true
    }
  ],
  unread: { count: 1 },
  missed: [
    { id: 301, title: '补交提示' },
    { id: 302, title: '新公告' }
  ],
  announcements: [
    {
      id: 401,
      priority: 'HIGH',
      title: '期中复盘安排',
      content: '请根据课程进度完成复盘记录。',
      createdAt: '2026-08-15T09:30:00',
      creatorName: '教务组'
    },
    {
      id: 402,
      priority: 'NORMAL',
      title: '资料更新',
      content: '课程资料已更新到最新版本。',
      createdAt: '2026-08-14T09:30:00',
      creatorName: '教务组'
    }
  ]
};

const mockStudentApis = async (page) => {
  await page.route('**/*', async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;

    if (!pathname.startsWith('/api/') && pathname !== '/courses' && pathname !== '/enrollments') {
      return route.continue();
    }

    if (pathname === '/courses' && request.resourceType() === 'document') {
      return route.continue();
    }

    if (pathname === '/api/courses') {
      const url = new URL(request.url());
      return fulfillApi(route, {
        records: courseData.records,
        total: courseData.records.length,
        current: Number(url.searchParams.get('page') || 1),
        size: Number(url.searchParams.get('size') || 12)
      });
    }

    if (pathname === '/enrollments') {
      return fulfillApi(route, enrollmentData.records);
    }

    if (pathname === '/api/stats/my') {
      return fulfillApi(route, analyticsData.stats);
    }

    if (pathname === '/api/stats/trends/weekly') {
      return fulfillApi(route, analyticsData.trends);
    }

    if (pathname === '/api/enrollments') {
      return fulfillApi(route, enrollmentData.records.map((item) => ({
        ...courseData.records.find((course) => course.id === item.courseId),
        progress: item.progress
      })));
    }

    if (pathname === '/api/stats/heatmap') {
      return fulfillApi(route, analyticsData.heatmap);
    }

    if (pathname === '/api/learning-paths/my') {
      return fulfillApi(route, analyticsData.learningPaths);
    }

    if (pathname === '/api/stats/knowledge-radar') {
      return fulfillApi(route, analyticsData.radar);
    }

    if (pathname === '/api/leaderboard/global') {
      return fulfillApi(route, analyticsData.leaderboard);
    }

    if (pathname === '/api/notifications/history') {
      return fulfillApi(route, noticesData.notifications);
    }

    if (pathname === '/api/notifications/unread-count') {
      return fulfillApi(route, noticesData.unread);
    }

    if (pathname === '/api/notifications/missed') {
      return fulfillApi(route, noticesData.missed);
    }

    if (pathname === '/api/notices') {
      return fulfillApi(route, noticesData.announcements);
    }

    return fulfillApi(route, {});
  });
};

const assertNoHorizontalOverflow = async (page) => {
  const result = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    clientWidth: document.documentElement.clientWidth,
    bodyScrollWidth: document.body.scrollWidth,
    innerWidth: window.innerWidth
  }));

  expect(result.scrollWidth).toBeLessThanOrEqual(result.innerWidth + 1);
  expect(result.bodyScrollWidth).toBeLessThanOrEqual(result.innerWidth + 1);
  expect(result.clientWidth).toBeLessThanOrEqual(result.innerWidth + 1);
};

const checkPage = async (page, path, readySelector, expectedCount, textScale = false) => {
  await page.goto(path);
  await expect(page.locator(readySelector)).toHaveCount(expectedCount);
  await expect(page.locator(readySelector).first()).toBeVisible();
  if (textScale) {
    // Apply after navigation: an init-script style node can be discarded by document parsing.
    await page.evaluate(() => document.documentElement.style.setProperty('font-size', '32px', 'important'));
    // Verify the root scale actually applied before evaluating layout.
    expect(await page.evaluate(() => parseFloat(window.getComputedStyle(document.documentElement).fontSize))).toBe(32);
  }
  await assertNoHorizontalOverflow(page);
  const evidence = await page.evaluate(() => ({
    rootFontSize: window.getComputedStyle(document.documentElement).fontSize,
    viewport: window.innerWidth,
    documentWidth: document.documentElement.scrollWidth,
    bodyWidth: document.body.scrollWidth
  }));
  await test.info().attach(path.slice(1) + '-layout', { body: JSON.stringify(evidence), contentType: 'application/json' });
  await page.screenshot({ path: test.info().outputPath(path.slice(1) + '-layout.png'), fullPage: true });
};

const viewportCases = [
  { name: 'mobile', viewport: { width: 390, height: 844 } },
  { name: 'tablet', viewport: { width: 768, height: 1024 } }
];

for (const { name, viewport } of viewportCases) {
  test(`student pages stay within the viewport at ${name} width`, async ({ page }) => {
    await seedSession(page, {
      id: 2,
      username: 'student01',
      nickname: '学生甲',
      role: 'STUDENT'
    });
    await mockStudentApis(page);
    await page.setViewportSize(viewport);

    await checkPage(page, '/analytics', '.time-chart', 1);
    await checkPage(page, '/courses', '.course-card', 5);
    await checkPage(page, '/notices', '.notice-card', 2);
  });
}

test('student pages stay within the viewport at 1440px with 200% root text scale', async ({ page }) => {
  await seedSession(page, {
    id: 2,
    username: 'student01',
    nickname: '学生甲',
    role: 'STUDENT'
  });
  await mockStudentApis(page);
  await page.setViewportSize({ width: 1440, height: 900 });

  await checkPage(page, '/analytics', '.time-chart', 1, true);
  await checkPage(page, '/courses', '.course-card', 5, true);
  await checkPage(page, '/notices', '.notice-card', 2, true);
});
