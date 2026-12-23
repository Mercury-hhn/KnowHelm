package com.example.learning.modules.audit;

import com.example.learning.modules.audit.model.DocumentReviewView;
import com.example.learning.modules.audit.model.PodcastReviewView;
import com.example.learning.modules.audit.model.SystemStatsView;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.classroom.model.ClassActivityLogPage;
import com.example.learning.modules.classroom.model.ClassActivityLogView;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.extern.slf4j.Slf4j;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 审计服务：活动日志与内容审核。
 */
@Slf4j
@Service
public class AdminAuditService {

    private final JdbcTemplate jdbcTemplate;
    private final ClassActivityLogMapper classActivityLogMapper;
    private final ClassroomMapper classroomMapper;
    private final CourseMapper courseMapper;
    private final UserService userService;

    public AdminAuditService(JdbcTemplate jdbcTemplate,
                        ClassActivityLogMapper classActivityLogMapper,
                        ClassroomMapper classroomMapper,
                        CourseMapper courseMapper,
                        UserService userService) {
        this.jdbcTemplate = jdbcTemplate;
        this.classActivityLogMapper = classActivityLogMapper;
        this.classroomMapper = classroomMapper;
        this.courseMapper = courseMapper;
        this.userService = userService;
    }

    /**
     * 查询活动日志。
     */
    public ClassActivityLogPage listActivities(String type,
                                               Long userId,
                                               LocalDate startDate,
                                               LocalDate endDate,
                                               int page,
                                               int size) {
        int pageIndex = Math.max(page, 1);
        int pageSize = Math.max(Math.min(size, 100), 1);

        LocalDate resolvedStart = startDate;
        LocalDate resolvedEnd = endDate;
        if (resolvedStart != null && resolvedEnd != null && resolvedStart.isAfter(resolvedEnd)) {
            LocalDate tmp = resolvedStart;
            resolvedStart = resolvedEnd;
            resolvedEnd = tmp;
        }
        LocalDateTime start = resolvedStart == null ? null : resolvedStart.atStartOfDay();
        LocalDateTime endExclusive = resolvedEnd == null ? null : resolvedEnd.plusDays(1).atStartOfDay();

        LambdaQueryWrapper<ClassActivityLog> wrapper = new LambdaQueryWrapper<ClassActivityLog>()
            .eq(StringUtils.hasText(type), ClassActivityLog::getActivityType, type)
            .eq(userId != null, ClassActivityLog::getUserId, userId)
            .ge(start != null, ClassActivityLog::getOccurredAt, start)
            .lt(endExclusive != null, ClassActivityLog::getOccurredAt, endExclusive)
            .orderByDesc(ClassActivityLog::getOccurredAt);

        Page<ClassActivityLog> result;
        try {
            result = classActivityLogMapper.selectPage(Page.of(pageIndex, pageSize), wrapper);
        } catch (Exception ex) {
            log.warn("[AUDIT] list activities failed | type={} user={} msg={}", type, userId, ex.getMessage());
            return new ClassActivityLogPage(List.of(), 0, pageIndex, pageSize);
        }

        if (result == null || result.getTotal() == 0 || result.getRecords() == null || result.getRecords().isEmpty()) {
            return new ClassActivityLogPage(List.of(), 0, pageIndex, pageSize);
        }

        Set<Long> classIds = result.getRecords().stream()
            .map(ClassActivityLog::getClassId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> courseIds = result.getRecords().stream()
            .map(ClassActivityLog::getCourseId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> userIds = result.getRecords().stream()
            .map(ClassActivityLog::getUserId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Map<Long, Classroom> classroomMap = classIds.isEmpty()
            ? Map.of()
            : classroomMapper.selectBatchIds(classIds).stream()
                .collect(Collectors.toMap(Classroom::getId, c -> c));
        Map<Long, Course> courseMap = courseIds.isEmpty()
            ? Map.of()
            : courseMapper.selectBatchIds(courseIds).stream()
                .collect(Collectors.toMap(Course::getId, c -> c));
        Map<Long, User> userMap = userIds.isEmpty()
            ? Map.of()
            : userService.findByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        List<ClassActivityLogView> views = result.getRecords().stream()
            .map(item -> {
                Classroom classroom = item.getClassId() != null ? classroomMap.get(item.getClassId()) : null;
                Course course = item.getCourseId() != null ? courseMap.get(item.getCourseId()) : null;
                User user = item.getUserId() != null ? userMap.get(item.getUserId()) : null;
                return new ClassActivityLogView(
                    item.getId(),
                    item.getClassId(),
                    resolveClassName(classroom),
                    item.getCourseId(),
                    resolveCourseTitle(course),
                    item.getUserId(),
                    resolveUserName(user),
                    item.getActivityType(),
                    item.getTitle(),
                    item.getSummary(),
                    item.getImportance(),
                    item.getPayload(),
                    item.getOccurredAt()
                );
            })
            .toList();

        return new ClassActivityLogPage(views, result.getTotal(), pageIndex, pageSize);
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

    /**
     * 查询播客审核列表。
     */
    public List<PodcastReviewView> listPodcastsForReview(String status, int page, int size) {
        StringBuilder sql = new StringBuilder("""
            SELECT
                p.id AS id,
                p.user_id AS user_id,
                u.nickname AS user_name,
                p.course_id AS course_id,
                p.section_id AS section_id,
                p.title AS title,
                p.status AS status,
                p.audio_url AS audio_url,
                p.duration_seconds AS duration_seconds,
                p.review_comment AS review_comment,
                p.reviewed_at AS reviewed_at,
                p.created_at AS created_at,
                p.updated_at AS updated_at
            FROM podcast p
            LEFT JOIN users u ON p.user_id = u.id
            WHERE 1=1
            """);
        java.util.List<Object> args = new java.util.ArrayList<>();

        if (StringUtils.hasText(status)) {
            sql.append(" AND p.status = ?");
            args.add(status);
        }

        sql.append(" ORDER BY p.created_at DESC LIMIT ? OFFSET ?");
        args.add(size);
        args.add((Math.max(page, 1) - 1) * size);

        try {
            return jdbcTemplate.query(sql.toString(), args.toArray(), (rs, rowNum) -> new PodcastReviewView(
                rs.getObject("id", Long.class),
                rs.getObject("user_id", Long.class),
                rs.getString("user_name"),
                rs.getObject("course_id", Long.class),
                rs.getObject("section_id", Long.class),
                rs.getString("title"),
                rs.getString("status"),
                rs.getString("audio_url"),
                rs.getObject("duration_seconds", Integer.class),
                rs.getString("review_comment"),
                rs.getObject("reviewed_at", LocalDateTime.class),
                rs.getObject("created_at", LocalDateTime.class),
                rs.getObject("updated_at", LocalDateTime.class)
            ));
        } catch (Exception e) {
            log.warn("[AUDIT] list podcasts failed | status={} msg={}", status, e.getMessage());
            return List.of();
        }
    }

    /**
     * 审核播客。
     */
    public void reviewPodcast(Long id, String status, String comment) {
        jdbcTemplate.update(
            "UPDATE podcast SET status = ?, review_comment = ?, reviewed_at = now() WHERE id = ?",
            status, comment, id
        );
        log.info("[Audit] Podcast {} reviewed: status={}", id, status);
    }

    /**
     * 查询文档审核列表。
     */
    public List<DocumentReviewView> listDocumentsForReview(String status, int page, int size) {
        StringBuilder sql = new StringBuilder("""
            SELECT
                d.id AS id,
                d.user_id AS user_id,
                u.nickname AS user_name,
                d.course_id AS course_id,
                d.class_id AS class_id,
                d.visibility AS visibility,
                d.file_name AS file_name,
                d.file_type AS file_type,
                d.file_url AS file_url,
                d.status AS status,
                d.chunk_count AS chunk_count,
                d.upload_time AS upload_time
            FROM document d
            LEFT JOIN users u ON d.user_id = u.id
            WHERE 1=1
            """);
        java.util.List<Object> args = new java.util.ArrayList<>();

        if (StringUtils.hasText(status)) {
            sql.append(" AND d.status = ?");
            args.add(status);
        }

        sql.append(" ORDER BY d.upload_time DESC LIMIT ? OFFSET ?");
        args.add(size);
        args.add((Math.max(page, 1) - 1) * size);

        try {
            return jdbcTemplate.query(sql.toString(), args.toArray(), (rs, rowNum) -> new DocumentReviewView(
                rs.getObject("id", Long.class),
                rs.getObject("user_id", Long.class),
                rs.getString("user_name"),
                rs.getObject("course_id", Long.class),
                rs.getObject("class_id", Long.class),
                rs.getString("visibility"),
                rs.getString("file_name"),
                rs.getString("file_type"),
                rs.getString("file_url"),
                rs.getString("status"),
                rs.getObject("chunk_count", Integer.class),
                rs.getObject("upload_time", LocalDateTime.class)
            ));
        } catch (Exception e) {
            log.warn("[AUDIT] list documents failed | status={} msg={}", status, e.getMessage());
            return List.of();
        }
    }

    /**
     * 获取系统统计。
     */
    public SystemStatsView getSystemStats() {
        long totalUsers = safeCount("SELECT COUNT(*) FROM users");
        long totalCourses = safeCount("SELECT COUNT(*) FROM course");
        long totalPodcasts = safeCount("SELECT COUNT(*) FROM podcast");
        long totalDocuments = safeCount("SELECT COUNT(*) FROM document");
        long pendingPodcasts = safeCount("SELECT COUNT(*) FROM podcast WHERE status IN ('pending', 'processing')");

        return new SystemStatsView(totalUsers, totalCourses, totalPodcasts, totalDocuments, pendingPodcasts);
    }

    private long safeCount(String sql) {
        try {
            Long v = jdbcTemplate.queryForObject(sql, Long.class);
            return v == null ? 0L : v;
        } catch (Exception e) {
            return 0L;
        }
    }
}
