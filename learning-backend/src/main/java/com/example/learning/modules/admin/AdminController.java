package com.example.learning.modules.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.admin.model.AdminUserCreateRequest;
import com.example.learning.modules.admin.model.AdminNoticeCreateRequest;
import com.example.learning.modules.admin.model.AdminNoticeUpdateRequest;
import com.example.learning.modules.admin.model.AdminSettingsUpdateRequest;
import com.example.learning.modules.admin.model.AdminSettingsView;
import com.example.learning.modules.admin.model.AdminStatsView;
import com.example.learning.modules.admin.model.AdminUserStatusUpdateRequest;
import com.example.learning.modules.admin.model.AdminUserUpdateRequest;
import com.example.learning.modules.admin.service.AdminReadinessService;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.model.ClassActivityLogPage;
import com.example.learning.modules.classroom.model.ClassActivityLogView;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.classroom.service.ClassActivityLogService;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.classroom.service.ClassroomService.ClassroomOverview;
import com.example.learning.modules.cms.entity.Notice;
import com.example.learning.modules.cms.mapper.NoticeMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 管理后台接口：提供系统统计、用户管理、日志查询等功能。
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminController {

    private final UserMapper userMapper;
    private final CourseMapper courseMapper;
    private final ClassroomMapper classroomMapper;
    private final ResourceMapper resourceMapper;
    private final ClassActivityLogService classActivityLogService;
    private final NoticeMapper noticeMapper;
    private final AdminSettingsService adminSettingsService;
    private final AdminUserStatusService adminUserStatusService;
    private final CourseService courseService;
    private final ClassroomService classroomService;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AdminReadinessService adminReadinessService;

    public AdminController(UserMapper userMapper,
                          CourseMapper courseMapper,
                          ClassroomMapper classroomMapper,
                          ResourceMapper resourceMapper,
                          ClassActivityLogService classActivityLogService,
                          NoticeMapper noticeMapper,
                          AdminSettingsService adminSettingsService,
                          AdminUserStatusService adminUserStatusService,
                          CourseService courseService,
                          ClassroomService classroomService,
                          UserService userService,
                          PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.courseMapper = courseMapper;
        this.classroomMapper = classroomMapper;
        this.resourceMapper = resourceMapper;
        this.classActivityLogService = classActivityLogService;
        this.noticeMapper = noticeMapper;
        this.adminSettingsService = adminSettingsService;
        this.adminUserStatusService = adminUserStatusService;
        this.courseService = courseService;
        this.classroomService = classroomService;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * 系统统计数据：用户、课程、班级、资源总数
     */
    @GetMapping("/stats")
    public ApiResponse<AdminStatsView> getStats() {
        AdminStatsView stats = new AdminStatsView(
            userMapper.selectCount(null),
            courseMapper.selectCount(null),
            classroomMapper.selectCount(null),
            resourceMapper.selectCount(null)
        );
        return ApiResponse.ok(stats);
    }

    @GetMapping("/dashboard")
    public ApiResponse<AdminStatsView> dashboard() {
        return getStats();
    }

    /**
     * 系统就绪度体检：检测数据库/pgvector、Redis、模型、重排与存储（严禁返回密钥明文）。
     */
    @GetMapping("/readiness")
    public ApiResponse<AdminReadinessService.ReadinessReport> readiness() {
        if (adminReadinessService == null) {
            return ApiResponse.ok(new AdminReadinessService.ReadinessReport("PARTIAL", List.of(), System.currentTimeMillis()));
        }
        return ApiResponse.ok(adminReadinessService.check());
    }

    /**
     * 用户列表分页查询
     */
    @GetMapping("/users")
    public ApiResponse<Page<User>> getUsers(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword) {
        
        Page<User> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        
        if (role != null && !role.isEmpty()) {
            wrapper.eq(User::getRole, role);
        }
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.and(w -> w.like(User::getUsername, keyword)
                    .or().like(User::getNickname, keyword)
                    .or().like(User::getEmail, keyword));
        }
        wrapper.orderByDesc(User::getCreatedAt);
        
        Page<User> result = userMapper.selectPage(pageParam, wrapper);
        List<Long> userIds = result.getRecords().stream()
            .map(User::getId)
            .filter(Objects::nonNull)
            .toList();
        Map<Long, Boolean> statusMap = adminUserStatusService.getEnabledMap(userIds);
        result.getRecords().forEach(user -> user.setEnabled(statusMap.getOrDefault(user.getId(), true)));
        return ApiResponse.ok(result);
    }

    /**
     * 操作日志查询
     */
    @GetMapping("/logs")
    public ApiResponse<ClassActivityLogPage> getLogs(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Long classId,
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end) {
        if (start != null && end != null && start.isAfter(end)) {
            throw new BizException(400, "开始时间不能晚于结束时间");
        }
        ClassActivityLogService.QueryResult result = classActivityLogService.query(
            classId,
            courseId,
            type,
            start,
            end,
            page,
            size
        );
        return ApiResponse.ok(buildActivityLogPage(result));
    }

    /**
     * 获取所有课程列表
     */
    @GetMapping("/courses")
    public ApiResponse<Page<Course>> getCourses(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String keyword) {
        
        Page<Course> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<Course> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Course::getTitle, keyword);
        }
        wrapper.orderByDesc(Course::getCreatedAt);

        Page<Course> result = courseMapper.selectPage(pageParam, wrapper);
        fillCourseTeacherNames(result.getRecords());
        return ApiResponse.ok(result);
    }

    private void fillCourseTeacherNames(List<Course> courses) {
        if (courses == null || courses.isEmpty()) {
            return;
        }
        Set<Long> teacherIds = courses.stream()
            .map(Course::getTeacherId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        if (teacherIds.isEmpty()) {
            return;
        }
        Map<Long, String> teacherNameMap = userMapper.selectList(new LambdaQueryWrapper<User>()
                .in(User::getId, teacherIds))
            .stream()
            .collect(Collectors.toMap(
                User::getId,
                user -> firstNonBlank(user.getNickname(), user.getUsername(), user.getEmail(), user.getPhone(), "#" + user.getId()),
                (left, right) -> left
            ));
        courses.forEach(course -> course.setTeacherName(teacherNameMap.get(course.getTeacherId())));
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return null;
    }

    /**
     * 获取所有班级列表
     */
    @GetMapping("/classes")
    public ApiResponse<Page<ClassroomOverview>> getClasses(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String keyword) {
        
        Page<Classroom> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<Classroom> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Classroom::getName, keyword);
        }
        wrapper.orderByDesc(Classroom::getCreatedAt);
        
        Page<Classroom> entityPage = classroomMapper.selectPage(pageParam, wrapper);
        Page<ClassroomOverview> viewPage = new Page<>(entityPage.getCurrent(), entityPage.getSize(), entityPage.getTotal());
        viewPage.setPages(entityPage.getPages());
        viewPage.setRecords(classroomService.toOverviews(entityPage.getRecords()));
        return ApiResponse.ok(viewPage);
    }

    // ==================== 新增接口 ====================

    /**
     * 获取系统设置
     */
    @GetMapping("/settings")
    public ApiResponse<AdminSettingsView> getSettings() {
        return ApiResponse.ok(adminSettingsService.getSettings());
    }

    /**
     * 更新系统设置
     */
    @PutMapping("/settings")
    public ApiResponse<Void> updateSettings(@RequestBody AdminSettingsUpdateRequest settings,
                                            Authentication authentication) {
        adminSettingsService.updateSettings(settings, SecurityUtils.currentUserId(authentication));
        return ApiResponse.ok(null);
    }

    /**
     * 获取公告列表（管理员视角）
     */
    @GetMapping("/notices")
    public ApiResponse<Page<Notice>> getNotices(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        
        Page<Notice> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<Notice> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(Notice::getCreatedAt);

        Page<Notice> result = noticeMapper.selectPage(pageParam, wrapper);
        populateNoticeMetadata(result.getRecords());
        return ApiResponse.ok(result);
    }

    /**
     * 发布公告
     */
    @PostMapping("/notices")
    public ApiResponse<Void> createNotice(@Valid @RequestBody AdminNoticeCreateRequest notice,
                                          Authentication authentication) {
        Notice entity = new Notice();
        entity.setTitle(notice.getTitle());
        entity.setContent(notice.getContent());
        entity.setPriority(normalizeNoticePriority(notice.getPriority()));
        entity.setCreatedAt(LocalDateTime.now());
        entity.setCreatedBy(SecurityUtils.currentUserId(authentication));
        noticeMapper.insert(entity);
        return ApiResponse.ok(null);
    }

    /**
     * 创建用户（管理员）。
     */
    @PostMapping("/users")
    public ApiResponse<User> createUser(@Valid @RequestBody AdminUserCreateRequest body) {
        User user = userService.createByAdmin(
            body.getUsername(),
            body.getNickname(),
            body.getEmail(),
            body.getPhone(),
            body.getRole(),
            StringUtils.hasText(body.getPassword()) ? passwordEncoder.encode(body.getPassword().trim()) : null
        );
        return ApiResponse.ok(user);
    }

    /**
     * 更新用户资料（管理员）。
     */
    @PutMapping("/users/{id}")
    public ApiResponse<Void> updateUser(@PathVariable Long id, @Valid @RequestBody AdminUserUpdateRequest body) {
        userService.updateByAdmin(id, body.getNickname(), body.getEmail(), body.getRole());
        return ApiResponse.ok(null);
    }

    @PutMapping("/users/{id}/role")
    public ApiResponse<User> updateUserRole(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(userService.updateRole(id, body == null ? null : body.get("role")));
    }

    /**
     * 切换用户状态（持久化到数据库，兼容内存兜底）。
     */
    @PutMapping("/users/{id}/status")
    public ApiResponse<Void> updateUserStatus(@PathVariable Long id, @Valid @RequestBody AdminUserStatusUpdateRequest body) {
        User user = userMapper.selectById(id);
        if (user == null) {
            return ApiResponse.error(404, "用户不存在");
        }
        adminUserStatusService.saveStatus(id, body.getEnabled());
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/users/{id}")
    public ApiResponse<Void> deleteUser(@PathVariable Long id, Authentication authentication) {
        userService.deleteByAdmin(SecurityUtils.currentUserId(authentication), id);
        adminUserStatusService.removeStatus(id);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/courses/{id}")
    public ApiResponse<Void> deleteCourse(@PathVariable Long id) {
        courseService.deleteCourse(id);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/classes/{id}")
    public ApiResponse<Void> deleteClass(@PathVariable Long id) {
        classroomService.deleteClassroom(id);
        return ApiResponse.ok(null);
    }

    @PutMapping("/notices/{id}")
    public ApiResponse<Void> updateNotice(@PathVariable Long id, @RequestBody AdminNoticeUpdateRequest body) {
        Notice notice = noticeMapper.selectById(id);
        if (notice == null) {
            return ApiResponse.error(404, "公告不存在");
        }
        if (body.getTitle() != null) {
            notice.setTitle(body.getTitle());
        }
        if (body.getContent() != null) {
            notice.setContent(body.getContent());
        }
        if (body.getPriority() != null) {
            notice.setPriority(normalizeNoticePriority(body.getPriority()));
        }
        noticeMapper.updateById(notice);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/notices/{id}")
    public ApiResponse<Void> deleteNotice(@PathVariable Long id) {
        noticeMapper.deleteById(id);
        return ApiResponse.ok(null);
    }

    private void populateNoticeMetadata(List<Notice> notices) {
        if (notices == null || notices.isEmpty()) {
            return;
        }
        Map<Long, String> creatorNameMap = userService.findByIds(notices.stream()
                .map(Notice::getCreatedBy)
                .filter(Objects::nonNull)
                .distinct()
                .toList())
            .stream()
            .collect(Collectors.toMap(
                User::getId,
                user -> {
                    if (StringUtils.hasText(user.getNickname())) {
                        return user.getNickname();
                    }
                    if (StringUtils.hasText(user.getUsername())) {
                        return user.getUsername();
                    }
                    return "系统";
                }));
        notices.forEach(notice -> {
            notice.setPriority(normalizeNoticePriority(notice.getPriority()));
            notice.setCreatorName(creatorNameMap.getOrDefault(notice.getCreatedBy(), "系统"));
        });
    }

    private ClassActivityLogPage buildActivityLogPage(ClassActivityLogService.QueryResult result) {
        if (result == null || result.records().isEmpty()) {
            return new ClassActivityLogPage(List.of(), 0, result != null ? result.page() : 1, result != null ? result.size() : 10);
        }
        Set<Long> classIds = result.records().stream()
            .map(ClassActivityLog::getClassId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> courseIds = result.records().stream()
            .map(ClassActivityLog::getCourseId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> userIds = result.records().stream()
            .map(ClassActivityLog::getUserId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Map<Long, Classroom> classroomMap = classIds.isEmpty()
            ? Collections.emptyMap()
            : classroomMapper.selectBatchIds(classIds).stream()
                .collect(Collectors.toMap(Classroom::getId, item -> item));
        Map<Long, Course> courseMap = courseIds.isEmpty()
            ? Collections.emptyMap()
            : courseMapper.selectBatchIds(courseIds).stream()
                .collect(Collectors.toMap(Course::getId, item -> item));
        Map<Long, User> userMap = userIds.isEmpty()
            ? Collections.emptyMap()
            : userService.findByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, item -> item));

        List<ClassActivityLogView> records = result.records().stream()
            .map(item -> new ClassActivityLogView(
                item.getId(),
                item.getClassId(),
                resolveClassName(classroomMap.get(item.getClassId())),
                item.getCourseId(),
                resolveCourseTitle(courseMap.get(item.getCourseId())),
                item.getUserId(),
                resolveUserName(userMap.get(item.getUserId())),
                item.getActivityType(),
                item.getTitle(),
                item.getSummary(),
                item.getImportance(),
                item.getPayload(),
                item.getOccurredAt()
            ))
            .toList();
        return new ClassActivityLogPage(records, result.total(), result.page(), result.size());
    }

    private String normalizeNoticePriority(String priority) {
        if (!StringUtils.hasText(priority)) {
            return "NORMAL";
        }
        return "HIGH".equalsIgnoreCase(priority.trim()) ? "HIGH" : "NORMAL";
    }

    private String resolveClassName(Classroom classroom) {
        return classroom != null ? classroom.getName() : null;
    }

    private String resolveCourseTitle(Course course) {
        return course != null ? course.getTitle() : null;
    }

    private String resolveUserName(User user) {
        if (user == null) {
            return null;
        }
        if (StringUtils.hasText(user.getNickname())) {
            return user.getNickname();
        }
        if (StringUtils.hasText(user.getUsername())) {
            return user.getUsername();
        }
        return String.valueOf(user.getId());
    }
}
