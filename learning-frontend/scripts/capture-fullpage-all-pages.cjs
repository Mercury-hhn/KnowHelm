const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('@playwright/test');
const {
  ROLE_ACCOUNTS,
  getAuditPages,
  ROUTE_AUDIT_EXCLUSIONS
} = require('./route-audit-matrix.cjs');

const ROOT = path.resolve(__dirname, '..', '..');
const BASE_URL = process.env.CAPTURE_BASE_URL || 'http://127.0.0.1:5173';
const API_BASE = process.env.CAPTURE_API_BASE || 'http://127.0.0.1:8080/api';
const REAL_CAPTURE = process.env.CAPTURE_REAL === '1';
const MOCK_CAPTURE = !REAL_CAPTURE;
const OUT_DIR = process.env.CAPTURE_OUT_DIR
  || path.join(
    ROOT,
    'outputs',
    'runtime',
    'system-screenshots',
    fullTimestamp() + (REAL_CAPTURE ? '-real-fullpage-all-pages' : '-fullpage-all-pages')
  );

const VIEWPORT = { width: 1600, height: 900 };
const CHROME_CANDIDATES = [
  process.env.CHROME_PATH,
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe',
  path.join(process.env.LOCALAPPDATA || '', 'Google\\Chrome\\Application\\chrome.exe'),
  'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
  path.join(process.env.LOCALAPPDATA || '', 'Microsoft\\Edge\\Application\\msedge.exe')
].filter(Boolean);

const ACCOUNTS = {
  pending: { ...ROLE_ACCOUNTS.pending, password: process.env.CAPTURE_PENDING_PASSWORD || '123456' },
  student: {
    ...ROLE_ACCOUNTS.student,
    password: process.env.CAPTURE_STUDENT_PASSWORD || '123456',
    profile: { ...ROLE_ACCOUNTS.student.profile, id: 7 }
  },
  teacher: {
    ...ROLE_ACCOUNTS.teacher,
    password: process.env.CAPTURE_TEACHER_PASSWORD || '123456',
    profile: { ...ROLE_ACCOUNTS.teacher.profile, id: 8 }
  },
  admin: {
    ...ROLE_ACCOUNTS.admin,
    password: process.env.CAPTURE_ADMIN_PASSWORD || '123456',
    profile: { ...ROLE_ACCOUNTS.admin.profile, id: 9 }
  }
};

const MOCK_COURSE = {
  id: 1,
  title: '机器学习导论',
  description: '围绕监督学习、模型评估和实践任务组织课程内容。',
  teacherName: '陈老师',
  category: '人工智能',
  status: 'ACTIVE',
  progress: 68,
  enrollCount: 96
};

const MOCK_COURSE_DETAIL = {
  course: MOCK_COURSE,
  sections: [
    {
      id: 1,
      title: '模型评估基础',
      sort: 1,
      resources: [
        {
          id: 11,
          title: '指标与混淆矩阵',
          name: '指标与混淆矩阵',
          url: '/files/model-evaluation-metrics.pdf',
          type: 'PDF'
        },
        {
          id: 12,
          title: '课堂讲解视频',
          name: '课堂讲解视频',
          url: '/files/model-evaluation-lecture.mp4',
          type: 'VIDEO'
        }
      ]
    },
    {
      id: 2,
      title: '过拟合与验证集',
      sort: 2,
      resources: [
        {
          id: 21,
          title: '验证集案例',
          name: '验证集案例',
          url: '/files/validation-set-case.pdf',
          type: 'PDF'
        }
      ]
    }
  ],
  unassignedResources: [
    {
      id: 31,
      title: '课程导学',
      name: '课程导学',
      url: '/files/course-intro.pdf',
      type: 'PDF'
    }
  ]
};

