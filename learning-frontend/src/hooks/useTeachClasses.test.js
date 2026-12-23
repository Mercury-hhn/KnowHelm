vi.mock("../store/auth", () => ({
  useAuthStore: () => ({
    profile: { id: 1 },
    accountRevision: 1,
    isAuthenticated: true,
  }),
}));
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest";
import { effectScope } from "vue";
import { useTeachClasses as createClasses } from "./useTeachClasses";
const scopes = [];
const useTeachClasses = () => {
  const scope = effectScope();
  scopes.push(scope);
  return scope.run(createClasses);
};
afterEach(() => {
  for (const scope of scopes.splice(0)) scope.stop();
});

// Mock dependencies
vi.mock("../api/http", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}));

vi.mock("../utils/notify", () => ({
  default: {
    success: vi.fn(),
    error: vi.fn(),
    warning: vi.fn(),
  },
}));

vi.mock("vue-i18n", () => ({
  useI18n: () => ({
    t: (key) => key,
  }),
}));

import http from "../api/http";
import notify from "../utils/notify";

describe("useTeachClasses", () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    vi.clearAllMocks();
  });

  describe("loadClasses", () => {
    it("should load classes successfully", async () => {
      const mockClasses = [
        { id: 1, name: "Class A", inviteCode: "ABC123" },
        { id: 2, name: "Class B", inviteCode: "DEF456" },
      ];

      http.get.mockResolvedValue({
        data: { data: mockClasses },
      });

      const { loadClasses, classList, classesLoading } = useTeachClasses();

      expect(classesLoading.value).toBe(false);

      await loadClasses();

      // 实际API路径是 /api/classes/teaching
      expect(http.get).toHaveBeenCalledWith("/api/classes/teaching");
      expect(classList.value).toHaveLength(2);
      expect(classList.value[0].name).toBe("Class A");
      expect(classesLoading.value).toBe(false);
    });

    it("should handle load error", async () => {
      const mockError = new Error("Network error");
      mockError.response = { data: { msg: "Failed to load" } };
      http.get.mockRejectedValue(mockError);

      const { loadClasses } = useTeachClasses();

      await expect(loadClasses()).rejects.toThrow();
      expect(notify.error).toHaveBeenCalled();
    });
  });

  describe("createClass", () => {
    it("should create class successfully", async () => {
      const newClass = {
        name: "New Class",
        description: "Test description",
      };

      http.post.mockResolvedValue({
        data: { data: { id: 3, ...newClass, inviteCode: "GHI789" } },
      });

      http.get.mockResolvedValue({
        data: { data: [] },
      });

      const { createClass } = useTeachClasses();
      const result = await createClass(newClass);

      // 实际实现不需要courseId
      expect(http.post).toHaveBeenCalledWith(
        "/api/classes",
        {
          name: "New Class",
          description: "Test description",
          teacherId: null,
        },
        {
          headers: {
            "Idempotency-Key": expect.stringMatching(/^[0-9a-f-]{36}$/),
          },
          signal: undefined,
          transformRequest: expect.arrayContaining([expect.any(Function)]),
        },
      );
      expect(result.id).toBe(3);
      expect(notify.success).toHaveBeenCalled();
    });

    it("should validate class name", async () => {
      const { createClass } = useTeachClasses();
      const result = await createClass({ name: "" });

      expect(result).toBeNull();
      expect(notify.warning).toHaveBeenCalled();
      expect(http.post).not.toHaveBeenCalled();
    });

    it("returns the confirmed class when the following list refresh fails", async () => {
      const created = { id: 31, name: "Confirmed class", inviteCode: "REAL31" };
      const refreshError = {
        response: { status: 500, data: { msg: "list unavailable" } },
      };
      http.post.mockResolvedValueOnce({ data: { data: created } });
      http.get.mockRejectedValue(refreshError);
      const { createClass, classCreating } = useTeachClasses();

      await expect(createClass({ name: created.name })).resolves.toEqual(
        created,
      );

      expect(classCreating.value).toBe(false);
      expect(refreshError.writeOutcomeUnknown).toBeUndefined();
      expect(notify.success).toHaveBeenCalledWith(
        "teach.messages.classes.createSuccess",
      );
      expect(notify.error).toHaveBeenCalledWith("list unavailable");
      expect(http.post).toHaveBeenCalledTimes(1);
      expect(http.get).toHaveBeenCalledTimes(1);
    });
  });

  describe("updateClass", () => {
    it("should update class successfully", async () => {
      http.put.mockResolvedValue({ data: { data: {} } });
      http.get.mockResolvedValue({ data: { data: [] } });

      const { updateClass } = useTeachClasses();
      await updateClass(1, { name: "Updated Class" });

      expect(http.put).toHaveBeenCalledWith(
        "/api/classes/1",
        expect.objectContaining({
          name: "Updated Class",
        }),
      );
      expect(notify.success).toHaveBeenCalled();
    });
  });

  describe("deleteClass", () => {
    it("should delete class successfully", async () => {
      http.delete.mockResolvedValue({ data: {} });
      http.get.mockResolvedValue({ data: { data: [] } });

      const { deleteClass } = useTeachClasses();
      await deleteClass(1);

      expect(http.delete).toHaveBeenCalledWith("/api/classes/1");
      expect(notify.success).toHaveBeenCalled();
    });
  });

  describe("loadClassMembers", () => {
    it("should load class members successfully", async () => {
      const mockMembers = [
        { userId: 1, nickname: "Student 1", role: "STUDENT" },
        { userId: 2, nickname: "Student 2", role: "STUDENT" },
      ];

      http.get.mockResolvedValue({
        data: { data: mockMembers },
      });

      // 实际函数名是 loadClassMembers 不是 loadMembers
      const { loadClassMembers } = useTeachClasses();
      const result = await loadClassMembers(1);

      expect(http.get).toHaveBeenCalledWith("/api/classes/1/members");
      expect(result).toHaveLength(2);
    });

    it("should handle empty member list", async () => {
      http.get.mockResolvedValue({
        data: { data: [] },
      });

      const { loadClassMembers } = useTeachClasses();
      const result = await loadClassMembers(1);

      expect(result).toHaveLength(0);
    });
  });

  describe("addClassMember", () => {
    it("should add class member successfully", async () => {
      http.post.mockResolvedValue({ data: {} });

      const { addClassMember } = useTeachClasses();
      const result = await addClassMember(1, 100, "STUDENT");

      expect(http.post).toHaveBeenCalledWith("/api/classes/1/members", {
        userId: 100,
        role: "STUDENT",
      });
      expect(result).toBe(true);
      expect(notify.success).toHaveBeenCalled();
    });
  });

  describe("removeClassMember", () => {
    it("should remove class member successfully", async () => {
      http.delete.mockResolvedValue({ data: {} });

      const { removeClassMember } = useTeachClasses();
      const result = await removeClassMember(1, 100);

      expect(http.delete).toHaveBeenCalledWith("/api/classes/1/members/100");
      expect(result).toBe(true);
      expect(notify.success).toHaveBeenCalled();
    });
  });
});
