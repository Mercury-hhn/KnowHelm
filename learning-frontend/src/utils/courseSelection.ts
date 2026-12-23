import type { Course } from "@/types/course";

const numericValue = (value: number | null | undefined): number =>
  Number.isFinite(value) ? Number(value) : 0;

export const compareLeadCourse = (left: Course, right: Course): number => {
  const leftEnrolled = Boolean(left.enrolled);
  const rightEnrolled = Boolean(right.enrolled);
  if (leftEnrolled !== rightEnrolled) {
    return Number(rightEnrolled) - Number(leftEnrolled);
  }

  const progressDifference =
    numericValue(right.progress) - numericValue(left.progress);
  if (progressDifference !== 0) {
    return progressDifference;
  }

  const enrollmentDifference =
    numericValue(right.enrollCount) - numericValue(left.enrollCount);
  if (enrollmentDifference !== 0) {
    return enrollmentDifference;
  }

  return numericValue(Number(right.id)) - numericValue(Number(left.id));
};

export const selectLeadCourse = (courses: readonly Course[]): Course | null =>
  [...courses].sort(compareLeadCourse)[0] ?? null;
