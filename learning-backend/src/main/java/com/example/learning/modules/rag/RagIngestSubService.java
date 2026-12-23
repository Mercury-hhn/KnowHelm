package com.example.learning.modules.rag;

import com.example.learning.common.exception.BizException;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG 写入子服务：负责文档切片写入、原始文本切分入库与切片清理。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class RagIngestSubService {

    private final JdbcTemplate jdbcTemplate;
    private final RagEmbeddingSupport embeddingSupport;

    public RagIngestSubService(@Qualifier("pgJdbcTemplate") JdbcTemplate jdbcTemplate,
                               RagEmbeddingSupport embeddingSupport) {
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingSupport = embeddingSupport;
    }

    /**
     * 写入/追加文档切片。
     */
    @Transactional
    public List<Long> upsertChunks(String source,
                                   Long ownerId,
                                   Long courseId,
                                   Long classId,
                                   String visibility,
                                   List<String> contents) {
        if (!StringUtils.hasText(source)) {
            throw new BizException(400, "source 不能为空");
        }
        String normalizedVisibility = normalizeVisibility(visibility);
        validateVisibilityScope(normalizedVisibility, ownerId, courseId, classId);
        if (CollectionUtils.isEmpty(contents)) {
            return List.of();
        }

        List<String> normalized = normalizeContents(contents);
        if (normalized.isEmpty()) {
            return List.of();
        }
        embeddingSupport.checkTotalSize(normalized);
        List<List<Double>> vectors = embeddingSupport.generateEmbeddings(normalized);
        if (vectors.size() != normalized.size()) {
            throw new BizException(500, "向量生成失败，数量不一致");
        }

        purgeExistingChunks(source, ownerId, courseId, classId, normalizedVisibility);
        List<Long> ids = new ArrayList<>(normalized.size());
        for (int i = 0; i < normalized.size(); i++) {
            String content = normalized.get(i);
            Map<String, Object> meta = new HashMap<>();
            meta.put("length", content.length());
            meta.put("seq", i);
            Long id = insertChunk(source, ownerId, courseId, classId, normalizedVisibility, content, vectors.get(i), meta);
            if (id != null) {
                ids.add(id);
            }
        }
        log.info("[RAG] upsert chunks count={} source={} course={} class={}", ids.size(), source, courseId, classId);
        return ids;
    }

    /**
     * 清洗并切分原始文本后入库。
     */
    @Transactional
    public List<Long> ingestRawText(String source,
                                    Long ownerId,
                                    Long courseId,
                                    Long classId,
                                    String visibility,
                                    String rawText) {
        List<String> chunks = TextSplitter.split(rawText, 200, 500);
        if (chunks.isEmpty()) {
            return List.of();
        }
        return upsertChunks(source, ownerId, courseId, classId, visibility, chunks);
    }

    /**
     * 删除指定范围的切片，支持重建或清理。
     */
    public int purge(String source, Long courseId, Long classId, Long ownerId) {
        StringBuilder sql = new StringBuilder("DELETE FROM qa_chunk WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(source)) {
            sql.append(" AND source = ?");
            args.add(source);
        }
        if (courseId != null) {
            sql.append(" AND course_id = ?");
            args.add(courseId);
        }
        if (classId != null) {
            sql.append(" AND class_id = ?");
            args.add(classId);
        }
        if (ownerId != null) {
            sql.append(" AND owner_id = ?");
            args.add(ownerId);
        }
        int deleted = jdbcTemplate.update(sql.toString(), args.toArray());
        log.info("[RAG] purge rows={} source={} course={} class={} owner={}", deleted, source, courseId, classId, ownerId);
        return deleted;
    }

    private List<String> normalizeContents(List<String> contents) {
        if (CollectionUtils.isEmpty(contents)) {
            return List.of();
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String content : contents) {
            String value = embeddingSupport.normalize(content);
            if (StringUtils.hasText(value)) {
                normalized.add(value);
            }
        }
        return List.copyOf(normalized);
    }

    private void purgeExistingChunks(String source,
                                     Long ownerId,
                                     Long courseId,
                                     Long classId,
                                     String visibility) {
        StringBuilder sql = new StringBuilder("""
            DELETE FROM qa_chunk
            WHERE source = ?
              AND visibility = ?
            """);
        List<Object> args = new ArrayList<>();
        args.add(source);
        args.add(visibility);
        appendNullableScope(sql, args, "owner_id", ownerId);
        appendNullableScope(sql, args, "course_id", courseId);
        appendNullableScope(sql, args, "class_id", classId);
        int deleted = jdbcTemplate.update(sql.toString(), args.toArray());
        if (deleted > 0) {
            log.info("[RAG] replaced existing chunks rows={} source={} course={} class={} owner={} visibility={}",
                deleted, source, courseId, classId, ownerId, visibility);
        }
    }

    private void appendNullableScope(StringBuilder sql, List<Object> args, String column, Long value) {
        if (value == null) {
            sql.append(" AND ").append(column).append(" IS NULL");
            return;
        }
        sql.append(" AND ").append(column).append(" = ?");
        args.add(value);
    }

    private Long insertChunk(String source,
                             Long ownerId,
                             Long courseId,
                             Long classId,
                             String visibility,
                             String content,
                             List<Double> embedding,
                             Map<String, Object> meta) {
        String sql = """
            INSERT INTO qa_chunk (source, owner_id, course_id, class_id, visibility, content, embedding, meta, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?::vector, ?::jsonb, now(), now())
            RETURNING id
            """;
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, new String[]{"id"});
            ps.setString(1, source);
            ps.setObject(2, ownerId);
            ps.setObject(3, courseId);
            ps.setObject(4, classId);
            ps.setString(5, visibility);
            ps.setString(6, content);
            ps.setString(7, embeddingSupport.toPgVector(embedding));
            ps.setString(8, embeddingSupport.toJson(meta));
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        return key == null ? null : key.longValue();
    }

    private String normalizeVisibility(String visibility) {
        if (!StringUtils.hasText(visibility)) {
            return "course";
        }
        String normalized = visibility.trim().toLowerCase();
        return switch (normalized) {
            case "course", "class", "private" -> normalized;
            default -> throw new BizException(400, "不支持的可见范围：" + visibility);
        };
    }

    private void validateVisibilityScope(String visibility, Long ownerId, Long courseId, Long classId) {
        if ("private".equalsIgnoreCase(visibility) && ownerId == null) {
            throw new BizException(400, "private 可见范围需要 ownerId");
        }
        if ("course".equalsIgnoreCase(visibility) && courseId == null) {
            throw new BizException(400, "course 可见范围需要 courseId");
        }
        if ("class".equalsIgnoreCase(visibility) && classId == null) {
            throw new BizException(400, "class 可见范围需要 classId");
        }
    }
}