const MOCK_CLASS = { id: 1, name: 'AI 教学班', studentCount: 42, courseCount: 3, teacherName: '陈老师' };
const MOCK_ASSIGNMENT = {
  id: 1,
  title: '模型评估练习',
  description: '完成混淆矩阵与准确率分析。',
  courseId: 1,
  courseTitle: MOCK_COURSE.title,
  className: MOCK_CLASS.name,
  deadline: '2026-05-28T18:00:00',
  submissionCount: 34,
  gradedCount: 28,
  ungradedCount: 6
};
const MOCK_DASHBOARD_STATS = {
  studyHours: 18.5,
  studyHoursChange: 12,
  pendingAssignments: 2,
  urgentDeadline: '2026-12-27T18:00:00',
  courseProgress: 68,
  ranking: 6,
  rankingChange: 2
};
const MOCK_DASHBOARD_TODOS = [
  {
    id: 101,
    type: 'assignment',
    name: '完成模型评估练习',
    urgency: 'urgent-soon',
    deadline: '2026-12-27'
  },
  {
    id: 102,
    type: 'quiz',
    quizId: 1,
    name: '参加模型评估小测',
    urgency: 'upcoming',
    deadline: '2026-12-29'
  }
];
const MOCK_DASHBOARD_CHART = {
  weeklyStudyHours: [
    { date: '2026-12-17', hours: 1.5 },
    { date: '2026-12-18', hours: 2.5 },
    { date: '2026-12-19', hours: 3 },
    { date: '2026-12-20', hours: 1 },
    { date: '2026-12-21', hours: 2.5 },
    { date: '2026-12-22', hours: 3.5 },
    { date: '2026-12-23', hours: 4.5 }
  ],
  courseCompletion: [
    { name: '已完成', value: 1 },
    { name: '学习中', value: 2 }
  ],
  timezone: 'Asia/Shanghai'
};
const MOCK_DASHBOARD_COURSES = [
  {
    id: 1,
    name: MOCK_COURSE.title,
    teacherName: MOCK_COURSE.teacherName,
    studentCount: MOCK_COURSE.enrollCount,
    progress: MOCK_COURSE.progress
  },
  {
    id: 2,
    name: '数据结构与算法',
    teacherName: '周老师',
    studentCount: 72,
    progress: 42
  }
];
const MOCK_QUIZ = {
  id: 1,
  title: '模型评估小测',
  questionCount: 3,
  durationMinutes: 30,
  status: 'PUBLISHED',
  courseTitle: MOCK_COURSE.title,
  questions: [
    {
      id: 101,
      type: 'SINGLE',
      content: '评估分类模型时，哪组指标最适合同时观察准确性与召回情况？',
      options: ['Precision / Recall / F1', '文件大小', '登录次数', '页面停留时间'],
      score: 5
    },
    {
      id: 102,
      type: 'MULTI',
      content: '出现过拟合时，可以优先采取哪些处理方式？',
      options: ['增加验证集观察', '降低模型复杂度', '补充正则化', '只提高训练轮数'],
      score: 5
    },
    {
      id: 103,
      type: 'SHORT',
      content: '请用一句话说明为什么只看准确率可能误判模型效果。',
      options: [],
      score: 10
    }
  ]
};

const api = (data) => ({
  status: 200,
  contentType: 'application/json',
  body: JSON.stringify({ code: 0, msg: 'ok', data })
});

