/**
 * E2E集成测试
 * 测试关键用户流程
 */
import { describe, it, expect, beforeEach, afterEach } from "vitest";
import {
  MockApiClient,
  UserSimulator,
  generateTestData,
  assertions,
} from "./integrationUtils";

describe("Integration Tests", () => {
  let api;
  let user;

  beforeEach(() => {
    api = new MockApiClient();
    user = new UserSimulator(api);
  });

  afterEach(() => {
    api.reset();
    user.logout();
  });

  describe("User Registration and Login Flow", () => {
    it("should complete login flow", async () => {
      const testUser = generateTestData.user({ role: "STUDENT" });

      api.mock("POST", "/api/auth/password/login", {
        user: testUser,
        token: "mock-jwt-token",
      });

      const result = await user.login("testuser", "password123");

      expect(result.user).toBeDefined();
      expect(result.token).toBe("mock-jwt-token");
      expect(user.currentUser).toEqual(testUser);
    });

    it("should handle login failure", async () => {
      api.mock(
        "POST",
        "/api/auth/password/login",
        { message: "Invalid credentials" },
        { status: 401 },
      );

      await expect(user.login("wrong", "password")).rejects.toThrow();
    });
  });

  describe("Course Enrollment Flow", () => {
    beforeEach(async () => {
      const testUser = generateTestData.user();
      api.mock("POST", "/api/auth/password/login", {
        user: testUser,
        token: "token",
      });
      await user.login("testuser", "password");
    });

    it("should enroll in a course", async () => {
      const course = generateTestData.course();

      api.mock("POST", `/api/enroll/${course.id}`, {
        success: true,
        enrollment: { courseId: course.id, status: "ENROLLED" },
      });

      const result = await user.enrollCourse(course.id);

      expect(result.data.success).toBe(true);
      expect(result.data.enrollment.status).toBe("ENROLLED");
    });

    it("should fail enrollment without login", async () => {
      user.logout();
      const course = generateTestData.course();

      await expect(user.enrollCourse(course.id)).rejects.toThrow(
        "User not logged in",
      );
    });
  });

  describe("Study Session Flow", () => {
    beforeEach(async () => {
      const testUser = generateTestData.user();
      api.mock("POST", "/api/auth/password/login", {
        user: testUser,
        token: "token",
      });
      await user.login("student", "password");
    });

    it("should record study session", async () => {
      const section = generateTestData.section("course1");

      api.mock("POST", "/api/study-sessions", {
        success: true,
        record: {
          sectionId: section.id,
          duration: 30,
          completedAt: new Date().toISOString(),
        },
      });

      const result = await user.studySection(section.id, 30);

      expect(result.data.success).toBe(true);
      expect(result.data.record.duration).toBe(30);
    });

    it("should track multiple study sessions", async () => {
      api.mock("POST", "/api/study-sessions", { success: true, record: {} });

      await user.studySection("section1", 15);
      await user.studySection("section2", 20);
      await user.studySection("section3", 25);

      const calls = api.getCalls({
        method: "POST",
        url: "/api/study-sessions",
      });
      expect(calls).toHaveLength(3);
    });
  });

  describe("Assignment Submission Flow", () => {
    beforeEach(async () => {
      const testUser = generateTestData.user();
      api.mock("POST", "/api/auth/password/login", {
        user: testUser,
        token: "token",
      });
      await user.login("student", "password");
    });

    it("should submit assignment", async () => {
      const assignment = generateTestData.assignment("course1");

      api.mock("POST", "/api/submissions", {
        success: true,
        submission: {
          id: "sub1",
          assignmentId: assignment.id,
          submittedAt: new Date().toISOString(),
        },
      });

      const result = await user.submitAssignment(
        assignment.id,
        "My answer content",
      );

      expect(result.data.success).toBe(true);
      expect(result.data.submission.assignmentId).toBe(assignment.id);
    });

    it("should include correct data in submission", async () => {
      const assignment = generateTestData.assignment("course1");

      api.mock("POST", "/api/submissions", { success: true });

      await user.submitAssignment(assignment.id, "Test content");

      const calls = api.getCalls({ method: "POST", url: "/api/submissions" });
      expect(calls[0].data.content).toBe("Test content");
    });
  });

  describe("AI Learning Path Flow", () => {
    beforeEach(async () => {
      const testUser = generateTestData.user();
      api.mock("POST", "/api/auth/password/login", {
        user: testUser,
        token: "token",
      });
      await user.login("student", "password");
    });

    it("should fetch learning path recommendations", async () => {
      api.mock("GET", "/api/learning-paths/course/1", {
        path: [
          { nodeId: 1, title: "Introduction", status: "completed" },
          { nodeId: 2, title: "Basics", status: "current" },
          { nodeId: 3, title: "Advanced", status: "locked" },
        ],
        estimatedTime: 120,
      });

      const result = await api.get("/api/learning-paths/course/1");

      expect(result.data.path).toHaveLength(3);
      expect(result.data.estimatedTime).toBe(120);
    });
  });

  describe("Dashboard Analytics Flow", () => {
    beforeEach(async () => {
      const teacher = generateTestData.user({ role: "TEACHER" });
      api.mock("POST", "/api/auth/password/login", {
        user: teacher,
        token: "token",
      });
      await user.login("teacher", "password");
    });

    it("should fetch dashboard overview", async () => {
      api.mock("GET", "/api/stats/teacher/dashboard", {
        totalStudents: 50,
        activeStudents: 40,
        avgProgress: 68,
        completionRate: 45,
      });

      const result = await api.get("/api/stats/teacher/dashboard");

      expect(result.data.totalStudents).toBe(50);
      expect(result.data.avgProgress).toBe(68);
    });

    it("should fetch activity trends", async () => {
      api.mock(
        "GET",
        "/api/stats/teacher/report/trends?start=2024-01-01&end=2024-01-07",
        {
          trends: [
            { date: "2024-01-01", activeUsers: 30, studyMinutes: 500 },
            { date: "2024-01-02", activeUsers: 35, studyMinutes: 600 },
          ],
        },
      );

      const result = await api.get(
        "/api/stats/teacher/report/trends?start=2024-01-01&end=2024-01-07",
      );

      expect(result.data.trends).toHaveLength(2);
    });
  });
});

