package com.example.learning.modules.knowledge.service;

import com.example.learning.ai.JsonUtils;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.learning.modules.knowledge.entity.KnowledgeEntity;
import com.example.learning.modules.knowledge.entity.KnowledgeRelation;
import com.example.learning.modules.knowledge.mapper.KnowledgeEntityMapper;
import com.example.learning.modules.knowledge.mapper.KnowledgeRelationMapper;
import com.example.learning.modules.knowledge.model.KnowledgeEntitySearchView;
import com.example.learning.modules.knowledge.model.KnowledgeRelatedEntityView;
import lombok.extern.slf4j.Slf4j;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.NoTransactionException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/**
 * 知识图谱服务
 * 提供实体识别、关系映射、图谱构建和语义搜索功能
 */
@Slf4j
@Service
public class KnowledgeGraphService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String EXTRACTION_TICKET_KEY_PREFIX = "knowledge-graph:extraction:";
    private static final DefaultRedisScript<Long> CONSUME_EXTRACTION_TICKET = new DefaultRedisScript<>("""
        if redis.call('GET', KEYS[1]) == ARGV[1] then
            return redis.call('DEL', KEYS[1])
        end
        return 0
        """, Long.class);
    private static final Set<String> ALLOWED_ENTITY_TYPES = Set.of("concept", "theorem", "formula", "example", "definition");
    private static final Set<String> ALLOWED_RELATION_TYPES = Set.of("prerequisite", "related", "extends", "contains");
    private static final Set<String> GENERIC_ENTITY_NAMES = Set.of("课程", "章节", "知识点", "例题", "内容", "教材", "课堂");
    private static final int MAX_EXTRACTED_ENTITIES = 12;
    private static final int MAX_EXTRACTED_RELATIONS = 18;
    private static final int MAX_ENTITY_DESCRIPTION_LENGTH = 72;
    private static final int MAX_EXTRACTION_CONTENT_LENGTH = 3600;

    private final ChatModel chatModel;
    private final EmbeddingModel embeddingModel;
    private final KnowledgeEntityMapper entityMapper;
    private final KnowledgeRelationMapper relationMapper;
    private final AdminSettingsService adminSettingsService;
    private final boolean mock;
    private final long timeoutMillis;
    private final long extractionTokenTtlMillis;
    private final int embeddingDim;
    private final boolean keywordFallbackEnabled;
    private final ExecutorService executorService;
    private final ConcurrentMap<String, ExtractionTicket> extractionTickets;
    private StringRedisTemplate redisTemplate;
    private MeterRegistry meterRegistry;

    @Value("${knowledge-graph.extraction-ticket.local-memory-fallback-enabled:false}")
    private boolean localTicketFallbackEnabled;

    public KnowledgeGraphService(
            ObjectProvider<ChatModel> chatModelProvider,
            ObjectProvider<EmbeddingModel> embeddingModelProvider,
            ObjectProvider<KnowledgeEntityMapper> entityMapperProvider,
            ObjectProvider<KnowledgeRelationMapper> relationMapperProvider,
            @Value("${ai.mock-enabled:true}") boolean mock,
            @Value("${knowledge-graph.extract-timeout-millis:${ai.timeout-millis:30000}}") long timeoutMillis,
            @Value("${knowledge-graph.extraction-token-ttl-millis:900000}") long extractionTokenTtlMillis,
            @Value("${knowledge-graph.search.keyword-fallback-enabled:true}") boolean keywordFallbackEnabled,
            @Value("${knowledge-graph.embedding-dim:${rag.embedding-dim:1536}}") int embeddingDim,
            AdminSettingsService adminSettingsService) {
        this.chatModel = chatModelProvider.getIfAvailable();
        this.embeddingModel = embeddingModelProvider.getIfAvailable();
        this.entityMapper = entityMapperProvider.getIfAvailable();
        this.relationMapper = relationMapperProvider.getIfAvailable();
        this.adminSettingsService = Objects.requireNonNull(adminSettingsService);
        this.mock = mock;
        this.timeoutMillis = timeoutMillis;
        this.extractionTokenTtlMillis = Math.max(extractionTokenTtlMillis, 60_000L);
        this.keywordFallbackEnabled = keywordFallbackEnabled;
        this.embeddingDim = Math.max(1, embeddingDim);
        this.executorService = Executors.newFixedThreadPool(2);
        this.extractionTickets = new ConcurrentHashMap<>();
        if (!this.mock && this.chatModel == null) {
            log.warn("[KnowledgeGraph] ChatModel missing while mock mode disabled; extraction will return unavailable errors.");
        }
        if (!this.mock && this.embeddingModel == null) {
            log.warn("[KnowledgeGraph] EmbeddingModel missing while mock mode disabled; semantic search will {}.",
                this.keywordFallbackEnabled ? "degrade to keyword mode" : "return unavailable errors");
        }
    }

    @Autowired(required = false)
    public void setRedisTemplate(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    /**
     * 从文本中提取知识实体
     */
    public EntityExtractionResult extractEntities(Long courseId, String content) {
        return extractEntities(courseId, content, null, null);
    }

    public EntityExtractionResult extractEntities(Long courseId, String content, Long principalId, String role) {
        requireAiEnabled();
        long startTime = System.currentTimeMillis();
        
        if (mock) {
            return buildUnavailableExtractionResult(startTime, "当前环境未接入真实 AI 抽取能力，禁止保存模拟知识图谱。");
        }
        if (chatModel == null) {
            throw new BizException(503, "知识图谱抽取暂不可用，请先配置 AI 模型后重试");
        }

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("""
            你是一名教育领域的知识工程师，请从给定教学内容中提取知识实体与关系。

            只允许提取文本中明确出现、或可由原文直接一句话证明的知识实体。
            禁止根据常识补充原文未出现的概念、公式、定理、例题或关系。
            如果实体类型、关系类型或关系方向无法确定，请不要输出该项。
            不要输出过于宽泛的实体，如“课程”“章节”“知识点”“例题”“内容”“教材”“课堂”等泛词。
            实体名称必须优先使用最小闭包的核心概念名：
            - 若原文出现“X 的定义 / 原理 / 发展阶段 / 常见应用”，实体名称输出“X”，这些修饰词写入 description。
            - 若原文出现常见英文缩写且语义明确，优先归一为课程中的标准中文概念，如 AI -> 人工智能。
            - 不要把“第一部分”“第二部分”“案例”“场景”“通勤”“课前”“课后”等章节结构词、场景词单独当成实体。
            - 若原文明确出现支撑性术语，如“标签”“交叉验证”“精确率”“召回率”“F1 指标”，可以作为 concept 实体保留。
            description 只保留基于原文的简短描述，不超过 30 个汉字。
            最多输出 12 个实体、18 个关系；信息不足时允许返回空数组。

            关系方向必须满足：
            - prerequisite: source 是 target 的前置知识
            - contains: source 包含 target
            - extends: source 是对 target 的扩展或延伸
            - related: 仅在存在明确语义关联时使用

            输出要求：只输出严格 JSON
            {
              "entities": [
                {
                  "name": "实体名称",
                  "type": "concept|theorem|formula|example|definition",
                  "description": "简要描述",
                  "importance": 1-5
                }
              ],
              "relations": [
                {
                  "source": "源实体名称",
                  "target": "目标实体名称",
                  "type": "prerequisite|related|extends|contains",
                  "strength": 0.0-1.0
                }
              ]
            }
            
            实体类型说明：
            - concept: 核心概念
            - theorem: 定理定律
            - formula: 公式
            - example: 典型例题
            - definition: 定义
            
            不要输出 JSON 之外的任何说明文字。
            """));

        messages.add(new UserMessage("""
            请从以下教学内容中提取知识实体与关系。
            仅保留可直接支撑课程理解、练习或讲解的实体。

            教学内容：
            %s
            """.formatted(truncate(content, MAX_EXTRACTION_CONTENT_LENGTH))));
        
        log.info("[KnowledgeGraph] extract | courseId={} | contentLength={}", courseId, content.length());
        
        try {
            String raw = callWithTimeout(() -> chatModel.call(new Prompt(messages)).getResult().getOutput().getText());
            Map<String, Object> result = JsonUtils.parseJson(raw);
            
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> entities = (List<Map<String, Object>>) result.get("entities");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> relations = (List<Map<String, Object>>) result.get("relations");
            List<Map<String, Object>> extractedEntities = normalizeExtractedEntities(entities);
            List<Map<String, Object>> extractedRelations = normalizeExtractedRelations(relations, extractedEntities);
            String extractionToken = issueExtractionToken(courseId, principalId, role, extractedEntities, extractedRelations);
            
            return new EntityExtractionResult(
                extractedEntities,
                extractedRelations,
                System.currentTimeMillis() - startTime,
                false,
                null,
                extractionToken
            );
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("[KnowledgeGraph] extract failed", e);
            throw new BizException(503, "知识图谱抽取暂不可用，请稍后再试");
        }
    }

    /**
     * 保存提取的实体到数据库
     */
    @Transactional
    public SaveResult saveEntities(Long courseId,
                                  List<Map<String, Object>> entities,
                                  List<Map<String, Object>> relations,
                                  Boolean mockExtraction,
                                  String extractionToken,
                                  Long sectionId,
                                  Long resourceId) {
        return saveEntities(courseId, entities, relations, mockExtraction, extractionToken, sectionId, resourceId, null, null);
    }

    @Transactional
    public SaveResult saveEntities(Long courseId,
                                  List<Map<String, Object>> entities,
                                  List<Map<String, Object>> relations,
                                  Boolean mockExtraction,
                                  String extractionToken,
                                  Long sectionId,
                                  Long resourceId,
                                  Long principalId,
                                  String role) {
        requireAiEnabled();
        if (Boolean.TRUE.equals(mockExtraction)) {
            return new SaveResult(0, 0, "禁止保存模拟抽取结果，请接入真实 AI 后重试。");
        }
        if (!StringUtils.hasText(extractionToken)) {
            return new SaveResult(0, 0, "抽取结果已失效，请重新抽取后再保存。");
        }
        String resolvedExtractionToken = extractionToken.trim();
        if (entityMapper == null || relationMapper == null) {
            return new SaveResult(0, 0, "Mapper未配置");
        }
        if (entities == null || entities.isEmpty()) {
            return new SaveResult(0, 0, "请至少保留一个实体后再保存。");
        }

        cleanupExpiredExtractionTickets();
        LoadedExtractionTicket loaded = loadExtractionTicket(resolvedExtractionToken);
        ExtractionTicket ticket = loaded == null ? null : loaded.ticket();
        if (ticket == null || !Objects.equals(ticket.courseId(), courseId)) {
            return new SaveResult(0, 0, "抽取结果已失效或与当前课程不匹配，请重新抽取后再保存。");
        }
        if (!matchesPrincipal(ticket, principalId, role)) {
            return new SaveResult(0, 0, "抽取结果已失效或与当前账号不匹配，请重新抽取后再保存。");
        }

        List<Map<String, Object>> safeEntities = entities != null ? entities : List.of();
        List<Map<String, Object>> safeRelations = relations != null ? relations : List.of();
        String schemaError = validateSchema(safeEntities, safeRelations);
        if (schemaError != null) {
            return new SaveResult(0, 0, schemaError);
        }
        String validationError = validateExtractionPayload(ticket, safeEntities, safeRelations);
        if (validationError != null) {
            return new SaveResult(0, 0, validationError);
        }

        requireAiEnabled();
        if (!consumeExtractionTicket(resolvedExtractionToken, loaded)) {
            return new SaveResult(0, 0, "抽取结果已过期或已被使用，请重新抽取后再保存。");
        }
        registerExtractionTicketRollback(resolvedExtractionToken, loaded);

        int entityCount = 0;
        int relationCount = 0;
        String error = null;
        Map<String, Long> nameToId = new HashMap<>();

        // All names in this call share one course/section/resource scope. Use the
        // database's LOWER(name), as in the V7 unique identity, rather than Java
        // case folding. Equal identities retain input order and per-input counts.
        List<Integer> entityOrder;
        try {
            entityOrder = entityMapper.orderSaveIndices(safeEntities.stream()
                .map(entity -> normalizeText(entity.get("name"))).toList());
            if (entityOrder == null || entityOrder.size() != safeEntities.size()
                || new HashSet<>(entityOrder).size() != safeEntities.size()
                || entityOrder.stream().anyMatch(index -> index == null || index < 0 || index >= safeEntities.size())) {
                throw new IllegalStateException("知识实体保存顺序无效");
            }
        } catch (Exception ex) {
            log.warn("[KnowledgeGraph] order entity save failed", ex);
            markRollbackOnlyIfPossible();
            return new SaveResult(0, 0, normalizeSaveError(ex));
        }

        // 保存实体
        for (Integer entityIndex : entityOrder) {
            Map<String, Object> e = safeEntities.get(entityIndex);
            requireAiEnabled();
            try {
                KnowledgeEntity entity = new KnowledgeEntity();
                entity.setCourseId(courseId);
                entity.setSectionId(sectionId);
                entity.setResourceId(resourceId);
                entity.setName(normalizeText(e.get("name")));
                entity.setType(normalizeEntityType(e.get("type"), false));
                entity.setDescription(normalizeDescription(e.get("description")));
                entity.setImportance(clamp(getIntValue(e, "importance", 3), 1, 5));
                entity.setCreatedAt(LocalDateTime.now());
                entity.setUpdatedAt(LocalDateTime.now());

                KnowledgeEntity existing = entityMapper.findByScopeAndName(
                    courseId,
                    sectionId,
                    resourceId,
                    entity.getName()
                );
                if (existing != null) {
                    entity.setId(existing.getId());
                    entityMapper.updateCoreFields(
                        existing.getId(),
                        entity.getType(),
                        entity.getDescription(),
                        entity.getImportance()
                    );
                } else {
                    entityMapper.upsertScopedEntity(entity);
                }
                enrichEntityEmbedding(entity);
                nameToId.put(normalizeText(entity.getName()), entity.getId());
                entityCount++;
            } catch (AiDisabledException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("[KnowledgeGraph] save entity failed: {}", e.get("name"), ex);
                error = normalizeSaveError(ex);
                markRollbackOnlyIfPossible();
                return new SaveResult(0, 0, error);
            }
        }

        // Preserve payload order for repeated relation pairs. Any shared relation
        // also shares endpoint rows, whose locks were acquired in one order above.
        // 保存关系
        for (Map<String, Object> r : safeRelations) {
            requireAiEnabled();
            try {
                String sourceName = normalizeText(r.get("source"));
                String targetName = normalizeText(r.get("target"));
                Long sourceId = nameToId.get(sourceName);
                Long targetId = nameToId.get(targetName);
                
                if (sourceId != null && targetId != null) {
                    KnowledgeRelation relation = new KnowledgeRelation();
                    relation.setSourceId(sourceId);
                    relation.setTargetId(targetId);
                    relation.setRelationType(normalizeRelationType(r.get("type"), false));
                    relation.setStrength(clamp(getDoubleValue(r, "strength", 0.5), 0.0, 1.0));
                    relation.setCreatedAt(LocalDateTime.now());

                    KnowledgeRelation existing = relationMapper.findByPair(
                        sourceId,
                        targetId,
                        relation.getRelationType()
                    );
                    if (existing != null) {
                        relationMapper.updateStrength(existing.getId(), relation.getStrength());
                    } else {
                        relationMapper.insert(relation);
                    }
                    relationCount++;
                }
            } catch (Exception ex) {
                log.warn("[KnowledgeGraph] save relation failed", ex);
                error = normalizeSaveError(ex);
                markRollbackOnlyIfPossible();
                return new SaveResult(0, 0, error);
            }
        }

        return new SaveResult(entityCount, relationCount, error);
    }

    private String normalizeSaveError(Exception ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        if (message == null) {
            message = ex.getMessage();
        }
        if (root instanceof SQLException sqlException) {
            if ("23505".equals(sqlException.getSQLState())) {
                return "保存失败：知识实体或关系已存在，请刷新图谱后重试。";
            }
            if ("23503".equals(sqlException.getSQLState())) {
                return "保存失败：引用的课程、章节、资源或实体已失效，请刷新后重试。";
            }
        }
        if (root instanceof SQLException sqlException && "42703".equals(sqlException.getSQLState()) && message != null) {
            String lowered = message.toLowerCase(Locale.ROOT);
            if (lowered.contains("section_id") || lowered.contains("resource_id")) {
                return "保存失败：数据库表 knowledge_entity 缺少字段 section_id/resource_id，请更新表结构后重试。";
            }
        }
        return message != null ? message : "保存失败：未知错误";
    }

    /**
     * 获取课程的知识图谱数据（用于前端D3.js可视化）
     */
    public GraphData getGraphData(Long courseId) {
        if (entityMapper == null || relationMapper == null) {
            log.warn("[KnowledgeGraph] graph data unavailable because mapper is missing, courseId={}", courseId);
            return emptyGraphData();
        }

        List<KnowledgeEntity> entities = entityMapper.findByCourseId(courseId);
        if (entities == null || entities.isEmpty()) {
            log.info("[KnowledgeGraph] graph data empty, courseId={}", courseId);
            return emptyGraphData();
        }
        List<KnowledgeRelation> relations = relationMapper.findByCourseId(courseId);

        // 转换为前端D3.js格式
        List<Map<String, Object>> nodes = entities.stream().map(e -> {
            Map<String, Object> node = new HashMap<>();
            node.put("id", e.getId());
            node.put("name", e.getName());
            node.put("type", e.getType());
            node.put("description", e.getDescription());
            node.put("importance", e.getImportance());
            node.put("sectionId", e.getSectionId());
            node.put("resourceId", e.getResourceId());
            return node;
        }).collect(Collectors.toList());

        List<Map<String, Object>> links = relations.stream().map(r -> {
            Map<String, Object> link = new HashMap<>();
            link.put("source", r.getSourceId());
            link.put("target", r.getTargetId());
            link.put("type", r.getRelationType());
            link.put("strength", r.getStrength());
            return link;
        }).collect(Collectors.toList());

        return new GraphData(nodes, links, false);
    }

    /**
     * 语义搜索：基于关键词查找相关知识点
     */
    public List<KnowledgeEntitySearchView> semanticSearch(Long courseId, String query, int limit) {
        requireAiEnabled();
        if (entityMapper == null) {
            return List.of();
        }
        String normalizedQuery = normalizeText(query);
        if (!StringUtils.hasText(normalizedQuery)) {
            return List.of();
        }
        int resolvedLimit = Math.max(1, limit);
        List<KnowledgeEntity> results;
        if (!mock && embeddingModel != null) {
            try {
                String vector = generateEmbeddingVector(normalizedQuery);
                results = entityMapper.searchByEmbedding(courseId, vector, resolvedLimit);
            } catch (BizException ex) {
                if (ex instanceof AiDisabledException || ex.getCode() < 500) {
                    throw ex;
                }
                if (!keywordFallbackEnabled) {
                    throw new BizException(503, "知识图谱语义搜索当前未接入可用向量能力");
                }
                log.warn("[KnowledgeGraph] semantic vector unavailable, fallback to keyword | courseId={} msg={}",
                    courseId, ex.getMessage());
                results = entityMapper.searchByKeyword(courseId, normalizedQuery);
            }
        } else {
            if (!keywordFallbackEnabled && (!mock || embeddingModel == null)) {
                throw new BizException(503, "知识图谱语义搜索当前未接入可用向量能力");
            }
            results = entityMapper.searchByKeyword(courseId, normalizedQuery);
        }
        return results.stream()
            .limit(resolvedLimit)
            .map(e -> new KnowledgeEntitySearchView(
                e.getId(),
                e.getName(),
                e.getType(),
                e.getDescription(),
                e.getImportance(),
                e.getSectionId(),
                e.getResourceId()
            ))
            .collect(Collectors.toList());
    }

    /**
     * 获取知识点的关联实体
     */
    public List<KnowledgeRelatedEntityView> getRelatedEntities(Long entityId) {
        if (entityMapper == null || relationMapper == null) {
            return List.of();
        }

        List<KnowledgeRelation> relations = relationMapper.findByEntityId(entityId);
        Set<Long> relatedIds = new HashSet<>();
        
        for (KnowledgeRelation r : relations) {
            relatedIds.add(r.getSourceId());
            relatedIds.add(r.getTargetId());
        }
        relatedIds.remove(entityId);

        if (relatedIds.isEmpty()) {
            return List.of();
        }

        Map<Long, KnowledgeEntity> entityMap = entityMapper.selectBatchIds(relatedIds).stream()
            .collect(Collectors.toMap(KnowledgeEntity::getId, e -> e));

        return relatedIds.stream()
            .map(id -> {
                KnowledgeEntity entity = entityMap.get(id);
                if (entity == null) {
                    return null;
                }

                String relType = relations.stream()
                    .filter(r -> r.getSourceId().equals(id) || r.getTargetId().equals(id))
                    .map(KnowledgeRelation::getRelationType)
                    .findFirst()
                    .orElse("related");

                return new KnowledgeRelatedEntityView(
                    entity.getId(),
                    entity.getName(),
                    entity.getType(),
                    relType
                );
            })
            .filter(Objects::nonNull)
            .collect(Collectors.toList());
    }

    private EntityExtractionResult buildUnavailableExtractionResult(long startTime, String message) {
        return new EntityExtractionResult(
            List.of(),
            List.of(),
            System.currentTimeMillis() - startTime,
            true,
            message,
            null
        );
    }

    private GraphData emptyGraphData() {
        return new GraphData(List.of(), List.of(), false);
    }

    private void enrichEntityEmbedding(KnowledgeEntity entity) {
        if (entity == null || entity.getId() == null) {
            return;
        }
        String semanticText = buildSemanticText(entity.getName(), entity.getType(), entity.getDescription());
        if (!StringUtils.hasText(semanticText)) {
            return;
        }
        if (embeddingModel == null) {
            entity.setEmbedding(semanticText);
            entityMapper.updateEmbeddingText(entity.getId(), semanticText);
            return;
        }
        String vector = generateEmbeddingVector(semanticText);
        entity.setEmbedding(semanticText);
        entity.setEmbeddingVector(vector);
        entityMapper.updateEmbedding(entity.getId(), semanticText, vector);
    }

    private String generateEmbeddingVector(String text) {
        requireAiEnabled();
        try {
            List<float[]> embeddings = embeddingModel.embed(List.of(text));
            if (embeddings == null || embeddings.isEmpty() || embeddings.get(0) == null || embeddings.get(0).length == 0) {
                throw new BizException(500, "知识图谱向量生成失败");
            }
            if (embeddings.get(0).length != embeddingDim) {
                throw new BizException(503, "知识图谱向量维度不匹配，期望 " + embeddingDim + "，实际 " + embeddings.get(0).length);
            }
            return toPgVector(embeddings.get(0));
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(503, "知识图谱语义检索当前不可用：" + ex.getMessage());
        }
    }

    private String buildSemanticText(String name, String type, String description) {
        String normalizedName = normalizeText(name);
        String normalizedType = normalizeEntityType(type, false);
        String normalizedDescription = normalizeText(description);
        if (!StringUtils.hasText(normalizedName)) {
            return normalizedDescription;
        }
        String typeLabel = switch (normalizedType) {
            case "theorem" -> "定理";
            case "formula" -> "公式";
            case "example" -> "例题";
            case "definition" -> "定义";
            default -> "概念";
        };
        if (!StringUtils.hasText(normalizedDescription)) {
            return normalizedName + "；类型：" + typeLabel;
        }
        return normalizedName + "；类型：" + typeLabel + "；说明：" + normalizedDescription;
    }

    private String toPgVector(float[] values) {
        StringBuilder builder = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(BigDecimal.valueOf(values[i]).setScale(8, RoundingMode.HALF_UP).toPlainString());
        }
        builder.append(']');
        return builder.toString();
    }

    // ========== Helper Methods ==========

    private void requireAiEnabled() {
        try {
            adminSettingsService.requireAiEnabled();
        } catch (BizException ex) {
            if (ex.getCode() != 503) throw ex;
            throw new AiDisabledException(ex.getMessage());
        }
    }

    // Keep deliberate administrative shutdown separate from provider-failure fallbacks.
    private static final class AiDisabledException extends BizException {
        private AiDisabledException(String message) {
            super(503, message);
        }
    }

    private <T> T callWithTimeout(Callable<T> callable) {
        RuntimeException lastError = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            Future<T> future = executorService.submit(() -> {
                requireAiEnabled();
                return callable.call();
            });
            try {
                return future.get(timeoutMillis, TimeUnit.MILLISECONDS);
            } catch (TimeoutException ex) {
                future.cancel(true);
                lastError = new RuntimeException("AI调用超时", ex);
                log.warn("[KnowledgeGraph] extract timeout | attempt={} | timeoutMillis={}", attempt, timeoutMillis);
            } catch (InterruptedException ex) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                throw new RuntimeException("AI调用被中断", ex);
            } catch (ExecutionException ex) {
                future.cancel(true);
                Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                if (cause instanceof AiDisabledException disabled) throw disabled;
                if (attempt < 2 && isRetriableAiFailure(cause)) {
                    log.warn("[KnowledgeGraph] extract retry | attempt={} | msg={}", attempt, cause.getMessage());
                    sleepQuietly(300L);
                    continue;
                }
                throw new RuntimeException("AI调用失败: " + cause.getMessage(), cause);
            } catch (Exception ex) {
                future.cancel(true);
                throw new RuntimeException("AI调用失败: " + ex.getMessage(), ex);
            }
            if (attempt < 2) {
                sleepQuietly(300L);
            }
        }
        throw lastError == null ? new RuntimeException("AI调用失败: 未知错误") : lastError;
    }

    private boolean isRetriableAiFailure(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String lowered = message.toLowerCase(Locale.ROOT);
                if (lowered.contains("timeout")
                    || lowered.contains("timed out")
                    || lowered.contains("handshake")
                    || lowered.contains("remote host terminated")
                    || lowered.contains("error while extracting response")
                    || lowered.contains("connection reset")
                    || lowered.contains("i/o error")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }

    private int getIntValue(Map<String, Object> map, String key, int defaultValue) {
        Object value = map.get(key);
        if (value instanceof Number num) return num.intValue();
        if (value instanceof String text && StringUtils.hasText(text)) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    private double getDoubleValue(Map<String, Object> map, String key, double defaultValue) {
        Object value = map.get(key);
        if (value instanceof Number num) return num.doubleValue();
        if (value instanceof String text && StringUtils.hasText(text)) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    private List<Map<String, Object>> normalizeExtractedEntities(List<Map<String, Object>> entities) {
        if (entities == null || entities.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> normalized = new ArrayList<>();
        Set<String> seenNames = new LinkedHashSet<>();
        for (Map<String, Object> entity : entities) {
            if (normalized.size() >= MAX_EXTRACTED_ENTITIES) {
                break;
            }
            String name = normalizeText(entity.get("name"));
            if (!StringUtils.hasText(name) || isGenericEntityName(name) || !seenNames.add(name)) {
                continue;
            }
            Map<String, Object> sanitized = new LinkedHashMap<>();
            sanitized.put("name", name);
            sanitized.put("type", normalizeEntityType(entity.get("type"), false));
            sanitized.put("description", normalizeDescription(entity.get("description")));
            sanitized.put("importance", clamp(getIntValue(entity, "importance", 3), 1, 5));
            normalized.add(sanitized);
        }
        return normalized;
    }

    private List<Map<String, Object>> normalizeExtractedRelations(List<Map<String, Object>> relations,
                                                                  List<Map<String, Object>> entities) {
        if (relations == null || relations.isEmpty() || entities == null || entities.isEmpty()) {
            return List.of();
        }
        Set<String> entityNames = collectEntityNames(entities);
        List<Map<String, Object>> normalized = new ArrayList<>();
        Set<String> seenRelations = new LinkedHashSet<>();
        for (Map<String, Object> relation : relations) {
            if (normalized.size() >= MAX_EXTRACTED_RELATIONS) {
                break;
            }
            String source = normalizeText(relation.get("source"));
            String target = normalizeText(relation.get("target"));
            if (!StringUtils.hasText(source) || !StringUtils.hasText(target)) {
                continue;
            }
            if (!entityNames.contains(source) || !entityNames.contains(target)) {
                continue;
            }
            Map<String, Object> sanitized = new LinkedHashMap<>();
            sanitized.put("source", source);
            sanitized.put("target", target);
            sanitized.put("type", normalizeRelationType(relation.get("type"), false));
            sanitized.put("strength", clamp(getDoubleValue(relation, "strength", 0.5), 0.0, 1.0));
            String signature = buildRelationSignature(sanitized);
            if (!StringUtils.hasText(signature) || !seenRelations.add(signature)) {
                continue;
            }
            normalized.add(sanitized);
        }
        return normalized;
    }

    private String issueExtractionToken(Long courseId,
                                        Long principalId,
                                        String role,
                                        List<Map<String, Object>> entities,
                                        List<Map<String, Object>> relations) {
        Set<String> entitySignatures = collectEntitySignatures(entities, false);
        if (entitySignatures.isEmpty()) {
            return null;
        }
        cleanupExpiredExtractionTickets();
        String token = UUID.randomUUID().toString();
        ExtractionTicket ticket = new ExtractionTicket(
            courseId,
            principalId,
            normalizeRole(role),
            Set.copyOf(entitySignatures),
            Set.copyOf(collectRelationSignatures(relations, false)),
            System.currentTimeMillis() + extractionTokenTtlMillis
        );
        if (!saveExtractionTicket(token, ticket)) {
            throw new BizException(503, "知识图谱抽取结果暂不可保存，请稍后重试");
        }
        return token;
    }

    private void cleanupExpiredExtractionTickets() {
        long now = System.currentTimeMillis();
        extractionTickets.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
    }

    private String validateExtractionPayload(ExtractionTicket ticket,
                                             List<Map<String, Object>> entities,
                                             List<Map<String, Object>> relations) {
        Set<String> submittedEntitySignatures;
        Set<String> submittedRelationSignatures;
        try {
            submittedEntitySignatures = collectEntitySignatures(entities, true);
            submittedRelationSignatures = collectRelationSignatures(relations, true);
        } catch (IllegalArgumentException ex) {
            return "保存失败：抽取结果格式异常，请重新抽取后再保存。";
        }
        if (submittedEntitySignatures.size() != entities.size()) {
            return "保存失败：提交的实体存在重复或无效项，请调整预览后重试。";
        }
        if (submittedRelationSignatures.size() != relations.size()) {
            return "保存失败：提交的关系存在重复或无效项，请调整预览后重试。";
        }
        if (!ticket.entitySignatures().containsAll(submittedEntitySignatures)) {
            return "保存失败：提交的实体与抽取结果不一致，请重新抽取后再保存。";
        }

        Set<String> submittedEntityNames = collectEntityNames(entities);
        if (!ticket.relationSignatures().containsAll(submittedRelationSignatures)) {
            return "保存失败：提交的关系与抽取结果不一致，请重新抽取后再保存。";
        }

        for (Map<String, Object> relation : relations) {
            String source = normalizeText(relation.get("source"));
            String target = normalizeText(relation.get("target"));
            if (!submittedEntityNames.contains(source) || !submittedEntityNames.contains(target)) {
                return "保存失败：关系引用了未保存的实体，请调整预览后重试。";
            }
        }
        return null;
    }

    private Set<String> collectEntitySignatures(List<Map<String, Object>> entities, boolean strict) {
        Set<String> signatures = new LinkedHashSet<>();
        if (entities == null) {
            return signatures;
        }
        for (Map<String, Object> entity : entities) {
            String signature = buildEntitySignature(entity);
            if (!StringUtils.hasText(signature)) {
                if (strict) {
                    throw new IllegalArgumentException("ENTITY");
                }
                continue;
            }
            signatures.add(signature);
        }
        return signatures;
    }

    private Set<String> collectRelationSignatures(List<Map<String, Object>> relations, boolean strict) {
        Set<String> signatures = new LinkedHashSet<>();
        if (relations == null) {
            return signatures;
        }
        for (Map<String, Object> relation : relations) {
            String signature = buildRelationSignature(relation);
            if (!StringUtils.hasText(signature)) {
                if (strict) {
                    throw new IllegalArgumentException("RELATION");
                }
                continue;
            }
            signatures.add(signature);
        }
        return signatures;
    }

    private Set<String> collectEntityNames(List<Map<String, Object>> entities) {
        if (entities == null || entities.isEmpty()) {
            return Set.of();
        }
        return entities.stream()
            .map(item -> normalizeText(item.get("name")))
            .filter(StringUtils::hasText)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String validateSchema(List<Map<String, Object>> entities, List<Map<String, Object>> relations) {
        for (Map<String, Object> entity : entities) {
            if (!StringUtils.hasText(normalizeText(entity.get("name")))) {
                return "保存失败：实体名称不能为空。";
            }
            if (!StringUtils.hasText(normalizeEntityType(entity.get("type"), true))) {
                return "保存失败：实体类型仅支持 concept/theorem/formula/example/definition。";
            }
            String description = normalizeDescription(entity.get("description"));
            if (description.length() > MAX_ENTITY_DESCRIPTION_LENGTH) {
                return "保存失败：实体 description 长度不能超过 " + MAX_ENTITY_DESCRIPTION_LENGTH + " 个字符。";
            }
            int importance = getIntValue(entity, "importance", 3);
            if (importance < 1 || importance > 5) {
                return "保存失败：实体 importance 仅支持 1-5。";
            }
        }
        for (Map<String, Object> relation : relations) {
            if (!StringUtils.hasText(normalizeText(relation.get("source")))
                || !StringUtils.hasText(normalizeText(relation.get("target")))) {
                return "保存失败：关系必须包含 source 和 target。";
            }
            if (!StringUtils.hasText(normalizeRelationType(relation.get("type"), true))) {
                return "保存失败：关系类型仅支持 prerequisite/related/extends/contains。";
            }
            double strength = getDoubleValue(relation, "strength", 0.5);
            if (strength < 0.0 || strength > 1.0) {
                return "保存失败：关系 strength 仅支持 0-1。";
            }
        }
        return null;
    }

    private String buildEntitySignature(Map<String, Object> entity) {
        if (entity == null) {
            return null;
        }
        String name = normalizeText(entity.get("name"));
        if (!StringUtils.hasText(name)) {
            return null;
        }
        return String.join("||",
            name,
            normalizeEntityType(entity.get("type"), false),
            normalizeDescription(entity.get("description")),
            String.valueOf(clamp(getIntValue(entity, "importance", 3), 1, 5))
        );
    }

    private String buildRelationSignature(Map<String, Object> relation) {
        if (relation == null) {
            return null;
        }
        String source = normalizeText(relation.get("source"));
        String target = normalizeText(relation.get("target"));
        if (!StringUtils.hasText(source) || !StringUtils.hasText(target)) {
            return null;
        }
        return String.join("||",
            source,
            target,
            normalizeRelationType(relation.get("type"), false),
            normalizeDecimal(clamp(getDoubleValue(relation, "strength", 0.5), 0.0, 1.0))
        );
    }

    private String normalizeEntityType(Object value, boolean strict) {
        String normalized = normalizeText(value).toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "concept", "theorem", "formula", "example", "definition" -> normalized;
            case "term", "topic", "knowledge", "knowledge_point", "point" -> strict ? null : "concept";
            case "law", "principle", "rule" -> strict ? null : "theorem";
            case "equation", "expression" -> strict ? null : "formula";
            case "case", "demo" -> strict ? null : "example";
            case "define", "glossary" -> strict ? null : "definition";
            default -> strict ? null : "concept";
        };
    }

    private String normalizeRelationType(Object value, boolean strict) {
        String normalized = normalizeText(value).toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "prerequisite", "related", "extends", "contains" -> normalized;
            case "depends_on", "dependency", "precondition" -> strict ? null : "prerequisite";
            case "associate", "association", "same_as", "similar" -> strict ? null : "related";
            case "extend", "extension" -> strict ? null : "extends";
            case "include", "belongs_to", "part_of", "has_part" -> strict ? null : "contains";
            default -> strict ? null : "related";
        };
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private boolean matchesPrincipal(ExtractionTicket ticket, Long principalId, String role) {
        if (ticket.principalId() == null && !StringUtils.hasText(ticket.role())) {
            return true;
        }
        return Objects.equals(ticket.principalId(), principalId)
            && Objects.equals(ticket.role(), normalizeRole(role));
    }

    private boolean saveExtractionTicket(String token, ExtractionTicket ticket) {
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(
                    EXTRACTION_TICKET_KEY_PREFIX + token,
                    MAPPER.writeValueAsString(ticket),
                    Duration.ofMillis(extractionTokenTtlMillis)
                );
                incrementTicketMetric("redis.success");
                return true;
            } catch (JsonProcessingException ex) {
                return handleTicketStorageFailure("serialize", ex);
            } catch (Exception ex) {
                return handleTicketStorageFailure("persist", ex);
            }
        }
        if (!localTicketFallbackEnabled) {
            log.warn("[KnowledgeGraph] Redis unavailable for extraction ticket; local fallback disabled");
            incrementTicketMetric("fallback.disabled");
            return false;
        }
        extractionTickets.put(token, ticket);
        log.warn("[KnowledgeGraph] Redis unavailable for extraction ticket; fallback to memory enabled");
        incrementTicketMetric("fallback.enabled");
        return true;
    }

    private LoadedExtractionTicket loadExtractionTicket(String token) {
        if (redisTemplate != null) {
            try {
                String payload = redisTemplate.opsForValue().get(EXTRACTION_TICKET_KEY_PREFIX + token);
                if (StringUtils.hasText(payload)) {
                    incrementTicketMetric("redis.success");
                    ExtractionTicket ticket = MAPPER.readValue(payload, ExtractionTicket.class);
                    return ticket.expiresAt() <= System.currentTimeMillis()
                        ? null : new LoadedExtractionTicket(ticket, payload);
                }
            } catch (Exception ex) {
                incrementTicketMetric("redis.failure");
                incrementTicketMetric("fallback.disabled");
                log.warn("[KnowledgeGraph] load extraction ticket from redis failed; refusing uncertain consumption", ex);
                return null;
            }
        }
        if (!localTicketFallbackEnabled) {
            incrementTicketMetric("fallback.disabled");
            return null;
        }
        ExtractionTicket ticket = extractionTickets.get(token);
        if (ticket == null) return null;
        if (ticket.expiresAt() <= System.currentTimeMillis()) {
            extractionTickets.remove(token, ticket);
            return null;
        }
        return new LoadedExtractionTicket(ticket, null);
    }

    private boolean handleTicketStorageFailure(String operation,
                                               Exception ex) {
        incrementTicketMetric("redis.failure");
        // SET may have succeeded before a timeout. Never issue a second consumable
        // copy in memory; explicit local fallback is only safe without Redis.
        log.warn("[KnowledgeGraph] {} extraction ticket failed; refusing ambiguous storage", operation, ex);
        incrementTicketMetric("fallback.disabled");
        return false;
    }

    private void incrementTicketMetric(String outcome) {
        if (meterRegistry != null) {
            meterRegistry.counter("knowledge.graph.extraction.ticket", "outcome", outcome).increment();
        }
    }

    private boolean consumeExtractionTicket(String token, LoadedExtractionTicket loaded) {
        if (loaded == null || loaded.ticket().expiresAt() <= System.currentTimeMillis()) return false;
        if (loaded.redisPayload() != null) {
            if (redisTemplate == null) return false;
            try {
                Long consumed = redisTemplate.execute(CONSUME_EXTRACTION_TICKET,
                    List.of(EXTRACTION_TICKET_KEY_PREFIX + token), loaded.redisPayload());
                if (!Long.valueOf(1L).equals(consumed)) return false;
                extractionTickets.remove(token, loaded.ticket());
                return true;
            } catch (Exception ex) {
                log.warn("[KnowledgeGraph] consume extraction ticket from redis failed; refusing database writes", ex);
                throw new BizException(503, "抽取令牌消费未确认，请重新抽取后再保存");
            }
        }
        return extractionTickets.remove(token, loaded.ticket());
    }

    /**
     * Restore a consumed ticket when the surrounding SQL transaction is known to roll back.
     * This closes the ordinary application failure window; a process crash or an unavailable
     * Redis instance during the callback still requires a fresh extraction.
     */
    private void registerExtractionTicketRollback(String token, LoadedExtractionTicket loaded) {
        if (loaded == null || !TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) {
                    return;
                }
                restoreExtractionTicket(token, loaded);
            }
        });
    }

    private void restoreExtractionTicket(String token, LoadedExtractionTicket loaded) {
        long ttlMillis = loaded.ticket().expiresAt() - System.currentTimeMillis();
        if (ttlMillis <= 0) {
            incrementTicketMetric("restore.expired");
            return;
        }
        if (loaded.redisPayload() != null) {
            if (redisTemplate == null) {
                incrementTicketMetric("restore.unavailable");
                log.warn("[KnowledgeGraph] cannot restore extraction ticket after rollback because Redis is unavailable");
                return;
            }
            try {
                Boolean restored = redisTemplate.opsForValue().setIfAbsent(
                    EXTRACTION_TICKET_KEY_PREFIX + token,
                    loaded.redisPayload(),
                    Duration.ofMillis(ttlMillis)
                );
                if (Boolean.TRUE.equals(restored)) {
                    incrementTicketMetric("restore.success");
                } else {
                    incrementTicketMetric("restore.already-present");
                }
            } catch (Exception ex) {
                incrementTicketMetric("restore.failure");
                log.warn("[KnowledgeGraph] failed to restore extraction ticket after SQL rollback", ex);
            }
            return;
        }
        if (localTicketFallbackEnabled) {
            extractionTickets.putIfAbsent(token, loaded.ticket());
            incrementTicketMetric("restore.success");
        } else {
            incrementTicketMetric("restore.unavailable");
        }
    }

    private String normalizeText(Object value) {
        if (value == null) {
            return "";
        }
        return value.toString().trim().replaceAll("\\s+", " ");
    }

    private String normalizeDescription(Object value) {
        return trimToLength(normalizeText(value), MAX_ENTITY_DESCRIPTION_LENGTH);
    }

    private String trimToLength(String text, int maxLength) {
        if (!StringUtils.hasText(text) || text.length() <= maxLength) {
            return text == null ? "" : text;
        }
        return text.substring(0, maxLength);
    }

    private boolean isGenericEntityName(String name) {
        String normalized = normalizeText(name);
        return GENERIC_ENTITY_NAMES.contains(normalized);
    }

    private String normalizeDecimal(double value) {
        return BigDecimal.valueOf(value)
            .setScale(3, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString();
    }

    private String normalizeRole(String role) {
        if (!StringUtils.hasText(role)) {
            return null;
        }
        String normalized = role.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring("ROLE_".length());
        }
        return normalized;
    }

    private void markRollbackOnlyIfPossible() {
        try {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        } catch (NoTransactionException ignored) {
            // Direct unit tests may instantiate the service without a transactional proxy.
        }
    }

    // ========== Result Records ==========

    public record EntityExtractionResult(
        List<Map<String, Object>> entities,
        List<Map<String, Object>> relations,
        long durationMs,
        boolean mock,
        String message,
        String extractionToken
    ) {}

    public record SaveResult(
        int entityCount,
        int relationCount,
        String error
    ) {}

    public record GraphData(
        List<Map<String, Object>> nodes,
        List<Map<String, Object>> links,
        boolean mock
    ) {}

    private record LoadedExtractionTicket(ExtractionTicket ticket, String redisPayload) {}

    private record ExtractionTicket(
        Long courseId,
        Long principalId,
        String role,
        Set<String> entitySignatures,
        Set<String> relationSignatures,
        long expiresAt
    ) {}
}
