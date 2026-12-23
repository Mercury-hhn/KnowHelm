package com.example.learning.modules.course.controller;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.service.CourseCoverService;
import com.example.learning.modules.teachingwrite.TeachingWriteService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestHeader;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/courses/with-cover")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
public class CourseCoverController {
    private final CourseCoverService service;
    @Autowired private TeachingWriteService teachingWrites;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Course> create(@RequestPart("course") Course course,
                                      @RequestPart("file") MultipartFile file,
                                      Authentication authentication,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String requestKey) {
        course.setId(null);
        if (requestKey != null) return ApiResponse.ok(teachingWrites.createCourseWithCover(requestKey, course, file,
            SecurityUtils.currentUserId(authentication), SecurityUtils.isAdmin(authentication)));
        return save(course, file, authentication);
    }

    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Course> update(@RequestPart("course") Course course,
                                      @RequestPart("file") MultipartFile file,
                                      Authentication authentication) {
        if (course.getId() == null) throw new BizException(400, "课程 ID 不能为空");
        return save(course, file, authentication);
    }

    private ApiResponse<Course> save(Course course, MultipartFile file, Authentication authentication) {
        return ApiResponse.ok(service.save(course, file, SecurityUtils.currentUserId(authentication),
            SecurityUtils.isAdmin(authentication)));
    }
}