const mockApiData = (pathname) => {
  if (pathname === '/dashboard/stats') return MOCK_DASHBOARD_STATS;
  if (pathname === '/dashboard/today-schedule') {
    return [
      {
        id: 1,
        title: '模型评估复习',
        courseName: MOCK_COURSE.title,
        startTime: '2026-12-23T19:30:00',
        endTime: '2026-12-23T20:30:00'
      }
    ];
  }
  if (pathname === '/dashboard/todos') return MOCK_DASHBOARD_TODOS;
  if (pathname === '/dashboard/chart-data') return MOCK_DASHBOARD_CHART;
  if (pathname === '/dashboard/recent-courses') return MOCK_DASHBOARD_COURSES;
  if (pathname === '/dashboard/overview') {
    return {
      stats: MOCK_DASHBOARD_STATS,
      todayCourses: [],
      todos: MOCK_DASHBOARD_TODOS,
      chartData: MOCK_DASHBOARD_CHART,
      recentCourses: MOCK_DASHBOARD_COURSES
    };
  }
  if (pathname === '/courses/teaching') return [
    { ...MOCK_COURSE, enrollCount: 96 },
    { id: 2, title: '数据结构与算法', enrollCount: 72, teacherName: '周老师' }
  ];
  if (pathname === '/submissions/pending') return [
    {
      id: 11,
      assignmentId: 1,
      assignmentTitle: '模型评估练习',
      studentName: '林沐',
      courseTitle: MOCK_COURSE.title,
      submittedAt: '2026-12-22T14:20:00',
      pendingCount: 1
    },
    {
      id: 12,
      assignmentId: 1,
      assignmentTitle: '模型评估练习',
      studentName: '苏晴',
      courseTitle: MOCK_COURSE.title,
      submittedAt: '2026-12-21T10:05:00',
      pendingCount: 1
    }
  ];
  if (pathname === '/stats/teacher/alerts') return {
    alerts: [
      {
        type: 'ALERT_COMPLETION',
        title: '作业完成率保持稳定',
        summary: '本周作业提交率为 86%，高于上周。',
        occurredAt: '2026-12-22T16:00:00'
      },
      {
        type: 'ALERT_RISK',
        title: '有 3 名学生需要关注',
        summary: '近 7 天学习时长低于班级中位数。',
        occurredAt: '2026-12-21T09:30:00'
      }
    ]
  };
  if (pathname === '/teach/activity') return [
    {
      id: 21,
      title: '新增作业提交',
      summary: 'AI 教学班有 2 份新的作业提交。',
      courseTitle: MOCK_COURSE.title,
      className: MOCK_CLASS.name,
      timestamp: '2026-12-23T08:30:00',
      pendingCount: 2
    },
    {
      id: 22,
      title: '课程资源已更新',
      summary: '模型评估讲义新增了验证集案例。',
      courseTitle: MOCK_COURSE.title,
      timestamp: '2026-12-22T15:10:00'
    }
  ];
  if (pathname === '/admin/stats') return {
    users: 128,
    courses: 36,
    classes: 12,
    resources: 420
  };
  if (pathname === '/admin/users') return {
    records: [
      { id: 7, username: 'student_demo', nickname: '林沐', email: 'linmu@example.com', role: 'STUDENT', status: 'ACTIVE' },
      { id: 8, username: 'teacher_demo', nickname: '陈老师', email: 'chen@example.com', role: 'TEACHER', status: 'ACTIVE' }
    ],
    total: 2
  };
  if (pathname === '/admin/logs') return {
    records: [
      {
        id: 31,
        activityType: 'SUBMISSION_CREATED',
        title: '新增作业提交',
        summary: 'AI 教学班有新的作业提交。',
        className: MOCK_CLASS.name,
        courseTitle: MOCK_COURSE.title,
        userName: '林沐',
        occurredAt: '2026-12-23T08:30:00'
      },
      {
        id: 32,
        activityType: 'RESOURCE_UPDATED',
        title: '课程资源已更新',
        summary: '模型评估讲义新增了验证集案例。',
        courseTitle: MOCK_COURSE.title,
        userName: '陈老师',
        occurredAt: '2026-12-22T15:10:00'
      }
    ],
    total: 2
  };
  if (pathname.includes('/calendar/events')) {
    return [
      {
        id: 1,
        title: '模型评估复习',
        date: '2026-08-18',
        time: '19:30',
        type: 'study',
        note: '复核 Precision、Recall 与 F1。'
      }
    ];
  }
  if (pathname.includes('/stats/heatmap')) {
    return { data: [{ date: '2026-08-18', count: 48 }, { date: '2026-08-19', count: 32 }] };
  }
  if (pathname.includes('/achievements/all')) {
    return [
      { id: 1, name: '首个学习里程碑', title: '首个学习里程碑', description: '完成第一次课程学习。', points: 20, category: 'learning' },
      { id: 2, name: '连续学习', title: '连续学习', description: '连续三天保持学习记录。', points: 30, category: 'streak' }
    ];
  }
  if (pathname === '/achievements' || pathname.endsWith('/achievements')) {
    return {
      achievements: [
        { id: 1, name: '首个学习里程碑', title: '首个学习里程碑', description: '完成第一次课程学习。', points: 20, progress: 100, unlocked: true, unlockedAt: '2026-08-16T08:00:00' },
        { id: 2, name: '连续学习', title: '连续学习', description: '连续三天保持学习记录。', points: 30, progress: 66, unlocked: false }
      ],
      unlockedCount: 1,
      totalCount: 2,
      totalPoints: 20
    };
  }
  if (pathname.includes('/messages') || pathname.includes('/conversations')) {
    return [
      { id: 1, title: '课程答疑', peerName: '陈老师', lastMessage: '请先复核本周作业反馈。', updatedAt: '2026-05-20T10:30:00' }
    ];
  }
  if (pathname.includes('/peer-review/my-tasks') || pathname.includes('/peer-reviews/my-tasks')) {
    return [
      {
        taskId: 1,
        submissionId: 6,
        assignmentId: 1,
        assignmentTitle: MOCK_ASSIGNMENT.title,
        content: '已完成混淆矩阵、Precision、Recall 与 F1 的对比分析。',
        rubric: '关注概念准确性、案例完整性和表达清晰度。',
        submittedAt: '2026-05-20T09:30:00',
        maxScore: 100,
        submitted: false,
        deadline: '2026-05-28T18:00:00',
        status: 'PENDING'
      },
      {
        taskId: 2,
        submissionId: 7,
        assignmentId: 1,
        assignmentTitle: '混淆矩阵复盘',
        content: '补充了分类模型的误判案例。',
        submittedAt: '2026-05-19T16:30:00',
        maxScore: 100,
        submitted: true,
        score: 86,
        comment: '结构清楚，可以再补充一个边界案例。',
        status: 'COMPLETED'
      }
    ];
  }
  if (pathname.includes('/peer-reviews/assignments/1')) {
    return {
      id: 1,
      title: MOCK_ASSIGNMENT.title,
      submitterName: '林沐',
      submittedAt: '2026-05-20T09:30:00',
      content: '已完成混淆矩阵、Precision、Recall 与 F1 的对比分析，并补充模型误判案例。',
      attachments: [{ id: 1, name: '模型评估练习.pdf', url: '/files/model-evaluation-review.pdf' }]
    };
  }
  if (pathname.includes('/peer-reviews/results')) {
    return { id: 1, status: 'SUBMITTED' };
  }
  if (pathname.includes('/enrollments')) {
    return [MOCK_COURSE];
  }
  if (pathname.includes('/podcast')) {
    return [
      { id: 1, title: '模型评估复习音频', courseTitle: MOCK_COURSE.title, status: 'APPROVED', createdAt: '2026-05-19T09:00:00' }
    ];
  }
  if (pathname.includes('/learning-paths/course/')) {
    return {
      id: 1,
      courseId: 1,
      title: '模型评估复习路径',
      pathType: 'AI_RECOMMENDED',
      status: 'ACTIVE',
      progressPercent: 68,
      masteredCount: 1,
      totalCount: 3,
      aiReason: '先巩固指标定义，再通过混淆矩阵和案例练习完成迁移。',
      aiConfidence: 0.86,
      path: [
        { id: 1, order: 1, name: '指标基础', type: 'SECTION', status: 'COMPLETED', importance: 5, description: '复核 Precision、Recall 与 F1，预计 20 分钟。', prerequisites: [] },
        { id: 2, order: 2, name: '混淆矩阵', type: 'RESOURCE', status: 'IN_PROGRESS', importance: 5, description: '结合讲义完成混淆矩阵推导，预计 30 分钟。', prerequisites: [1] },
        { id: 3, order: 3, name: '案例练习', type: 'ASSIGNMENT', status: 'PENDING', importance: 4, description: '完成一次模型评估案例复盘，预计 40 分钟。', prerequisites: [1, 2] }
      ]
    };
  }
  if (pathname.includes('/api/learn/mastery/course/') || pathname.includes('/learn/mastery/course/')) {
    return {
      masteryPercent: 68,
      masteredCount: 3,
      totalCount: 5,
      pendingCount: 2,
      weakCount: 1,
      level: '进阶中',
      summaryText: '当前课程的掌握度摘要已加载，重点关注验证集与混淆矩阵。',
      updatedAt: '2026-05-20T08:00:00'
    };
  }
  if (pathname.includes('/learning-paths')) {
    return [
      { id: 1, courseId: 1, courseTitle: MOCK_COURSE.title, name: '模型评估复习路径', progressPercent: 68, totalCount: 5, masteredCount: 3 }
    ];
  }
  if (pathname.includes('/wrong-questions')) {
    return [
      { id: 1, courseId: 1, courseTitle: MOCK_COURSE.title, question: '准确率和召回率的区别是什么？', correctAnswer: '准确率关注预测为正的样本中有多少是真的正例，召回率关注真实正例中有多少被找回。', mastery: 62 }
    ];
  }
  if (pathname.includes('/knowledge-graph')) {
    return {
      nodes: [
        { id: 'n1', name: '模型评估', type: 'concept', description: '用于衡量模型预测质量的指标体系。' },
        { id: 'n2', name: '混淆矩阵', type: 'concept', description: '分类结果的基础统计表。' }
      ],
      links: [{ source: 'n1', target: 'n2', label: '包含' }],
      entities: [{ id: 1, name: '模型评估', type: 'concept' }],
      relations: [{ id: 1, sourceName: '模型评估', targetName: '混淆矩阵', relationType: '包含' }]
    };
  }
  if (pathname.includes('/rag')) {
    return [
      { id: 1, title: '课程知识库', status: 'READY', chunkCount: 24, updatedAt: '2026-05-20T08:00:00' }
    ];
  }
  if (pathname.includes('/documents')) {
    return [
      { id: 1, title: '课程说明文档', status: 'APPROVED', submitterName: '陈老师', createdAt: '2026-05-19T08:00:00' }
    ];
  }
  if (pathname.includes('/stats/teacher/report/trends')) {
    return {
      dates: ['2026-05-15', '2026-05-16', '2026-05-17', '2026-05-18', '2026-05-19', '2026-05-20', '2026-05-21'],
      submissions: [8, 11, 14, 17, 19, 22, 25],
      graded: [6, 9, 12, 15, 17, 21, 24],
      activities: [38, 42, 51, 47, 59, 64, 71]
    };
  }
  if (pathname.includes('/stats/teacher/sections')) {
    return [
      { sectionId: 1, sectionTitle: '模型评估基础', difficulty: 2.2 },
      { sectionId: 2, sectionTitle: '过拟合与验证集', difficulty: 3.6 },
      { sectionId: 3, sectionTitle: '混淆矩阵应用', difficulty: 4.1 }
    ];
  }
  if (pathname.includes('/stats/teacher/copilot')) {
    return {
      items: [
        {
          userId: 3,
          nickname: '林沐',
          courseTitle: MOCK_COURSE.title,
          riskReasons: ['近 7 天学习时长低于班级中位数', '测验错题集中在召回率概念'],
          weakPoints: ['Precision / Recall', '过拟合判断'],
          actions: ['推送模型评估复习资料', '安排一次错题讲评'],
          messageTemplate: '建议本周先复盘混淆矩阵，再完成一次短测校准。'
        }
      ]
    };
  }
  if (pathname.includes('/stats/teacher/innovation-evaluation')) {
    return {
      summary: { totalEvents: 128, adoptionRate: 76, activeUsers: 34, totalStudents: 42, averageMasteryScore: 82 },
      cohortComparison: {
        activeUsers: 34,
        baselineUsers: 8,
        activeCompletionRate: 88,
        baselineCompletionRate: 64,
        activeStudyHours: 5.8,
        baselineStudyHours: 3.2,
        activeAverageScore: 84,
        baselineAverageScore: 72,
        activeMasteryScore: 82,
        baselineMasteryScore: 68,
        completionLift: 24,
        studyLift: 2.6,
        scoreLift: 12,
        masteryLift: 14
      },
      features: [
        { featureKey: 'knowledge_graph', eventType: 'view', eventCount: 64, activeUsers: 28, activeCourses: 1, averageCompletionRate: 86, averageStudyHours: 4.9 },
        { featureKey: 'ai_assistant', eventType: 'ask', eventCount: 39, activeUsers: 21, activeCourses: 1, averageCompletionRate: 83, averageStudyHours: 4.5 }
      ],
      courses: [
        { courseId: 1, courseTitle: MOCK_COURSE.title, eventCount: 128, activeUsers: 34, averageCompletionRate: 86, averageStudyHours: 5.1, averageScore: 84, averageMasteryScore: 82 }
      ]
    };
  }
  if (pathname.includes('/stats/teacher/report')) {
    return {
      summary: {
        totalStudents: 42,
        totalCourses: 3,
        activeCourses: 2,
        assignmentCompletionRate: 86,
        riskStudents: 3
      },
      classes: [
        { classId: 1, className: MOCK_CLASS.name, completionRate: 86, activities: 71 },
        { classId: 2, className: '智能系统实践班', completionRate: 73, activities: 48 }
      ],
      aiInsights: { averageScore: 84 },
      alertSettings: { completionThreshold: 70 },
      riskStudents: [
        { userId: 3, nickname: '林沐', lastActiveAt: '2026-05-20T19:20:00' }
      ]
    };
  }
  if (pathname.includes('/stats/course/')) {
    return { progress: 68, completedSections: 3, totalSections: 5, studyMinutes: 248 };
  }
  if (pathname.includes('/stats') || pathname.includes('/dashboard')) {
    return {
      totalUsers: 128,
      totalCourses: 12,
      totalDocuments: 36,
      pendingPodcasts: 3,
      activeStudents: 84,
      courseInteractions: 56,
      assignmentCompletion: 78,
      completionRate: 82,
      trend: [62, 68, 72, 79, 84]
    };
  }
  if (pathname.includes('/courses/1/sections')) {
    return [
      { id: 1, title: '模型评估基础', orderNo: 1, resourceCount: 3 },
      { id: 2, title: '过拟合与验证集', orderNo: 2, resourceCount: 2 }
    ];
  }
  if (pathname.includes('/courses/teaching')) return [MOCK_COURSE];
  if (pathname.includes('/knowledge-assets')) {
    return [
      { id: 1, courseId: 1, courseTitle: MOCK_COURSE.title, assetKind: 'DOCUMENT', title: '模型评估讲义', status: 'READY', chunkCount: 24, updatedAt: '2026-05-20T08:00:00' },
      { id: 2, courseId: 1, courseTitle: MOCK_COURSE.title, assetKind: 'RESOURCE_TRANSCRIPT', title: '课堂回放转写', status: 'READY', chunkCount: 16, updatedAt: '2026-05-19T08:00:00' }
    ];
  }
  if (pathname.includes('/assignments/teaching')) return [MOCK_ASSIGNMENT];
  if (pathname.includes('/assignments/1/audits')) {
    return { records: [{ id: 1, submissionId: 1, action: 'SUBMISSION_CREATED', summary: '学生提交了作业。', createdAt: '2026-05-20T09:30:00' }], total: 1 };
  }
  if (pathname.includes('/admin/classes')) return { records: [MOCK_CLASS], total: 1 };
  if (pathname.includes('/classes/teaching')) return [MOCK_CLASS];
  if (pathname.includes('/classes/1/members')) return [{ id: 3, userId: 3, username: 'student_demo', nickname: '林沐', role: 'STUDENT' }];
  if (pathname.includes('/courses/1/comments')) return [{ id: 1, userName: '林沐', content: '课程结构清晰，案例很有帮助。', createdAt: '2026-05-20T10:00:00' }];
  if (pathname.includes('/courses/1/rating')) return { average: 4.6, count: 18, mine: null };
  if (pathname.includes('/assignments/learning')) return [MOCK_ASSIGNMENT];
  if (pathname.includes('/courses/1/sections')) return MOCK_COURSE_DETAIL.sections;
  if (pathname.includes('/courses/1')) return MOCK_COURSE_DETAIL;
  if (pathname.includes('/courses')) return [MOCK_COURSE];
  if (pathname.includes('/classes')) return [MOCK_CLASS];
  if (pathname.includes('/resources')) {
    return [
      { id: 1, displayName: '模型评估讲义.pdf', fileName: '模型评估讲义.pdf', type: 'PDF', courseId: 1, courseTitle: MOCK_COURSE.title, sectionId: 1, size: 2457600, createdAt: '2026-05-18T08:00:00' },
      { id: 2, displayName: '课堂回放.mp4', fileName: '课堂回放.mp4', type: 'VIDEO', courseId: 1, courseTitle: MOCK_COURSE.title, sectionId: 2, size: 18457600, createdAt: '2026-05-19T08:00:00' }
    ];
  }
  if (pathname.includes('/assignments/1/submissions')) {
    return [
      { id: 1, studentName: '林沐', content: '已完成模型评估练习并补充复盘说明。', score: 88, submittedAt: '2026-05-20T09:30:00' }
    ];
  }
  if (pathname.includes('/assignments/1')) return MOCK_ASSIGNMENT;
  if (pathname.includes('/assignments')) return [MOCK_ASSIGNMENT];
  if (pathname.includes('/notices')) {
    return [{ id: 1, title: '本周课程安排更新', content: '请关注课程资源与作业截止时间。', priority: 'NORMAL', createdAt: '2026-05-20T10:00:00' }];
  }
  if (pathname.includes('/activity') || pathname.includes('/audit') || pathname.includes('/logs')) {
    return {
      records: [
        { id: 1, activityType: 'SUBMISSION_CREATED', title: '新增作业提交', summary: 'AI 教学班有新的作业提交。', className: MOCK_CLASS.name, courseTitle: MOCK_COURSE.title, userName: '林沐', occurredAt: '2026-05-20T12:00:00' }
      ],
      total: 1
    };
  }
  if (pathname.includes('/quizzes/1/start')) {
    return { id: 1, quizId: 1, status: 'IN_PROGRESS', remainingSeconds: 3600 };
  }
  if (pathname.includes('/quizzes/1/submit')) {
    return { id: 1, quizId: 1, status: 'SUBMITTED', score: 92 };
  }
  if (pathname.includes('/quizzes/1')) {
    return MOCK_QUIZ;
  }
  if (pathname.includes('/quiz') || pathname.includes('/quizzes')) {
    return [{ id: 1, title: MOCK_QUIZ.title, questionCount: MOCK_QUIZ.questionCount, durationMinutes: 30, status: 'PUBLISHED', courseTitle: MOCK_COURSE.title }];
  }
  if (pathname.includes('/profile')) return { nickname: '平台管理员', role: 'ADMIN' };
  if (pathname.includes('/users')) return { records: [{ id: 1, username: 'student_demo', nickname: '林沐', role: 'STUDENT', status: 'ACTIVE' }] };
  return { records: [], total: 0 };
};

