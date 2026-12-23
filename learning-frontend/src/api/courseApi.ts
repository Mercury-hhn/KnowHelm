import type { AxiosRequestConfig } from "axios";
import http from "./http";
import type {
  ApiResponse,
  Course,
  CourseDetailView,
  CourseListParams,
  Page,
  Section,
} from "@/types/course";

export const fetchCourses = (
  params?: CourseListParams,
  config?: AxiosRequestConfig,
) => http.get<ApiResponse<Page<Course>>>("/courses", { ...config, params });

export const fetchEnrolledCourses = (config?: AxiosRequestConfig) =>
  http.get<ApiResponse<Course[]>>("/enrollments", config);

export const fetchCourseDetail = (id: number | string) =>
  http.get<ApiResponse<CourseDetailView>>(`/courses/${id}`);

export const fetchCourseSections = (courseId: number | string) =>
  http.get<ApiResponse<Section[]>>(`/courses/${courseId}/sections`);

export const joinCourse = (courseId: number | string) =>
  http.post<ApiResponse<unknown>>(`/enroll/${courseId}`);

export const leaveCourse = (courseId: number | string) =>
  http.delete<ApiResponse<unknown>>(`/enroll/${courseId}`);
