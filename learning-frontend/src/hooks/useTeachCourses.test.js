import { describe, it, expect, vi, beforeEach } from "vitest";
import { ref } from "vue";
import { useTeachCourses } from "./useTeachCourses";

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

vi.mock("../store/auth", () => ({
  useAuthStore: vi.fn(() => ({
    profile: { id: 1, role: "TEACHER" },
    isAdmin: false,
  })),
}));

vi.mock("vue-i18n", () => ({
  useI18n: () => ({
    t: (key) => key,
  }),
}));

import http from "../api/http";
import notify from "../utils/notify";

describe("useTeachCourses", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  describe("loadCourses", () => {
    it("should load courses successfully", async () => {
      const mockCourses = [
        { id: 1, title: "Course 1", teacherId: 1 },
        { id: 2, title: "Course 2", teacherId: 1 },
      ];

      http.get.mockResolvedValue({
        data: {
          data: { records: mockCourses },
        },
      });

      const { loadCourses, courseList, coursesLoading } = useTeachCourses();

      expect(coursesLoading.value).toBe(false);

      await loadCourses();

      expect(http.get).toHaveBeenCalledWith("/api/courses", {
        params: { page: 1, size: 50 },
      });
      expect(courseList.value).toHaveLength(2);
      expect(courseList.value[0].title).toBe("Course 1");
      expect(coursesLoading.value).toBe(false);
    });

    it("should handle load error", async () => {
      const mockError = new Error("Network error");
      mockError.response = { data: { msg: "Failed to load" } };
      http.get.mockRejectedValue(mockError);

      const { loadCourses } = useTeachCourses();

      await expect(loadCourses()).rejects.toThrow();
      expect(notify.error).toHaveBeenCalled();
    });

    it("should normalize course data", async () => {
      const mockCourses = [
        { id: 1, title: "Course 1" },
        // cover and coverVariants missing
      ];

      http.get.mockResolvedValue({
        data: { data: mockCourses },
      });

      const { loadCourses, courseList } = useTeachCourses();
      await loadCourses();

      expect(courseList.value[0].cover).toBe("");
      expect(courseList.value[0].coverVariants).toEqual({});
    });
  });

  describe("createCourse", () => {
    it("should create course successfully", async () => {
      const newCourse = {
        title: "New Course",
        description: "Description",
        tags: "tag1,tag2",
        cover: "http://cover.jpg",
      };

      const createdCourse = { id: 3, ...newCourse };
      http.post.mockResolvedValue({
        data: { data: createdCourse },
      });

      http.get.mockResolvedValue({
        data: { data: [] },
      });

      const { createCourse } = useTeachCourses();
      const result = await createCourse(newCourse);

      expect(http.post).toHaveBeenCalledWith("/api/courses", {
        title: "New Course",
        description: "Description",
        tags: "tag1,tag2",
        cover: "http://cover.jpg",
      });
      expect(result.id).toBe(3);
      expect(notify.success).toHaveBeenCalled();
    });

    it("should validate required title", async () => {
      const { createCourse } = useTeachCourses();
      const result = await createCourse({ title: "" });

      expect(result).toBeNull();
      expect(notify.warning).toHaveBeenCalled();
      expect(http.post).not.toHaveBeenCalled();
    });
  });

  describe("updateCourse", () => {
    it("should update course successfully", async () => {
      http.put.mockResolvedValue({ data: { data: {} } });
      http.get.mockResolvedValue({ data: { data: [] } });

      const { updateCourse } = useTeachCourses();
      await updateCourse(1, { title: "Updated Title" });

      expect(http.put).toHaveBeenCalledWith("/api/courses", {
        id: 1,
        title: "Updated Title",
        description: "",
        tags: "",
        cover: "",
      });
      expect(notify.success).toHaveBeenCalled();
    });

    it("should validate title before update", async () => {
      const { updateCourse } = useTeachCourses();
      const result = await updateCourse(1, { title: "   " });

      expect(result).toBeNull();
      expect(notify.warning).toHaveBeenCalled();
    });
  });

  describe("deleteCourse", () => {
    it("should delete course successfully", async () => {
      http.delete.mockResolvedValue({ data: {} });
      http.get.mockResolvedValue({ data: { data: [] } });

      const { deleteCourse } = useTeachCourses();
      await deleteCourse(1);

      expect(http.delete).toHaveBeenCalledWith("/api/courses/1");
      expect(notify.success).toHaveBeenCalled();
    });
  });

  describe("uploadCourseCover", () => {
    it("should upload cover successfully", async () => {
      const mockFile = new File([""], "cover.jpg");
      const mockResponse = {
        url: "http://cdn.com/cover.jpg",
        variants: { small: "http://cdn.com/cover-small.jpg" },
      };

      http.post.mockResolvedValue({
        data: { data: mockResponse },
      });

      const { uploadCourseCover } = useTeachCourses();
      const result = await uploadCourseCover(mockFile);

      expect(result.url).toBe("http://cdn.com/cover.jpg");
      expect(result.variants.small).toBe("http://cdn.com/cover-small.jpg");
      expect(notify.success).toHaveBeenCalled();
    });

    it("should throw error when file is missing", async () => {
      const { uploadCourseCover } = useTeachCourses();

      await expect(uploadCourseCover(null)).rejects.toThrow();
    });
  });

  describe("managedCourseList", () => {
    it("should filter courses for teacher", async () => {
      const mockCourses = [
        { id: 1, title: "My Course", teacherId: 1 },
        { id: 2, title: "Other Course", teacherId: 2 },
      ];

      http.get.mockResolvedValue({
        data: { data: mockCourses },
      });

      const { loadCourses, managedCourseList } = useTeachCourses();
      await loadCourses();

      // Should only show course owned by teacher (id: 1)
      expect(managedCourseList.value).toHaveLength(1);
      expect(managedCourseList.value[0].id).toBe(1);
    });
  });
});
