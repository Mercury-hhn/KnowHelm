package com.example.learning.modules.stats.model;

/**
 * 课程维度计数模型。
 */
public class CourseCount {

    private Long courseId;
    private Long count;

    public Long getCourseId() {
        return courseId;
    }

    public void setCourseId(Long courseId) {
        this.courseId = courseId;
    }

    public Long getCount() {
        return count;
    }

    public void setCount(Long count) {
        this.count = count;
    }
}