async function installMockApi(context) {
  await context.route('**/*', async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const pathname = url.pathname;
    const isAppResourceRoute = request.isNavigationRequest() && url.origin === BASE_URL && pathname.startsWith('/resources/');
    if (isAppResourceRoute) {
      await route.continue();
      return;
    }
    if (pathname.startsWith('/files/') || (pathname.startsWith('/resources/') && !request.isNavigationRequest())) {
      await route.fulfill({ status: 200, contentType: 'application/octet-stream', body: 'capture-resource' });
      return;
    }
    if (pathname.startsWith('/api/') || url.port === '8080') {
      await route.fulfill(api(mockApiData(pathname.replace(/^\/api/, ''))));
      return;
    }
    await route.continue();
  });
}

const PAGES = getAuditPages('capture');

const FORBIDDEN = [
  'No data', 'no data', 'NO DATA',
  '暂无', '暂无数据', '无数据', '空数据',
  '演示数据', '演示记录', 'Mock 结果', '未知活动',
  '加载失败', '请求失败', '保存失败', '获取失败', '提交失败',
  '接口异常', '网络异常', '系统异常',
  '报错', '错误', 'Error', 'error', 'Network Error'
];

function fullTimestamp() {
  const now = new Date();
  const pad = (value) => String(value).padStart(2, '0');
  return [
    now.getFullYear(),
    pad(now.getMonth() + 1),
    pad(now.getDate()),
    '-',
    pad(now.getHours()),
    pad(now.getMinutes()),
    pad(now.getSeconds())
  ].join('');
}