describe("Test Utilities", () => {
  describe("generateTestData", () => {
    it("should generate unique user data", () => {
      const user1 = generateTestData.user({ username: "user_a" });
      const user2 = generateTestData.user({ username: "user_b" });

      expect(user1.id).not.toBe(user2.id);
      expect(user1.username).not.toBe(user2.username);
    });

    it("should allow overrides", () => {
      const user = generateTestData.user({ role: "ADMIN", username: "admin" });

      expect(user.role).toBe("ADMIN");
      expect(user.username).toBe("admin");
    });

    it("should generate course with sections", () => {
      const course = generateTestData.course();
      const section = generateTestData.section(course.id);

      expect(section.courseId).toBe(course.id);
    });
  });

  describe("assertions", () => {
    it("should validate API call count", () => {
      const api = new MockApiClient();
      api.calls = [
        { method: "GET", url: "/api/test" },
        { method: "GET", url: "/api/test" },
      ];

      expect(() =>
        assertions.apiCalledTimes(api, "GET", "/api/test", 2),
      ).not.toThrow();
      expect(() =>
        assertions.apiCalledTimes(api, "GET", "/api/test", 3),
      ).toThrow();
    });

    it("should validate response fields", () => {
      const response = { id: 1, name: "test", email: "test@test.com" };

      expect(() =>
        assertions.responseContains(response, ["id", "name"]),
      ).not.toThrow();
      expect(() =>
        assertions.responseContains(response, ["missing"]),
      ).toThrow();
    });
  });
});
