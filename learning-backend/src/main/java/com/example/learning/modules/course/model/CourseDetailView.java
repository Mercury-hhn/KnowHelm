package com.example.learning.modules.course.model;

import com.example.learning.modules.course.entity.Course;

import java.util.List;

/**
 * 课程详情返回值，包含课程信息、章节与资源。
 */
public record CourseDetailView(Course course,
                              List<CourseSectionView> sections,
                              List<CourseResourceView> unassignedResources) {
}
