package com.example.learning.modules.course.model;

import java.util.Map;

/**
 * 课程封面上传返回值。
 */
public record CourseCoverUploadView(String url, Map<String, String> variants) {
}
