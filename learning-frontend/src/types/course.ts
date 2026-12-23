export interface Course {
  id: number | string;
  title: string;
  description: string | null;
  cover: string | null;
  tags: string | null;
  teacherId: number | string | null;
  teacherName?: string | null;
  status: number;
  viewCount: number;
  enrollCount: number;
  createdAt: string | null;
  enrolled?: boolean;
  progress?: number | null;
  favored?: boolean;
}

export interface CourseSection {
  id: number | string;
  title: string;
  sort: number;
  resources: CourseResource[];
}

export interface Section {
  id: number | string;
  courseId: number | string;
  title: string;
  sort: number;
  createdAt: string | null;
}

export interface CourseResource {
  id: number | string;
  courseId: number | string;
  sectionId: number | string | null;
  type: string;
  typeLabel: string;
  url: string | null;
  size: number | null;
  createdAt: string | null;
  name: string;
  knowledgeStatus: string | null;
  knowledgeChunkCount: number | null;
  knowledgeAssetKinds: string | null;
}

export interface CourseDetailView {
  course: Course;
  sections: CourseSection[];
  unassignedResources: CourseResource[];
}

export interface CourseCoverUploadView {
  url: string;
  variants: Record<string, string>;
}

export interface CourseListParams {
  page?: number;
  size?: number;
  kw?: string;
  tag?: string;
  sort?: string;
}

export interface Page<T> {
  records: T[];
  total: number;
  size: number;
  current: number;
  pages: number;
}

export interface ApiResponse<T> {
  code: number;
  msg?: string;
  data: T;
}
