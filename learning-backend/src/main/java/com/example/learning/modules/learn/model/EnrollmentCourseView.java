package com.example.learning.modules.learn.model;

import com.example.learning.modules.course.entity.Course;

/** Course-compatible enrollment response with the current principal's section average. */
public class EnrollmentCourseView extends Course {
    private Double progress;

    public Double getProgress() { return progress; }
    public void setProgress(Double progress) { this.progress = progress; }
}