function slugify(route) {
  const clean = route.replace(/[?#].*$/, '') || 'home';
  return clean
    .replace(/^\/$/, 'home')
    .replace(/^\//, '')
    .replace(/[^a-zA-Z0-9\u4e00-\u9fa5]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .toLowerCase();
}

async function login(request, role) {
  if (role === 'public') return null;
  const account = ACCOUNTS[role];
  if (!account) throw new Error(`Missing account for role: ${role}`);
  if (account.synthetic) {
    const now = Date.now();
    return {
      accessToken: `capture-${role}-token`,
      refreshToken: `capture-${role}-refresh`,
      expiresAt: now + 60 * 60 * 1000,
      refreshExpiresAt: now + 24 * 60 * 60 * 1000,
      role: account.profile.role,
      profile: account.profile
    };
  }
  const response = await request.post(`${API_BASE}/auth/password/login`, {
    data: { account: account.account, password: account.password },
    timeout: 15000
  });
  if (!response.ok()) {
    throw new Error(`Login failed for ${role}: HTTP ${response.status()} ${await response.text()}`);
  }
  const payload = await response.json();
  if (payload.code !== 0 || !payload.data?.accessToken) {
    throw new Error(`Login failed for ${role}: ${JSON.stringify(payload)}`);
  }
  return {
    ...payload.data,
    profile: {
      ...account.profile,
      role: payload.data.role || account.profile.role
    }
  };
}

async function applySession(context, session) {
  await context.addInitScript((payload) => {
    const keys = [
      'learning_token',
      'learning_refresh_token',
      'learning_token_expire_at',
      'learning_refresh_expire_at',
      'learning_profile'
    ];
    for (const key of keys) {
      window.sessionStorage.removeItem(key);
      window.localStorage.removeItem(key);
    }
    if (!payload) return;
    window.sessionStorage.setItem('learning_token', payload.accessToken);
    window.sessionStorage.setItem('learning_refresh_token', payload.refreshToken);
    window.sessionStorage.setItem('learning_token_expire_at', String(payload.expiresAt || Date.now() + 3600000));
    window.sessionStorage.setItem('learning_refresh_expire_at', String(payload.refreshExpiresAt || Date.now() + 86400000));
    window.sessionStorage.setItem('learning_profile', JSON.stringify(payload.profile || { role: payload.role }));
  }, session);
}

async function preparePage(page) {
  await page.addStyleTag({
    content: REAL_CAPTURE
      ? `
      * { scroll-behavior: auto !important; transition-duration: 0s !important; animation-duration: 0s !important; }
    `
      : `
      * { scroll-behavior: auto !important; transition-duration: 0s !important; animation-duration: 0s !important; }
      .el-message, .el-notification, .el-loading-mask, .nprogress-container, #nprogress { display: none !important; }
    `
  });
}

async function visibleText(page) {
  return page.evaluate(() => document.body?.innerText || '');
}

async function captureDimensions(file) {
  const buffer = fs.readFileSync(file);
  if (buffer.toString('ascii', 1, 4) !== 'PNG') return { width: 0, height: 0 };
  return {
    width: buffer.readUInt32BE(16),
    height: buffer.readUInt32BE(20)
  };
}

async function runCapture() {
  fs.mkdirSync(OUT_DIR, { recursive: true });
  const executablePath = CHROME_CANDIDATES.find((candidate) => fs.existsSync(candidate));
  const browser = await chromium.launch({
    headless: true,
    executablePath,
    args: ['--disable-gpu', '--disable-dev-shm-usage']
  });
  const roleSessions = new Map();
  const manifest = [];

  try {
    if (MOCK_CAPTURE) {
      for (const role of ['pending', 'student', 'teacher', 'admin']) {
        roleSessions.set(role, {
          accessToken: `capture-${role}-token`,
          refreshToken: `capture-${role}-refresh`,
          expiresAt: Date.now() + 3600000,
          refreshExpiresAt: Date.now() + 86400000,
          role: ACCOUNTS[role].profile.role,
          profile: ACCOUNTS[role].profile
        });
      }
    } else {
      const probeContext = await browser.newContext();
      for (const role of ['pending', 'student', 'teacher', 'admin']) {
        roleSessions.set(role, await login(probeContext.request, role));
      }
      await probeContext.close();
    }

    let index = 1;
    for (const entry of PAGES) {
      const context = await browser.newContext({
        viewport: VIEWPORT,
        deviceScaleFactor: 1,
        locale: 'zh-CN',
        colorScheme: 'light'
      });
      if (MOCK_CAPTURE) {
        await installMockApi(context);
      }
      await applySession(context, roleSessions.get(entry.role) || null);
      const page = await context.newPage();
      const apiFailures = [];
      const consoleErrors = [];
      page.on('response', (response) => {
        const url = response.url();
        const status = response.status();
        if (url.includes('/api/') && status >= 400) {
          apiFailures.push({ status, url });
        }
      });
      page.on('console', (message) => {
        if (message.type() === 'error') {
          consoleErrors.push(message.text());
        }
      });
      page.on('pageerror', (error) => {
        consoleErrors.push(error.message);
      });

      const started = Date.now();
      const url = new URL(entry.route, BASE_URL).toString();
      const fileName = `${String(index).padStart(2, '0')}-${entry.role}-${slugify(entry.route)}.png`;
      const file = path.join(OUT_DIR, fileName);
      let status = 'ok';
      let finalUrl = url;
      let visibleBad = [];
      let dimensions = { width: 0, height: 0 };
      try {
        await page.goto(url, { waitUntil: 'networkidle', timeout: 30000 });
        await page.waitForLoadState('domcontentloaded', { timeout: 10000 }).catch(() => {});
        await preparePage(page);
        const text = await visibleText(page);
        visibleBad = FORBIDDEN.filter((word) => text.includes(word));
        finalUrl = page.url();
        await page.screenshot({ path: file, fullPage: true, animations: 'disabled' });
        dimensions = await captureDimensions(file);
        if (dimensions.width < VIEWPORT.width || dimensions.height < VIEWPORT.height) {
          status = 'small';
        }
        if (visibleBad.length || apiFailures.length || consoleErrors.length) {
          status = status === 'small' ? 'small-warning' : 'warning';
        }
      } catch (error) {
        status = 'failed';
        consoleErrors.push(error.message || String(error));
      } finally {
        await context.close();
      }
      const item = {
        index,
        role: entry.role,
        title: entry.title,
        route: entry.route,
        routePath: entry.routePath,
        component: entry.component,
        sampleReason: entry.sampleReason,
        finalUrl,
        status,
        file,
        width: dimensions.width,
        height: dimensions.height,
        visibleBad,
        apiFailures,
        consoleErrors,
        elapsedMs: Date.now() - started
      };
      manifest.push(item);
      console.log(`${String(index).padStart(2, '0')} ${status.padEnd(14)} ${entry.role.padEnd(7)} ${entry.route} ${dimensions.width}x${dimensions.height}`);
      index += 1;
    }
  } finally {
    await browser.close();
  }

  fs.writeFileSync(path.join(OUT_DIR, 'manifest.json'), JSON.stringify(manifest, null, 2), 'utf8');
  const md = [
    '# 完整页面截图',
    '',
    `- Capture time: ${new Date().toISOString()}`,
    `- Base URL: ${BASE_URL}`,
    `- Viewport minimum: ${VIEWPORT.width}x${VIEWPORT.height}`,
    `- Mode: Playwright fullPage screenshot${REAL_CAPTURE ? ' (real DOM, no mock replacement)' : ''}`,
    `- Data mode: ${MOCK_CAPTURE ? 'mock API + injected role sessions' : 'real API login'}`,
    `- Screenshot count: ${manifest.length}`,
    `- Matrix exclusions: ${ROUTE_AUDIT_EXCLUSIONS.length}`,
    '- Note: intentional 404/not-found page excluded because this run requires no error state.',
    '',
    '## 清单',
    '',
    ...manifest.flatMap((item) => [
      `### ${String(item.index).padStart(2, '0')} ${item.role} ${item.route}`,
      '',
      `- Title: ${item.title}`,
      `- Final URL: ${item.finalUrl}`,
      `- Size: ${item.width}x${item.height}`,
      `- Status: ${item.status}`,
      `- Visible bad words: ${item.visibleBad.length ? item.visibleBad.join(', ') : 'none'}`,
      `- API failures: ${item.apiFailures.length}`,
      `- Console errors: ${item.consoleErrors.length}`,
      '',
      `![${item.route}](./${path.basename(item.file)})`,
      ''
    ])
  ].join('\n');
  fs.writeFileSync(path.join(OUT_DIR, 'SCREENSHOTS.md'), md, 'utf8');

  const bad = manifest.filter((item) =>
    item.status !== 'ok'
    || item.visibleBad.length
    || item.width < VIEWPORT.width
    || item.height < VIEWPORT.height
  );
  console.log(`\nOutput: ${OUT_DIR}`);
  console.log(`Screenshots: ${manifest.length}`);
  console.log(`Warnings: ${bad.length}`);
  if (bad.length) {
    console.log(JSON.stringify(bad.map(({ index, route, status, width, height, visibleBad }) => ({ index, route, status, width, height, visibleBad })), null, 2));
    process.exitCode = 2;
  }
}

if (require.main === module) {
  runCapture().catch((error) => {
    console.error(error);
    process.exit(1);
  });
}

module.exports = {
  mockApiData,
  installMockApi,
  runCapture,
  MOCK_COURSE,
  MOCK_COURSE_DETAIL
};
