package com.example.learning.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.storage.FileStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

@Slf4j
@RestController
@RequestMapping("/files")
public class ProtectedFileController {
    private final FileStorageService storage;
    private final ResourceMapper resourceMapper;
    private final CourseMapper courseMapper;
    private final EnrollMapper enrollMapper;
    private final SubmissionMapper submissionMapper;
    private final AssignmentMapper assignmentMapper;
    private final JdbcTemplate jdbcTemplate;

    public ProtectedFileController(FileStorageService storage, ResourceMapper resourceMapper, CourseMapper courseMapper,
                                   EnrollMapper enrollMapper, SubmissionMapper submissionMapper, AssignmentMapper assignmentMapper,
                                   JdbcTemplate jdbcTemplate) {
        this.storage = storage;
        this.resourceMapper = resourceMapper;
        this.courseMapper = courseMapper;
        this.enrollMapper = enrollMapper;
        this.submissionMapper = submissionMapper;
        this.assignmentMapper = assignmentMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/**")
    public ResponseEntity<ByteArrayResource> download(jakarta.servlet.http.HttpServletRequest request,
                                                      Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        boolean admin = SecurityUtils.isAdmin(authentication);
        String path = request.getRequestURI().substring("/files/".length());
        if (path.isBlank() || path.contains("..")) throw new BizException(404, "文件不存在");
        String url = "/files/" + path;
        String relative = storage.resolveOwnedRelativePathFromUrl(url)
            .map(pathStr -> pathStr.toLowerCase(Locale.ROOT))
            .orElse("");
        // Account portraits remain private even if a course/resource is later
        // made to reference the same URL. Their sole reader is the owner endpoint.
        if (relative.startsWith("avatars/")) {
            throw new BizException(403, "头像仅可通过本人资料读取");
        }
        boolean allowed;
        if (relative.startsWith("submissions/")) {
            allowed = canAccessSubmission(url, userId, admin);
        } else if (relative.startsWith("documents/")) {
            allowed = canAccessDocument(url, userId, admin);
        } else if (relative.startsWith("podcasts/")) {
            allowed = canAccessPodcast(url, userId, admin);
        } else if (relative.startsWith("covers/") || relative.startsWith("resources/")) {
            allowed = canAccessResource(url, userId, admin);
        } else {
            allowed = canAccessResource(url, userId, admin)
                || canAccessSubmission(url, userId, admin)
                || canAccessDocument(url, userId, admin)
                || canAccessPodcast(url, userId, admin);
        }
        if (!allowed) {
            throw new BizException(403, "无权访问该文件");
        }
        byte[] content = storage.readStoredBytesByUrl(url);
        MediaType mediaType = MediaTypeFactorySupport.from(storage.resolveExtensionFromUrl(url));
        return ResponseEntity.ok().header("Cache-Control", "private, no-store")
            .header("X-Content-Type-Options", "nosniff")
            .contentType(mediaType).body(new ByteArrayResource(content));
    }

    private boolean canAccessResource(String url, Long userId, boolean admin) {
        String originalCover = url.replaceFirst("_(16x9|4x3|1x1)(\\.(?i:png|jpg|jpeg))$", "$2");
        for (Course course : courseMapper.selectList(new LambdaQueryWrapper<Course>()
                .in(Course::getCover, java.util.List.of(url, originalCover)))) {
            if (admin || canAccessCourse(course.getId(), userId)) return true;
        }
        // Course cloning intentionally shares URLs. A denied earlier reference must not hide a valid later one.
        for (Resource resource : resourceMapper.selectList(new LambdaQueryWrapper<Resource>().eq(Resource::getUrl, url))) {
            if (admin || canAccessCourse(resource.getCourseId(), userId)) return true;
        }
        return false;
    }

    private boolean canAccessSubmission(String url, Long userId, boolean admin) {
        for (Submission submission : submissionMapper.selectList(
            new LambdaQueryWrapper<Submission>().eq(Submission::getAttachment, url))) {
            if (admin || userId.equals(submission.getUserId())) return true;
            Assignment assignment = assignmentMapper.selectById(submission.getAssignmentId());
            Course course = assignment == null ? null : courseMapper.selectById(assignment.getCourseId());
            if (course != null && userId.equals(course.getTeacherId())) return true;
        }
        return false;
    }

    private boolean canAccessDocument(String url, Long userId, boolean admin) {
        if (admin) return hasStoredUrl("SELECT 1 FROM document WHERE file_url = ?", url);
        try {
            for (java.util.Map<String, Object> row : jdbcTemplate.queryForList(
                "SELECT user_id, course_id, class_id, visibility FROM document WHERE file_url = ?", url)) {
                Long owner = number(row.get("user_id"));
                Long courseId = number(row.get("course_id"));
                if (userId.equals(owner)) return true;
                String visibility = String.valueOf(row.get("visibility")).toLowerCase(Locale.ROOT);
                if ("course".equals(visibility) && canAccessCourse(courseId, userId)) return true;
                if ("class".equals(visibility) && canAccessClass(number(row.get("class_id")), userId)) return true;
            }
        } catch (org.springframework.dao.DataAccessException ignored) {
            return false;
        }
        return false;
    }

    private boolean canAccessPodcast(String url, Long userId, boolean admin) {
        if (admin) return hasStoredUrl("SELECT 1 FROM podcast WHERE audio_url = ?", url);
        try {
            for (java.util.Map<String, Object> row : jdbcTemplate.queryForList(
                "SELECT user_id FROM podcast WHERE audio_url = ?", url)) {
                if (userId.equals(number(row.get("user_id")))) return true;
            }
        } catch (org.springframework.dao.DataAccessException ignored) {
            return false;
        }
        return false;
    }

    private boolean hasStoredUrl(String sql, String url) {
        try { return !jdbcTemplate.queryForList(sql, url).isEmpty(); }
        catch (org.springframework.dao.DataAccessException e) {
            // FUNC-014 FIX: 补充日志记录
            log.warn("[FILE] Database query failed: {}", e.getMessage());
            return false;
        }
    }

    private boolean canAccessCourse(Long courseId, Long userId) {
        if (courseId == null) return false;
        Course course = courseMapper.selectById(courseId);
        return (course != null && userId.equals(course.getTeacherId()))
            || enrollMapper.selectCount(new LambdaQueryWrapper<com.example.learning.modules.learn.entity.Enroll>()
                .eq(com.example.learning.modules.learn.entity.Enroll::getUserId, userId)
                .eq(com.example.learning.modules.learn.entity.Enroll::getCourseId, courseId)) > 0;
    }

    private Long number(Object value) {
        return value instanceof Number n ? n.longValue() : value == null ? null : Long.valueOf(value.toString());
    }

    private boolean canAccessClass(Long classId, Long userId) {
        if (classId == null) return false;
        return !jdbcTemplate.queryForList("""
            SELECT 1 FROM classroom c WHERE c.id = ? AND
              (c.teacher_id = ? OR EXISTS (
                SELECT 1 FROM class_member m WHERE m.class_id = c.id AND m.user_id = ?))
            """, classId, userId, userId).isEmpty();
    }

    private static final class MediaTypeFactorySupport {
        private static MediaType from(String ext) {
            return switch (ext == null ? "" : ext.toLowerCase()) {
                case "pdf" -> MediaType.APPLICATION_PDF;
                case "png" -> MediaType.IMAGE_PNG;
                case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
                case "mp4" -> MediaType.valueOf("video/mp4");
                case "mp3" -> MediaType.valueOf("audio/mpeg");
                case "wav" -> MediaType.valueOf("audio/wav");
                default -> MediaType.APPLICATION_OCTET_STREAM;
            };
        }
    }
}
