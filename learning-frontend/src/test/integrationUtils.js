/**
 * 集成测试工具集
 * 用于E2E流程测试的辅助函数
 */

/**
 * 模拟API响应
 */
export class MockApiClient {
  constructor() {
    this.responses = new Map();
    this.calls = [];
  }

  /**
   * 注册模拟响应
   */
  mock(method, url, response, options = {}) {
    const key = `${method.toUpperCase()}:${url}`;
    this.responses.set(key, {
      response,
      delay: options.delay || 0,
      status: options.status || 200,
      times: options.times || Infinity,
    });
    return this;
  }

  /**
   * 执行请求
   */
  async request(method, url, data) {
    const key = `${method.toUpperCase()}:${url}`;
    this.calls.push({ method, url, data, timestamp: Date.now() });

    const mock = this.responses.get(key);
    if (!mock) {
      throw new Error(`No mock found for ${key}`);
    }

    if (mock.delay > 0) {
      await new Promise((r) => setTimeout(r, mock.delay));
    }

    if (mock.times !== Infinity) {
      mock.times--;
      if (mock.times <= 0) {
        this.responses.delete(key);
      }
    }

    if (mock.status >= 400) {
      throw { response: { status: mock.status, data: mock.response } };
    }

    return { data: mock.response, status: mock.status };
  }

  get(url) {
    return this.request("GET", url);
  }
  post(url, data) {
    return this.request("POST", url, data);
  }
  put(url, data) {
    return this.request("PUT", url, data);
  }
  delete(url) {
    return this.request("DELETE", url);
  }

  /**
   * 获取调用记录
   */
  getCalls(filter = {}) {
    return this.calls.filter((call) => {
      if (
        filter.method &&
        call.method.toUpperCase() !== filter.method.toUpperCase()
      )
        return false;
      if (filter.url && !call.url.includes(filter.url)) return false;
      return true;
    });
  }

  /**
   * 清空
   */
  reset() {
    this.responses.clear();
    this.calls = [];
  }
}

/**
 * 用户操作模拟器
 */
export class UserSimulator {
  constructor(apiClient) {
    this.api = apiClient;
    this.currentUser = null;
    this.token = null;
  }

  /**
   * 模拟登录
   */
  async login(username, password) {
    const result = await this.api.post("/api/auth/password/login", {
      username,
      password,
    });
    this.currentUser = result.data.user;
    this.token = result.data.token;
    return result.data;
  }

  /**
   * 模拟选课
   */
  async enrollCourse(courseId) {
    if (!this.currentUser) throw new Error("User not logged in");
    return this.api.post(`/api/enroll/${courseId}`);
  }

  /**
   * 模拟学习章节
   */
  async studySection(sectionId, duration) {
    if (!this.currentUser) throw new Error("User not logged in");
    return this.api.post("/api/study-sessions", {
      userId: this.currentUser.id,
      sectionId,
      duration,
    });
  }

  /**
   * 模拟提交作业
   */
  async submitAssignment(assignmentId, content) {
    if (!this.currentUser) throw new Error("User not logged in");
    return this.api.post("/api/submissions", {
      userId: this.currentUser.id,
      assignmentId,
      content,
    });
  }

  /**
   * 登出
   */
  logout() {
    this.currentUser = null;
    this.token = null;
  }
}

/**
 * 测试数据生成器
 */
export const generateTestData = {
  user: (overrides = {}) => ({
    id: Math.random().toString(36).substring(7),
    username: `user_${Date.now()}`,
    email: `test${Date.now()}@example.com`,
    role: "STUDENT",
    createdAt: new Date().toISOString(),
    ...overrides,
  }),

  course: (overrides = {}) => ({
    id: Math.random().toString(36).substring(7),
    name: `Test Course ${Date.now()}`,
    description: "Test course description",
    teacherId: "teacher1",
    status: "ACTIVE",
    createdAt: new Date().toISOString(),
    ...overrides,
  }),

  section: (courseId, overrides = {}) => ({
    id: Math.random().toString(36).substring(7),
    courseId,
    title: `Section ${Date.now()}`,
    content: "Test content",
    orderIndex: 1,
    ...overrides,
  }),

  assignment: (courseId, overrides = {}) => ({
    id: Math.random().toString(36).substring(7),
    courseId,
    title: `Assignment ${Date.now()}`,
    description: "Test assignment",
    dueDate: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString(),
    ...overrides,
  }),

  submission: (assignmentId, userId, overrides = {}) => ({
    id: Math.random().toString(36).substring(7),
    assignmentId,
    userId,
    content: "Test submission content",
    submittedAt: new Date().toISOString(),
    score: null,
    ...overrides,
  }),
};

/**
 * 断言辅助函数
 */
export const assertions = {
  /**
   * 断言API被调用了指定次数
   */
  apiCalledTimes: (apiClient, method, url, times) => {
    const calls = apiClient.getCalls({ method, url });
    if (calls.length !== times) {
      throw new Error(
        `Expected ${method} ${url} to be called ${times} times, but was called ${calls.length} times`,
      );
    }
    return true;
  },

  /**
   * 断言API被调用时带有特定数据
   */
  apiCalledWith: (apiClient, method, url, expectedData) => {
    const calls = apiClient.getCalls({ method, url });
    const matchingCall = calls.find(
      (call) => JSON.stringify(call.data) === JSON.stringify(expectedData),
    );
    if (!matchingCall) {
      throw new Error(
        `Expected ${method} ${url} to be called with ${JSON.stringify(expectedData)}`,
      );
    }
    return true;
  },

  /**
   * 断言响应包含特定字段
   */
  responseContains: (response, fields) => {
    for (const field of fields) {
      if (!(field in response)) {
        throw new Error(`Expected response to contain field '${field}'`);
      }
    }
    return true;
  },
};

export default {
  MockApiClient,
  UserSimulator,
  generateTestData,
  assertions,
};
