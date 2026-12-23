package com.example.learning.modules.admin;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 批量导入控制器：用户 / 班级成员 / 课程。
 */
@Slf4j
@RestController
@RequestMapping("/api/admin")
public class AdminBulkImportController {

    private static final List<String> USER_HEADERS = List.of("username", "password", "email", "phone", "role", "nickname");
    private static final List<String> MEMBER_HEADERS = List.of("account", "role");
    private static final List<String> COURSE_HEADERS = List.of("title", "description", "tags", "teacher_username");

    private final ExcelImportService excelImportService;
    private final UserService userService;
    private final ClassroomService classroomService;
    private final CourseService courseService;
    private final PasswordEncoder passwordEncoder;

    public AdminBulkImportController(ExcelImportService excelImportService,
                                     UserService userService,
                                     ClassroomService classroomService,
                                     CourseService courseService,
                                     PasswordEncoder passwordEncoder) {
        this.excelImportService = excelImportService;
        this.userService = userService;
        this.classroomService = classroomService;
        this.courseService = courseService;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * 下载模板。
     */
    @GetMapping("/templates/{type}.xlsx")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<ByteArrayResource> downloadTemplate(@PathVariable String type) {
        List<String> headers;
        List<Map<String, String>> samples = new ArrayList<>();
        switch (type) {
            case "users" -> {
                headers = USER_HEADERS;
                Map<String, String> row = new HashMap<>();
                row.put("username", "student001");
                row.put("password", "Abcd1234");
                row.put("email", "student001@example.com");
                row.put("phone", "13800000001");
                row.put("role", "STUDENT");
                row.put("nickname", "学生一");
                samples.add(row);
            }
            case "class-members" -> {
                headers = MEMBER_HEADERS;
                Map<String, String> row = new HashMap<>();
                row.put("account", "student001 或 邮箱 或 手机号");
                row.put("role", "STUDENT");
                samples.add(row);
            }
            case "courses" -> {
                headers = COURSE_HEADERS;
                Map<String, String> row = new HashMap<>();
                row.put("title", "示例课程");
                row.put("description", "课程简介");
                row.put("tags", "AI,数学");
                row.put("teacher_username", "teacher001");
                samples.add(row);
            }
            default -> throw new BizException(400, "未知模板类型");
        }
        byte[] data = excelImportService.generateTemplate(headers, samples);
        String filename = type + "-template.xlsx";
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .body(new ByteArrayResource(data));
    }

    /**
     * 管理员批量导入用户。
     */
    @PostMapping("/users/bulk-import")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ApiResponse<Map<String, Object>> bulkImportUsers(@RequestParam("file") MultipartFile file) {
        List<Map<String, String>> rows = excelImportService.parseSheet(file);
        int success = 0;
        List<Map<String, Object>> failed = new ArrayList<>();
        for (Map<String, String> row : rows) {
            String rowIdx = row.getOrDefault("__row", "?");
            try {
                String username = require(row, "username");
                String email = row.getOrDefault("email", "");
                String phone = row.getOrDefault("phone", "");
                String role = row.getOrDefault("role", "STUDENT").toUpperCase(Locale.ROOT);
                String nickname = row.getOrDefault("nickname", username);
                String rawPassword = row.getOrDefault("password", "");
                if (rawPassword.isBlank()) {
                    rawPassword = generateRandomPassword();
                }
                String encoded = passwordEncoder.encode(rawPassword);
                userService.createByAdmin(username, nickname,
                    email.isBlank() ? null : email,
                    phone.isBlank() ? null : phone,
                    role, encoded);
                success++;
            } catch (Exception ex) {
                failed.add(Map.of("row", rowIdx, "reason", safeMessage(ex)));
            }
        }
        log.info("[ADMIN][BULK][USERS] total={} success={} failed={}", rows.size(), success, failed.size());
        return ApiResponse.ok(ExcelImportService.buildResult(rows.size(), success, failed));
    }

    /**
     * 教师批量导入班级学生（通过 username/邮箱/手机号匹配现有用户）。
     */
    @PostMapping("/classes/{classId}/members/bulk-import")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ApiResponse<Map<String, Object>> bulkImportClassMembers(@PathVariable Long classId,
                                                                    @RequestParam("file") MultipartFile file,
                                                                    Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        // P2-02: 先校验班级归属再解析并匹配账号，防止非班级教师借批量导入枚举全站账号
        classroomService.resolveClassroomForOperator(operatorId, classId, isAdmin);
        List<Map<String, String>> rows = excelImportService.parseSheet(file);
        int success = 0;
        List<Map<String, Object>> failed = new ArrayList<>();
        for (Map<String, String> row : rows) {
            String rowIdx = row.getOrDefault("__row", "?");
            try {
                String account = require(row, "account");
                String role = row.getOrDefault("role", "STUDENT").toUpperCase(Locale.ROOT);
                User user = userService.findByAccount(account)
                    .orElseThrow(() -> new BizException(404, "账号不存在: " + account));
                classroomService.addMember(operatorId, isAdmin, classId, user.getId(), role);
                success++;
            } catch (Exception ex) {
                failed.add(Map.of("row", rowIdx, "reason", safeMessage(ex)));
            }
        }
        log.info("[CLASS][BULK][MEMBERS] class={} total={} success={} failed={}", classId, rows.size(), success, failed.size());
        return ApiResponse.ok(ExcelImportService.buildResult(rows.size(), success, failed));
    }

    /**
     * 管理员批量导入课程。
     */
    @PostMapping("/courses/bulk-import")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ApiResponse<Map<String, Object>> bulkImportCourses(@RequestParam("file") MultipartFile file,
                                                               Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        List<Map<String, String>> rows = excelImportService.parseSheet(file);
        int success = 0;
        List<Map<String, Object>> failed = new ArrayList<>();
        for (Map<String, String> row : rows) {
            String rowIdx = row.getOrDefault("__row", "?");
            try {
                String title = require(row, "title");
                String teacherUsername = row.getOrDefault("teacher_username", "").trim();
                Long teacherId = operatorId;
                if (!teacherUsername.isEmpty()) {
                    User teacher = userService.findByUsername(teacherUsername)
                        .orElseThrow(() -> new BizException(404, "教师不存在: " + teacherUsername));
                    teacherId = teacher.getId();
                }
                Course course = new Course();
                course.setTitle(title);
                course.setDescription(row.getOrDefault("description", ""));
                course.setTags(row.getOrDefault("tags", ""));
                course.setTeacherId(teacherId);
                course.setStatus(0);
                course.setViewCount(0);
                course.setEnrollCount(0);
                course.setCreatedAt(LocalDateTime.now());
                courseService.createCourse(course, operatorId, true);
                success++;
            } catch (Exception ex) {
                failed.add(Map.of("row", rowIdx, "reason", safeMessage(ex)));
            }
        }
        log.info("[ADMIN][BULK][COURSES] total={} success={} failed={}", rows.size(), success, failed.size());
        return ApiResponse.ok(ExcelImportService.buildResult(rows.size(), success, failed));
    }

    private static String require(Map<String, String> row, String key) {
        String value = row.get(key);
        if (value == null || value.isBlank()) {
            throw new BizException(400, "缺少必填字段: " + key);
        }
        return value.trim();
    }

    private static String safeMessage(Throwable t) {
        String msg = t.getMessage();
        if (msg == null || msg.isBlank()) {
            return t.getClass().getSimpleName();
        }
        return msg;
    }

    private static String generateRandomPassword() {
        String alphabet = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder(10);
        for (int i = 0; i < 10; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        // 保证含字母和数字
        sb.append((char) ('a' + random.nextInt(26)));
        sb.append((char) ('0' + random.nextInt(10)));
        return sb.toString();
    }
}
