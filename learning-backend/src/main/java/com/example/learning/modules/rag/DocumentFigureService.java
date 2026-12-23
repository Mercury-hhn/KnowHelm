package com.example.learning.modules.rag;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 讲义源配图存储、关联查询与按权限读取服务（Milestone 4 / #7）。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class DocumentFigureService {

    private final JdbcTemplate jdbcTemplate;
    private final CourseMapper courseMapper;
    private final EnrollMapper enrollMapper;
    private final ClassMemberMapper classMemberMapper;
    private final ClassroomMapper classroomMapper;
    private final Path figuresRoot;

    public DocumentFigureService(@Qualifier("pgJdbcTemplate") JdbcTemplate jdbcTemplate,
                                 CourseMapper courseMapper,
                                 EnrollMapper enrollMapper,
                                 ClassMemberMapper classMemberMapper,
                                 ClassroomMapper classroomMapper,
                                 @Value("${storage.local-path:uploads}") String storageLocalPath) {
        this.jdbcTemplate = jdbcTemplate;
        this.courseMapper = courseMapper;
        this.enrollMapper = enrollMapper;
        this.classMemberMapper = classMemberMapper;
        this.classroomMapper = classroomMapper;
        this.figuresRoot = Paths.get(storageLocalPath, "figures").toAbsolutePath().normalize();
    }

    /**
     * 落盘 PDF 配图并写入 document_figure，同时尽量关联同页 qa_chunk.id。
     */
    public List<DocumentFigureView> saveExtractedFigures(Long documentId,
                                                         Long courseId,
                                                         List<DocumentParseSubService.ExtractedFigure> figures) {
        if (documentId == null || figures == null || figures.isEmpty()) {
            return List.of();
        }
        deleteFiguresForDocument(documentId);
        Map<Integer, Long> pageChunkMap = resolvePageChunkIds(documentId);
        Path docDir = resolveDocDirectory(documentId);
        try {
            Files.createDirectories(docDir);
        } catch (IOException ex) {
            log.warn("[RAG][FIGURE] Failed to create figure directory for doc={}: {}", documentId, ex.getMessage());
            return List.of();
        }

        List<DocumentFigureView> saved = new ArrayList<>();
        for (DocumentParseSubService.ExtractedFigure fig : figures) {
            if (fig == null || fig.pngBytes() == null || fig.pngBytes().length == 0) {
                continue;
            }
            String fileName = String.format("fig_p%d_%d.png", fig.pageNumber(), fig.figureIndex());
            Path target = docDir.resolve(fileName).normalize();
            if (!target.startsWith(figuresRoot)) {
                continue;
            }
            try {
                Files.write(target, fig.pngBytes());
            } catch (IOException ex) {
                log.warn("[RAG][FIGURE] Failed to write figure file doc={} page={}: {}", documentId, fig.pageNumber(), ex.getMessage());
                continue;
            }
            String relPath = documentId + "/" + fileName;
            Long nearbyChunkId = pageChunkMap.get(fig.pageNumber());
            try {
                KeyHolder keyHolder = new GeneratedKeyHolder();
                jdbcTemplate.update(con -> {
                    PreparedStatement ps = con.prepareStatement(
                        """
                        INSERT INTO document_figure (
                            document_id, course_id, page_number, figure_index,
                            caption, image_path, image_hash, width, height, nearby_chunk_id
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                        new String[]{"id"}
                    );
                    ps.setLong(1, documentId);
                    ps.setObject(2, courseId);
                    ps.setInt(3, fig.pageNumber());
                    ps.setInt(4, fig.figureIndex());
                    ps.setString(5, fig.caption());
                    ps.setString(6, relPath);
                    ps.setString(7, fig.sha256Hex());
                    ps.setInt(8, fig.width());
                    ps.setInt(9, fig.height());
                    ps.setObject(10, nearbyChunkId);
                    return ps;
                }, keyHolder);
                Number key = keyHolder.getKey();
                if (key != null) {
                    long figId = key.longValue();
                    saved.add(new DocumentFigureView(
                        figId, documentId, courseId, fig.pageNumber(), fig.figureIndex(),
                        fig.caption(), fig.width(), fig.height(), nearbyChunkId, figureImageUrl(figId)
                    ));
                }
            } catch (Exception ex) {
                // H2 legacy schema compatibility in older unit tests without document_figure
                log.debug("[RAG][FIGURE] Skip DB insert for doc={}: {}", documentId, ex.getMessage());
            }
        }
        return saved;
    }

    public void deleteFiguresForDocument(Long documentId) {
        if (documentId == null) {
            return;
        }
        try {
            jdbcTemplate.update("DELETE FROM document_figure WHERE document_id = ?", documentId);
        } catch (Exception ignored) {
            // H2 legacy test table compatibility
        }
        Path docDir = resolveDocDirectory(documentId);
        if (Files.exists(docDir)) {
            try (var stream = Files.walk(docDir)) {
                stream.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                    }
                });
            } catch (IOException ignored) {
            }
        }
    }

    public List<DocumentFigureView> findFiguresByDocumentPages(Long documentId, Integer pageNumber, int limit) {
        if (documentId == null) {
            return List.of();
        }
        int safeLimit = Math.max(1, Math.min(limit, 8));
        try {
            if (pageNumber != null && pageNumber > 0) {
                List<DocumentFigureView> samePage = jdbcTemplate.query(
                    """
                    SELECT id, document_id, course_id, page_number, figure_index, caption, width, height, nearby_chunk_id
                      FROM document_figure
                     WHERE document_id = ? AND page_number = ?
                     ORDER BY figure_index ASC
                     LIMIT ?
                    """,
                    this::mapFigureView,
                    documentId, pageNumber, safeLimit
                );
                if (!samePage.isEmpty()) {
                    return samePage;
                }
            }
            return jdbcTemplate.query(
                """
                SELECT id, document_id, course_id, page_number, figure_index, caption, width, height, nearby_chunk_id
                  FROM document_figure
                 WHERE document_id = ?
                 ORDER BY page_number ASC, figure_index ASC
                 LIMIT ?
                """,
                this::mapFigureView,
                documentId, safeLimit
            );
        } catch (Exception ex) {
            return List.of();
        }
    }

    public List<DocumentFigureView> findFiguresByCourse(Long courseId, int limit) {
        if (courseId == null) {
            return List.of();
        }
        int safeLimit = Math.max(1, Math.min(limit, 12));
        try {
            return jdbcTemplate.query(
                """
                SELECT id, document_id, course_id, page_number, figure_index, caption, width, height, nearby_chunk_id
                  FROM document_figure
                 WHERE course_id = ?
                 ORDER BY id DESC
                 LIMIT ?
                """,
                this::mapFigureView,
                courseId, safeLimit
            );
        } catch (Exception ex) {
            return List.of();
        }
    }

    /**
     * 按文档归属与课程/班级可见性校验后读取配图字节流，防御路径穿越与越权访问。
     */
    public byte[] loadAuthorizedFigureImage(Long figureId, Authentication authentication) {
        if (figureId == null || figureId <= 0) {
            throw new BizException(400, "无效配图 ID");
        }
        Long requesterId = SecurityUtils.currentUserId(authentication);
        List<FigureAuthRow> rows = jdbcTemplate.query(
            """
            SELECT f.id, f.document_id, f.image_path,
                   d.user_id AS owner_id, d.course_id, d.class_id, COALESCE(d.visibility, 'course') AS visibility
              FROM document_figure f
              JOIN document d ON d.id = f.document_id
             WHERE f.id = ?
            """,
            (rs, rowNum) -> new FigureAuthRow(
                rs.getLong("id"),
                rs.getLong("document_id"),
                rs.getString("image_path"),
                getLong(rs.getObject("owner_id")),
                getLong(rs.getObject("course_id")),
                getLong(rs.getObject("class_id")),
                rs.getString("visibility")
            ),
            figureId
        );
        if (rows.isEmpty()) {
            throw new BizException(404, "配图不存在");
        }
        FigureAuthRow row = rows.get(0);
        if (!hasDocumentAccess(row, requesterId, authentication)) {
            throw new BizException(403, "无权访问该讲义配图");
        }
        String relPath = row.imagePath();
        if (!StringUtils.hasText(relPath) || relPath.contains("..")) {
            throw new BizException(403, "非法配图路径");
        }
        Path resolved = figuresRoot.resolve(relPath).normalize();
        if (!resolved.startsWith(figuresRoot)) {
            throw new BizException(403, "非法配图路径");
        }
        if (!Files.isRegularFile(resolved)) {
            throw new BizException(404, "配图文件不存在");
        }
        try {
            return Files.readAllBytes(resolved);
        } catch (IOException ex) {
            throw new BizException(500, "读取配图失败");
        }
    }

    private boolean hasDocumentAccess(FigureAuthRow row, Long userId, Authentication auth) {
        if (SecurityUtils.isAdmin(auth)) {
            return true;
        }
        if (row.ownerId() != null && Objects.equals(row.ownerId(), userId)) {
            return true;
        }
        String visibility = row.visibility() == null ? "course" : row.visibility().trim().toLowerCase();
        if ("private".equals(visibility)) {
            return false;
        }
        boolean isTeacher = SecurityUtils.hasAuthority(auth, "TEACHER");
        if ("class".equals(visibility) && row.classId() != null) {
            if (isTeacher && classroomMapper != null) {
                Classroom cls = classroomMapper.selectById(row.classId());
                if (cls != null && Objects.equals(cls.getTeacherId(), userId)) {
                    return true;
                }
            }
            if (classMemberMapper != null) {
                Long count = classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
                    .eq(ClassMember::getClassId, row.classId())
                    .eq(ClassMember::getUserId, userId));
                if (count != null && count > 0) {
                    return true;
                }
            }
        }
        if (row.courseId() != null) {
            if (isTeacher && courseMapper != null) {
                Course course = courseMapper.selectById(row.courseId());
                if (course != null && Objects.equals(course.getTeacherId(), userId)) {
                    return true;
                }
            }
            if (enrollMapper != null) {
                Long enrolled = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
                    .eq(Enroll::getCourseId, row.courseId())
                    .eq(Enroll::getUserId, userId));
                return enrolled != null && enrolled > 0;
            }
        }
        return false;
    }

    private Map<Integer, Long> resolvePageChunkIds(Long documentId) {
        Map<Integer, Long> result = new HashMap<>();
        try {
            jdbcTemplate.query(
                "SELECT id, meta FROM qa_chunk WHERE source = ?",
                rs -> {
                    long id = rs.getLong("id");
                    String metaJson = rs.getString("meta");
                    Integer page = extractPageFromMeta(metaJson);
                    if (page != null) {
                        result.putIfAbsent(page, id);
                    }
                },
                "doc:" + documentId
            );
        } catch (Exception ignored) {
            // Best-effort linking
        }
        return result;
    }

    private Integer extractPageFromMeta(String metaJson) {
        if (!StringUtils.hasText(metaJson)) {
            return null;
        }
        var m = java.util.regex.Pattern.compile("\"page\"\\s*:\\s*(\\d+)").matcher(metaJson);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Path resolveDocDirectory(Long documentId) {
        Path docDir = figuresRoot.resolve(String.valueOf(documentId)).normalize();
        if (!docDir.startsWith(figuresRoot)) {
            throw new BizException(403, "非法文档目录");
        }
        return docDir;
    }

    private DocumentFigureView mapFigureView(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        long id = rs.getLong("id");
        return new DocumentFigureView(
            id,
            rs.getLong("document_id"),
            getLong(rs.getObject("course_id")),
            rs.getInt("page_number"),
            rs.getInt("figure_index"),
            rs.getString("caption"),
            rs.getInt("width"),
            rs.getInt("height"),
            getLong(rs.getObject("nearby_chunk_id")),
            figureImageUrl(id)
        );
    }

    private Long getLong(Object val) {
        return val instanceof Number n ? n.longValue() : null;
    }

    public static String figureImageUrl(long figureId) {
        return "/api/rag/figures/" + figureId + "/image";
    }

    public record DocumentFigureView(
        Long id,
        Long documentId,
        Long courseId,
        int pageNumber,
        int figureIndex,
        String caption,
        int width,
        int height,
        Long nearbyChunkId,
        String imageUrl
    ) {}

    private record FigureAuthRow(
        Long id,
        Long documentId,
        String imagePath,
        Long ownerId,
        Long courseId,
        Long classId,
        String visibility
    ) {}
}
