import { describe, it, expect, vi, beforeEach } from "vitest";
import { useTeachAssignments } from "./useTeachAssignments";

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

describe("useTeachAssignments", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  describe("loadAssignments", () => {
    it("should load assignments successfully", async () => {
      const mockAssignments = [
        { id: 1, title: "Assignment 1", courseId: 1 },
        { id: 2, title: "Assignment 2", courseId: 2 },
      ];

      http.get.mockResolvedValue({
        data: { data: mockAssignments },
      });

      const { loadAssignments, assignments, assignmentsLoading } =
        useTeachAssignments();

      expect(assignmentsLoading.value).toBe(false);

      await loadAssignments();

      // 实际API路径是 /api/assignments/teaching
      expect(http.get).toHaveBeenCalledWith("/api/assignments/teaching");
      expect(assignments.value).toHaveLength(2);
      expect(assignments.value[0].title).toBe("Assignment 1");
      expect(assignmentsLoading.value).toBe(false);
    });

    it("should handle load error", async () => {
      const mockError = new Error("Network error");
      mockError.response = { data: { msg: "Failed to load" } };
      http.get.mockRejectedValue(mockError);

      const { loadAssignments } = useTeachAssignments();

      await expect(loadAssignments()).rejects.toThrow();
      expect(notify.error).toHaveBeenCalled();
    });
  });

  describe("createAssignment", () => {
    it("should create assignment successfully", async () => {
      const newAssignment = {
        title: "New Assignment",
        courseId: 1,
        deadline: "2024-12-31",
      };

      http.post.mockResolvedValue({
        data: { data: { id: 3, ...newAssignment } },
      });

      http.get.mockResolvedValue({
        data: { data: [] },
      });

      const { createAssignment } = useTeachAssignments();
      const result = await createAssignment(newAssignment);

      expect(http.post).toHaveBeenCalledWith(
        "/api/assignments",
        expect.objectContaining({
          title: "New Assignment",
          courseId: 1,
        }),
      );
      expect(result.id).toBe(3);
      expect(notify.success).toHaveBeenCalled();
    });

    it("should validate required fields", async () => {
      const { createAssignment } = useTeachAssignments();
      const result = await createAssignment({ title: "", courseId: null });

      expect(result).toBeNull();
      expect(notify.warning).toHaveBeenCalled();
      expect(http.post).not.toHaveBeenCalled();
    });
  });

  describe("updateAssignment", () => {
    it("should update assignment successfully", async () => {
      http.put.mockResolvedValue({ data: { data: {} } });
      http.get.mockResolvedValue({ data: { data: [] } });

      const { updateAssignment } = useTeachAssignments();
      await updateAssignment(1, { title: "Updated Title", courseId: 1 });

      expect(http.put).toHaveBeenCalledWith(
        "/api/assignments/1",
        expect.objectContaining({
          title: "Updated Title",
        }),
      );
      expect(notify.success).toHaveBeenCalled();
    });
  });

  describe("deleteAssignment", () => {
    it("should delete assignment successfully", async () => {
      http.delete.mockResolvedValue({ data: {} });
      http.get.mockResolvedValue({ data: { data: [] } });

      const { deleteAssignment } = useTeachAssignments();
      await deleteAssignment(1);

      expect(http.delete).toHaveBeenCalledWith("/api/assignments/1");
      expect(notify.success).toHaveBeenCalled();
    });
  });

  describe("loadSubmissions", () => {
    it("should load submissions for assignment", async () => {
      const mockSubmissions = [
        { id: 1, studentId: 1, score: 85 },
        { id: 2, studentId: 2, score: 90 },
      ];

      http.get.mockResolvedValue({
        data: { data: mockSubmissions },
      });

      const { loadSubmissions } = useTeachAssignments();
      const result = await loadSubmissions(1);

      expect(http.get).toHaveBeenCalledWith("/api/assignments/1/submissions");
      expect(result).toHaveLength(2);
    });
  });
});
