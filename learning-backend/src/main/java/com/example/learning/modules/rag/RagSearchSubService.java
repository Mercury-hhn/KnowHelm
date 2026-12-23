package com.example.learning.modules.rag;

import com.example.learning.ai.AiModelInvoker;
import com.example.learning.ai.JsonUtils;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.rag.model.RagChunk;

import lombok.extern.slf4j.Slf4j;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Optional;

/**
 * RAG 检索子服务：负责相似切片检索与增强检索逻辑。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class RagSearchSubService {

    private final JdbcTemplate jdbcTemplate;
    private final RagEmbeddingSupport embeddingSupport;
    private final AiModelInvoker aiModelInvoker;
    private final int topK;
    private final int ivfflatProbes;
    private final boolean keywordFallbackEnabled;
    private final boolean keywordSupplementEnabled;
    private final boolean aiRerankEnabled;
    private final int aiRerankMaxCandidates;
    private final double distanceThresholdDefault;
    private final int keywordTermMax;
    private final int keywordSupplementMinResults;
    private final double deduplicateSimilarityThreshold;
    private final int rerankSnippetMaxLength;

    public RagSearchSubService(@Qualifier("pgJdbcTemplate") JdbcTemplate jdbcTemplate,
                               RagEmbeddingSupport embeddingSupport,
                               AiModelInvoker aiModelInvoker,
                               @Value("${rag.search.top-k:${rag.top-k:6}}") int topK,
                               @Value("${rag.search.ivfflat-probes:10}") int ivfflatProbes,
                               @Value("${rag.search.keyword-fallback-enabled:true}") boolean keywordFallbackEnabled,
                               @Value("${rag.search.keyword-supplement-enabled:true}") boolean keywordSupplementEnabled,
                               @Value("${rag.search.ai-rerank-enabled:true}") boolean aiRerankEnabled,
                               @Value("${rag.search.ai-rerank-max-candidates:8}") int aiRerankMaxCandidates,
                               @Value("${rag.search.distance-threshold:1.35}") double distanceThresholdDefault,
                               @Value("${rag.search.keyword-term-max:6}") int keywordTermMax,
                               @Value("${rag.search.keyword-supplement-min-results:3}") int keywordSupplementMinResults,
                               @Value("${rag.search.deduplicate-threshold:0.82}") double deduplicateSimilarityThreshold,
                               @Value("${rag.search.rerank-snippet-max-length:260}") int rerankSnippetMaxLength) {
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingSupport = embeddingSupport;
        this.aiModelInvoker = aiModelInvoker;
        this.topK = Math.max(1, topK);
        this.ivfflatProbes = Math.max(1, ivfflatProbes);
        this.keywordFallbackEnabled = keywordFallbackEnabled;
        this.keywordSupplementEnabled = keywordSupplementEnabled;
        this.aiRerankEnabled = aiRerankEnabled;
        this.aiRerankMaxCandidates = Math.max(1, aiRerankMaxCandidates);
        this.distanceThresholdDefault = Math.max(0.1d, distanceThresholdDefault);
        this.keywordTermMax = Math.max(1, keywordTermMax);
        this.keywordSupplementMinResults = Math.max(1, keywordSupplementMinResults);
        this.deduplicateSimilarityThreshold = Math.max(0.1d, Math.min(deduplicateSimilarityThreshold, 0.98d));
        this.rerankSnippetMaxLength = Math.max(120, rerankSnippetMaxLength);
    }

    /**
     * 检索相似切片。
     */
    @Transactional(readOnly = true)
    public List<RagChunk> search(String query, Long courseId, Long classId, Long ownerId, Integer limit) {
        return searchInternal(query, courseId, classId, ownerId, limit, true, false);
    }

    @Transactional(readOnly = true)
    public List<RagChunk> searchOwnedOnly(String query, Long courseId, Long classId, Long ownerId, Integer limit) {
        return searchInternal(query, courseId, classId, ownerId, limit, false, false);
    }

    @Transactional(readOnly = true)
    public List<RagChunk> searchWithoutPrivate(String query, Long courseId, Long classId, Integer limit) {
        return searchInternal(query, courseId, classId, null, limit, false, true);
    }

    private List<RagChunk> searchInternal(String query,
                                          Long courseId,
                                          Long classId,
                                          Long ownerId,
                                          Integer limit,
                                          boolean includeOwnerlessForOwner,
                                          boolean excludePrivateWithoutOwner) {
        String text = embeddingSupport.normalize(query);
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        int max = resolveLimit(limit);
        String vector = tryResolveQueryVector(text, "general");
        if (vector == null) {
            return applyAiRerank(text,
                searchByKeyword(text, courseId, classId, ownerId, max, includeOwnerlessForOwner, excludePrivateWithoutOwner),
                max);
        }
        applyVectorSearchSessionSettings();
        List<String> keywords = extractKeywords(text);
        List<RagChunk> results = searchEnhancedByVector(
            vector,
            courseId,
            classId,
            ownerId,
            max,
            distanceThresholdDefault,
            false,
            keywords,
            includeOwnerlessForOwner,
            excludePrivateWithoutOwner
        );
        return applyAiRerank(text,
            supplementWithKeyword(results, text, max, () ->
                searchByKeyword(text, courseId, classId, ownerId, max, includeOwnerlessForOwner, excludePrivateWithoutOwner)),
            max);
    }

    /**
     * 学生可见范围内的课程检索：只返回 course/private，且 private 仅对本人可见。
     */
    @Transactional(readOnly = true)
    public List<RagChunk> searchCourseVisibleForStudent(String query, Long courseId, Long userId, Integer limit) {
        if (courseId == null || userId == null) {
            return List.of();
        }
        String text = embeddingSupport.normalize(query);
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        int max = resolveLimit(limit);
        String vector = tryResolveQueryVector(text, "student");
        if (vector == null) {
            return applyAiRerank(text, searchCourseVisibleByKeyword(text, courseId, userId, max), max);
        }
        applyVectorSearchSessionSettings();
        List<String> keywords = extractKeywords(text);
        List<RagChunk> results = searchCourseVisibleEnhancedByVector(
            vector,
            courseId,
            userId,
            max,
            distanceThresholdDefault,
            false,
            keywords
        );
        return applyAiRerank(text,
            supplementWithKeyword(results, text, max, () -> searchCourseVisibleByKeyword(text, courseId, userId, max)),
            max);
    }

    /**
     * 增强搜索：混合搜索（向量 + 关键词）+ 相关性阈值 + 结果去重。
     */
    @Transactional(readOnly = true)
    public List<RagChunk> searchEnhanced(String query,
                                         Long courseId,
                                         Long classId,
                                         Long ownerId,
                                         Integer limit,
                                         Double distanceThreshold,
                                         boolean enableKeywordBoost) {
        return searchEnhancedInternal(query, courseId, classId, ownerId, limit, distanceThreshold, enableKeywordBoost, true, false);
    }

    @Transactional(readOnly = true)
    public List<RagChunk> searchEnhancedWithoutPrivate(String query,
                                                       Long courseId,
                                                       Long classId,
                                                       Integer limit,
                                                       Double distanceThreshold,
                                                       boolean enableKeywordBoost) {
        return searchEnhancedInternal(query, courseId, classId, null, limit, distanceThreshold, enableKeywordBoost, false, true);
    }

    private List<RagChunk> searchEnhancedInternal(String query,
                                                  Long courseId,
                                                  Long classId,
                                                  Long ownerId,
                                                  Integer limit,
                                                  Double distanceThreshold,
                                                  boolean enableKeywordBoost,
                                                  boolean includeOwnerlessForOwner,
                                                  boolean excludePrivateWithoutOwner) {
        String text = embeddingSupport.normalize(query);
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        int max = resolveLimit(limit);
        String vector = tryResolveQueryVector(text, "enhanced");
        if (vector == null) {
            return applyAiRerank(text,
                searchByKeyword(text, courseId, classId, ownerId, max, includeOwnerlessForOwner, excludePrivateWithoutOwner),
                max);
        }

        List<String> keywords = extractKeywords(text);
        double threshold = distanceThreshold != null ? distanceThreshold : distanceThresholdDefault;
        applyVectorSearchSessionSettings();
        List<RagChunk> results = searchEnhancedByVector(vector, courseId, classId, ownerId, max, threshold, enableKeywordBoost,
            keywords, includeOwnerlessForOwner, excludePrivateWithoutOwner);
        return applyAiRerank(text,
            supplementWithKeyword(results, text, max, () ->
                searchByKeyword(text, courseId, classId, ownerId, max, includeOwnerlessForOwner, excludePrivateWithoutOwner)),
            max);
    }

    /**
     * 学生可见范围内的课程增强检索：向量 + 关键词增强。
     */
    @Transactional(readOnly = true)
    public List<RagChunk> searchCourseVisibleEnhancedForStudent(String query,
                                                                Long courseId,
                                                                Long userId,
                                                                Integer limit,
                                                                Double distanceThreshold,
                                                                boolean enableKeywordBoost) {
        if (courseId == null || userId == null) {
            return List.of();
        }
        String text = embeddingSupport.normalize(query);
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        int max = resolveLimit(limit);
        String vector = tryResolveQueryVector(text, "student-enhanced");
        if (vector == null) {
            return applyAiRerank(text, searchCourseVisibleByKeyword(text, courseId, userId, max), max);
        }

        List<String> keywords = extractKeywords(text);
        double threshold = distanceThreshold != null ? distanceThreshold : distanceThresholdDefault;
        applyVectorSearchSessionSettings();
        List<RagChunk> results = searchCourseVisibleEnhancedByVector(vector, courseId, userId, max, threshold, enableKeywordBoost, keywords);
        return applyAiRerank(text,
            supplementWithKeyword(results, text, max, () -> searchCourseVisibleByKeyword(text, courseId, userId, max)),
            max);
    }

    private int resolveLimit(Integer limit) {
        return limit != null ? Math.max(1, Math.min(limit, 50)) : topK;
    }

    private String tryResolveQueryVector(String text, String scene) {
        try {
            List<List<Double>> embeddings = embeddingSupport.generateEmbeddings(List.of(text));
            if (embeddings.isEmpty()) {
                throw new BizException(500, "查询向量为空");
            }
            return embeddingSupport.toPgVector(embeddings.get(0));
        } catch (BizException ex) {
            if (!shouldFallbackToKeyword(ex)) {
                throw ex;
            }
            if (!keywordFallbackEnabled) {
                throw new BizException(503, "RAG 检索当前未接入可用 Embedding 模型");
            }
            log.warn("[RAG] vector unavailable, fallback to keyword | scene={} | code={} | msg={}",
                scene, ex.getCode(), ex.getMessage());
            return null;
        }
    }

    private boolean shouldFallbackToKeyword(BizException ex) {
        return ex.getCode() >= 500;
    }

    private List<RagChunk> searchByVector(String vector, Long courseId, Long classId, Long ownerId, int limit) {
        StringBuilder sql = new StringBuilder("""
            SELECT id, source, owner_id, course_id, class_id, visibility, content, meta,
                   (embedding <-> ?::vector) AS distance
            FROM qa_chunk
            WHERE 1=1
            """);
        List<Object> args = new ArrayList<>();
        args.add(vector);
        appendCommonFilters(sql, args, courseId, classId);
        appendOwnerFilter(sql, args, ownerId, true, false);
        sql.append(" ORDER BY embedding <-> ?::vector LIMIT ?");
        args.add(vector);
        args.add(limit);
        return tagRetrievalStage(queryChunks(sql.toString(), args), "vector");
    }

    private List<RagChunk> searchCourseVisibleByVector(String vector, Long courseId, Long userId, int limit) {
        String sql = """
            SELECT id, source, owner_id, course_id, class_id, visibility, content, meta,
                   (embedding <-> ?::vector) AS distance
            FROM qa_chunk
            WHERE course_id = ?
              AND COALESCE(visibility, 'course') IN ('course', 'private')
              AND (COALESCE(visibility, 'course') <> 'private' OR owner_id = ?)
            """ + PersonalPodcastChunks.READ_FILTER + """
            ORDER BY embedding <-> ?::vector
            LIMIT ?
            """;
        List<Object> args = List.of(vector, courseId, userId, userId, vector, limit);
        return tagRetrievalStage(queryChunks(sql, args), "vector");
    }

    private List<RagChunk> searchEnhancedByVector(String vector,
                                                  Long courseId,
                                                  Long classId,
                                                  Long ownerId,
                                                  int limit,
                                                  double threshold,
                                                  boolean enableKeywordBoost,
                                                  List<String> keywords,
                                                  boolean includeOwnerlessForOwner,
                                                  boolean excludePrivateWithoutOwner) {
        int fetchLimit = limit * (enableKeywordBoost ? 3 : 2);
        StringBuilder sql = new StringBuilder("""
            SELECT id, source, owner_id, course_id, class_id, visibility, content, meta,
                   (embedding <-> ?::vector) AS distance
            FROM qa_chunk
            WHERE (embedding <-> ?::vector) < ?
            """);
        List<Object> args = new ArrayList<>();
        args.add(vector);
        args.add(vector);
        args.add(threshold);
        appendCommonFilters(sql, args, courseId, classId);
        appendOwnerFilter(sql, args, ownerId, includeOwnerlessForOwner, excludePrivateWithoutOwner);
        appendOrderClause(sql, args, enableKeywordBoost ? buildKeywordTerms(keywords, null) : List.of(), vector, fetchLimit);
        return trimResults(tagRetrievalStage(queryChunks(sql.toString(), args), "vector-keyword-boost"), limit);
    }

    private List<RagChunk> searchCourseVisibleEnhancedByVector(String vector,
                                                               Long courseId,
                                                               Long userId,
                                                               int limit,
                                                               double threshold,
                                                               boolean enableKeywordBoost,
                                                               List<String> keywords) {
        int fetchLimit = limit * (enableKeywordBoost ? 3 : 2);
        StringBuilder sql = new StringBuilder("""
            SELECT id, source, owner_id, course_id, class_id, visibility, content, meta,
                   (embedding <-> ?::vector) AS distance
            FROM qa_chunk
            WHERE course_id = ?
              AND COALESCE(visibility, 'course') IN ('course', 'private')
              AND (COALESCE(visibility, 'course') <> 'private' OR owner_id = ?)
              AND (embedding <-> ?::vector) < ?
            """ + PersonalPodcastChunks.READ_FILTER);
        List<Object> args = new ArrayList<>();
        args.add(vector);
        args.add(courseId);
        args.add(userId);
        args.add(vector);
        args.add(threshold);
        args.add(userId);
        appendOrderClause(sql, args, enableKeywordBoost ? buildKeywordTerms(keywords, null) : List.of(), vector, fetchLimit);
        return trimResults(tagRetrievalStage(queryChunks(sql.toString(), args), "vector-keyword-boost"), limit);
    }

    private List<RagChunk> searchByKeyword(String text,
                                           Long courseId,
                                           Long classId,
                                           Long ownerId,
                                           int limit,
                                           boolean includeOwnerlessForOwner,
                                           boolean excludePrivateWithoutOwner) {
        List<String> terms = buildKeywordTerms(extractKeywords(text), text);
        StringBuilder sql = new StringBuilder("""
            SELECT id, source, owner_id, course_id, class_id, visibility, content, meta,
                   9.999999 AS distance
            FROM qa_chunk
            WHERE 1=1
            """);
        List<Object> args = new ArrayList<>();
        appendCommonFilters(sql, args, courseId, classId);
        appendOwnerFilter(sql, args, ownerId, includeOwnerlessForOwner, excludePrivateWithoutOwner);
        appendKeywordPredicate(sql, args, terms);
        appendKeywordOrder(sql, args, terms, limit);
        return trimResults(tagRetrievalStage(queryChunks(sql.toString(), args), "keyword"), limit);
    }

    private List<RagChunk> searchCourseVisibleByKeyword(String text, Long courseId, Long userId, int limit) {
        List<String> terms = buildKeywordTerms(extractKeywords(text), text);
        StringBuilder sql = new StringBuilder("""
            SELECT id, source, owner_id, course_id, class_id, visibility, content, meta,
                   9.999999 AS distance
            FROM qa_chunk
            WHERE course_id = ?
              AND COALESCE(visibility, 'course') IN ('course', 'private')
              AND (COALESCE(visibility, 'course') <> 'private' OR owner_id = ?)
            """ + PersonalPodcastChunks.READ_FILTER);
        List<Object> args = new ArrayList<>();
        args.add(courseId);
        args.add(userId);
        args.add(userId);
        appendKeywordPredicate(sql, args, terms);
        appendKeywordOrder(sql, args, terms, limit);
        return trimResults(tagRetrievalStage(queryChunks(sql.toString(), args), "keyword"), limit);
    }

    private void appendCommonFilters(StringBuilder sql, List<Object> args, Long courseId, Long classId) {
        if (courseId != null) {
            sql.append(" AND course_id = ?");
            args.add(courseId);
        }
        if (classId != null) {
            sql.append(" AND class_id = ?");
            args.add(classId);
        }
    }

    private void appendOwnerFilter(StringBuilder sql,
                                   List<Object> args,
                                   Long ownerId,
                                   boolean includeOwnerlessForOwner,
                                   boolean excludePrivateWithoutOwner) {
        sql.append(PersonalPodcastChunks.READ_FILTER);
        args.add(ownerId);
        if (ownerId != null) {
            sql.append(includeOwnerlessForOwner ? " AND (owner_id = ? OR owner_id IS NULL)" : " AND owner_id = ?");
            args.add(ownerId);
        } else if (excludePrivateWithoutOwner) {
            sql.append(" AND COALESCE(visibility, 'course') <> 'private'");
        }
    }

    private void appendKeywordPredicate(StringBuilder sql, List<Object> args, List<String> terms) {
        sql.append(" AND (");
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) {
                sql.append(" OR ");
            }
            sql.append("LOWER(content) LIKE ?");
            args.add("%" + terms.get(i) + "%");
        }
        sql.append(")");
    }

    private void appendKeywordOrder(StringBuilder sql, List<Object> args, List<String> terms, int limit) {
        sql.append(" ORDER BY ");
        appendKeywordScoreExpression(sql, args, terms);
        sql.append(" DESC, updated_at DESC, id DESC LIMIT ?");
        args.add(limit);
    }

    private void appendOrderClause(StringBuilder sql,
                                   List<Object> args,
                                   List<String> keywords,
                                   String vector,
                                   int limit) {
        sql.append(" ORDER BY ");
        if (keywords != null && !keywords.isEmpty()) {
            sql.append("CASE WHEN ");
            for (int i = 0; i < keywords.size(); i++) {
                if (i > 0) {
                    sql.append(" OR ");
                }
                sql.append("LOWER(content) LIKE ?");
                args.add("%" + keywords.get(i) + "%");
            }
            sql.append(" THEN 0 ELSE 1 END, ");
        }
        sql.append("embedding <-> ?::vector LIMIT ?");
        args.add(vector);
        args.add(limit);
    }

    private void appendKeywordScoreExpression(StringBuilder sql, List<Object> args, List<String> terms) {
        sql.append('(');
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) {
                sql.append(" + ");
            }
            sql.append("CASE WHEN LOWER(content) LIKE ? THEN 1 ELSE 0 END");
            args.add("%" + terms.get(i) + "%");
        }
        sql.append(')');
    }

    private List<String> buildKeywordTerms(List<String> extractedKeywords, String rawTextFallback) {
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        if (extractedKeywords != null) {
            for (String keyword : extractedKeywords) {
                if (StringUtils.hasText(keyword)) {
                    terms.add(keyword.trim().toLowerCase());
                }
            }
        }
        if (terms.isEmpty() && StringUtils.hasText(rawTextFallback)) {
            terms.add(rawTextFallback.trim().toLowerCase());
        }
        if (terms.isEmpty()) {
            return List.of();
        }
        return List.copyOf(terms);
    }

    private List<RagChunk> queryChunks(String sql, List<Object> args) {
        return jdbcTemplate.query(sql, args.toArray(), (rs, rowNum) -> new RagChunk(
            rs.getLong("id"),
            rs.getString("source"),
            getLong(rs.getObject("owner_id")),
            getLong(rs.getObject("course_id")),
            getLong(rs.getObject("class_id")),
            rs.getString("visibility"),
            rs.getString("content"),
            embeddingSupport.readJson(rs.getString("meta")),
            rs.getDouble("distance")
        ));
    }

    private List<RagChunk> applyAiRerank(String query, List<RagChunk> results, int limit) {
        List<RagChunk> deduplicated = trimResults(results, limit);
        if (!aiRerankEnabled || deduplicated.size() <= 1 || aiModelInvoker == null
            || aiModelInvoker.isMock() || !aiModelInvoker.hasChatModel()) {
            return deduplicated;
        }
        List<RagChunk> candidates = deduplicated.subList(0, Math.min(deduplicated.size(), aiRerankMaxCandidates));
        try {
            List<Message> messages = buildAiRerankMessages(query, candidates);
            String raw = aiModelInvoker.callWithTimeout("rag-rerank", () ->
                aiModelInvoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
            List<RagChunkDecision> decisions = parseChunkDecisions(raw);
            if (decisions.isEmpty()) {
                return deduplicated;
            }
            return reorderWithDecisions(deduplicated, decisions, limit);
        } catch (BizException ex) {
            log.warn("[RAG] ai rerank unavailable, keep original ranking | msg={}", ex.getMessage());
            return deduplicated;
        } catch (Exception ex) {
            log.warn("[RAG] ai rerank failed, keep original ranking | msg={}", ex.getMessage());
            return deduplicated;
        }
    }

    private List<Message> buildAiRerankMessages(String query, List<RagChunk> candidates) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(
            "你是学习平台的检索重排助手。请只输出 JSON 数组，每项格式为 " +
                "{\"id\":切片ID,\"score\":0到1之间的小数,\"reason\":\"不超过40字中文理由\"}。" +
                " 请按“能否直接支撑回答当前问题”排序，而不是按主题泛相关排序。" +
                " 优先保留：直接定义、结论、步骤、判定条件、与问题范围一致且信息密度高的内容。" +
                " 降低分数的情况：仅主题相关但不能直接回答、与其他切片高度重复、像目录标题、或只提供宽泛背景。"));
        StringBuilder builder = new StringBuilder();
        builder.append("用户问题：").append(query).append("\n\n候选切片：\n");
        for (int i = 0; i < candidates.size(); i++) {
            RagChunk chunk = candidates.get(i);
            builder.append(i + 1)
                .append(". id=").append(chunk.id())
                .append(" | source=").append(chunk.source())
                .append(" | distance=").append(chunk.distance())
                .append("\n   content=").append(trimContent(chunk.content(), rerankSnippetMaxLength))
                .append("\n");
        }
        messages.add(new UserMessage(builder.toString()));
        return messages;
    }

    private List<RagChunkDecision> parseChunkDecisions(String raw) {
        List<Map<String, Object>> rows = JsonUtils.parseList(raw);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<RagChunkDecision> decisions = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Long id = getLong(row.get("id"));
            if (id == null) {
                continue;
            }
            double score = readScore(row.get("score"));
            String reason = Optional.ofNullable(row.get("reason")).map(Object::toString).orElse("").trim();
            decisions.add(new RagChunkDecision(id, score, reason));
        }
        return decisions;
    }

    private List<RagChunk> reorderWithDecisions(List<RagChunk> results, List<RagChunkDecision> decisions, int limit) {
        Map<Long, RagChunkDecision> decisionMap = new HashMap<>();
        for (RagChunkDecision decision : decisions) {
            decisionMap.put(decision.id(), decision);
        }
        List<RagChunk> reordered = new ArrayList<>(results);
        reordered.sort(Comparator
            .comparingDouble((RagChunk chunk) -> decisionMap.getOrDefault(chunk.id(), RagChunkDecision.DEFAULT).score())
            .reversed()
            .thenComparingDouble(RagChunk::distance));
        List<RagChunk> enriched = new ArrayList<>(reordered.size());
        for (RagChunk chunk : reordered) {
            RagChunkDecision decision = decisionMap.get(chunk.id());
            String stage = decision == null
                ? Optional.ofNullable(chunk.meta()).map(meta -> meta.get("rankingStage")).map(Object::toString).orElse("retrieval")
                : "ai-rerank";
            enriched.add(withOperationalMeta(
                chunk,
                stage,
                decision == null ? null : decision.score(),
                decision == null ? null : decision.reason()
            ));
        }
        return trimResults(enriched, limit);
    }

    private double readScore(Object value) {
        if (value instanceof Number number) {
            return clampScore(number.doubleValue());
        }
        if (value instanceof String text) {
            try {
                return clampScore(Double.parseDouble(text.trim()));
            } catch (NumberFormatException ignored) {
                return 0d;
            }
        }
        return 0d;
    }

    private double clampScore(double value) {
        return Math.max(0d, Math.min(1d, value));
    }

    private String trimContent(String content, int maxLength) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        String normalized = content.trim().replaceAll("\\s+", " ");
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength) + "...";
    }

    private RagChunk withOperationalMeta(RagChunk chunk, String stage, Double aiScore, String aiReason) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (chunk.meta() != null) {
            meta.putAll(chunk.meta());
        }
        if (StringUtils.hasText(stage)) {
            meta.put("rankingStage", stage);
        }
        if (aiScore != null) {
            meta.put("aiRerankScore", aiScore);
        }
        if (StringUtils.hasText(aiReason)) {
            meta.put("aiRerankReason", aiReason);
        }
        return new RagChunk(
            chunk.id(),
            chunk.source(),
            chunk.ownerId(),
            chunk.courseId(),
            chunk.classId(),
            chunk.visibility(),
            chunk.content(),
            meta,
            chunk.distance()
        );
    }

    private List<RagChunk> tagRetrievalStage(List<RagChunk> chunks, String stage) {
        if (chunks == null || chunks.isEmpty()) {
            return List.of();
        }
        List<RagChunk> tagged = new ArrayList<>(chunks.size());
        for (RagChunk chunk : chunks) {
            tagged.add(withOperationalMeta(chunk, stage, null, null));
        }
        return tagged;
    }

    private void applyVectorSearchSessionSettings() {
        jdbcTemplate.execute("SET LOCAL ivfflat.probes = " + ivfflatProbes);
    }

    private List<RagChunk> supplementWithKeyword(List<RagChunk> baseResults,
                                                 String text,
                                                 int limit,
                                                 FallbackSearch fallbackSearch) {
        List<RagChunk> deduplicated = trimResults(baseResults, limit);
        int supplementTrigger = Math.min(limit, keywordSupplementMinResults);
        if (!keywordSupplementEnabled || deduplicated.size() >= supplementTrigger) {
            return deduplicated;
        }
        List<RagChunk> fallback = fallbackSearch.execute();
        return mergeResults(deduplicated, fallback, limit);
    }

    private List<RagChunk> trimResults(List<RagChunk> results, int limit) {
        List<RagChunk> deduplicated = deduplicateResults(results);
        if (deduplicated.size() <= limit) {
            return deduplicated;
        }
        return new ArrayList<>(deduplicated.subList(0, limit));
    }

    private List<RagChunk> mergeResults(List<RagChunk> primary, List<RagChunk> secondary, int limit) {
        List<RagChunk> merged = new ArrayList<>();
        Set<Long> ids = new LinkedHashSet<>();
        appendChunks(merged, ids, primary, limit);
        appendChunks(merged, ids, secondary, limit);
        return merged;
    }

    private void appendChunks(List<RagChunk> merged, Set<Long> ids, List<RagChunk> chunks, int limit) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        for (RagChunk chunk : chunks) {
            if (chunk == null) {
                continue;
            }
            if (chunk.id() != null && !ids.add(chunk.id())) {
                continue;
            }
            boolean duplicate = false;
            for (RagChunk existing : merged) {
                if (isSimilarContent(chunk.content(), existing.content())) {
                    duplicate = true;
                    break;
                }
            }
            if (duplicate) {
                continue;
            }
            merged.add(chunk);
            if (merged.size() >= limit) {
                return;
            }
        }
    }

    /**
     * 提取查询关键词（简单实现：分词 + 过滤停用词）。
     */
    private List<String> extractKeywords(String query) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }
        String[] tokens = query.split("[\\s,.?!;:，。？！；：、]+");
        List<String> keywords = new ArrayList<>();
        for (String token : tokens) {
            String clean = token.trim().toLowerCase();
            if (clean.length() >= 2 && !isStopWord(clean)) {
                keywords.add(clean);
            }
        }
        if (keywords.size() > keywordTermMax) {
            return keywords.subList(0, keywordTermMax);
        }
        return keywords;
    }

    /**
     * 简单停用词判断。
     */
    private boolean isStopWord(String word) {
        return List.of(
                "的", "是", "在", "了", "和", "与", "或", "这", "那", "有", "我", "你", "他",
                "the", "a", "an", "is", "are", "was", "were", "be", "been", "being",
                "have", "has", "had", "do", "does", "did", "will", "would", "could",
                "should", "may", "might", "can", "what", "how", "why", "when", "where",
                "which", "who", "whom", "this", "that", "these", "those", "i", "you", "he",
                "she", "it", "we", "they", "请问", "怎么", "如何", "什么", "为什么"
            )
            .contains(word);
    }

    /**
     * 基于内容相似度去重。
     */
    private List<RagChunk> deduplicateResults(List<RagChunk> results) {
        if (results == null || results.size() <= 1) {
            return results == null ? List.of() : new ArrayList<>(results);
        }
        List<RagChunk> deduplicated = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        for (RagChunk chunk : results) {
            if (chunk == null) {
                continue;
            }
            if (chunk.id() != null && !ids.add(chunk.id())) {
                continue;
            }
            boolean isDuplicate = false;
            for (RagChunk existing : deduplicated) {
                if (isSimilarContent(chunk.content(), existing.content())) {
                    isDuplicate = true;
                    break;
                }
            }
            if (!isDuplicate) {
                deduplicated.add(chunk);
            }
        }
        return deduplicated;
    }

    /**
     * 判断两段内容是否相似（简单实现：Jaccard 相似度）。
     */
    private boolean isSimilarContent(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        if (Objects.equals(a, b)) {
            return true;
        }
        Set<String> setA = tokenizeForSimilarity(a);
        Set<String> setB = tokenizeForSimilarity(b);
        Set<String> intersection = new HashSet<>(setA);
        intersection.retainAll(setB);
        Set<String> union = new HashSet<>(setA);
        union.addAll(setB);
        if (union.isEmpty()) {
            return false;
        }
        double jaccard = (double) intersection.size() / union.size();
        return jaccard >= deduplicateSimilarityThreshold;
    }

    private Set<String> tokenizeForSimilarity(String content) {
        String normalized = content.toLowerCase().trim().replaceAll("\\s+", " ");
        if (!StringUtils.hasText(normalized)) {
            return Set.of();
        }
        if (normalized.contains(" ")) {
            return Arrays.stream(normalized.split("\\s+"))
                .filter(StringUtils::hasText)
                .collect(LinkedHashSet::new, LinkedHashSet::add, LinkedHashSet::addAll);
        }
        Set<String> shingles = new LinkedHashSet<>();
        String compact = normalized.replaceAll("[\\p{Punct}\\p{IsPunctuation}，。！？、；：“”‘’（）()【】\\[\\]]+", "");
        if (!StringUtils.hasText(compact)) {
            return Set.of();
        }
        if (compact.length() <= 2) {
            shingles.add(compact);
            return shingles;
        }
        for (int i = 0; i < compact.length() - 1; i++) {
            shingles.add(compact.substring(i, i + 2));
        }
        return shingles;
    }

    private Long getLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (Exception ex) {
            return null;
        }
    }

    @FunctionalInterface
    private interface FallbackSearch {
        List<RagChunk> execute();
    }

    private record RagChunkDecision(Long id, double score, String reason) {
        private static final RagChunkDecision DEFAULT = new RagChunkDecision(null, 0d, "");
    }
}
