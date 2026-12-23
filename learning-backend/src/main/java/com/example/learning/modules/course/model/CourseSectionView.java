package com.example.learning.modules.course.model;

import java.util.List;

/**
 * 课程章节返回视图，包含章节基础信息及其资源列表。
 */
public record CourseSectionView(Long id,
                               String title,
                               Integer sort,
                               List<CourseResourceView> resources) {
}
