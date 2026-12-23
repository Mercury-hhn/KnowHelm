package com.example.learning.modules.knowledge;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.knowledge.service.KnowledgeGraphService;
import com.example.learning.modules.knowledge.service.KnowledgeGraphService.EntityExtractionResult;
import com.example.learning.modules.knowledge.service.KnowledgeGraphService.SaveResult;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Real PostgreSQL transactions, Redis extraction tickets and JWT/MockMvc authorization.
 * Only external chat/embedding providers are stubs; this is not socket HTTP or AI-quality evidence.
 */
@TestPropertySource(properties = {
    "ai.mock-enabled=false",
    "spring.ai.openai.chat.enabled=false",
    "spring.ai.openai.embedding.enabled=false",
    "knowledge-graph.extraction-ticket.local-memory-fallback-enabled=false"
})
class KnowledgeGraphSavePostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired KnowledgeGraphService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired StringRedisTemplate redis;
    @Autowired TokenService tokens;
    @Autowired CacheManager caches;
    @MockBean EmbeddingModel embeddingModel;

    private final List<Long> ownedUsers = new ArrayList<>();
    private final List<Long> ownedCourses = new ArrayList<>();
    private final List<String> ticketKeys = new ArrayList<>();
    private String marker;
    private long teacher;
    private long outsider;
    private long student;
    private long admin;
    private long course;
    private long otherCourse;
    private String teacherBearer;

    @BeforeEach
    void fixture() {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class))
            .isEqualTo("learning_core_20261030");
        assertThat(jdbc.queryForObject("SELECT inet_server_port()", Integer.class)).isEqualTo(55438);
        String expectedSchema = System.getenv("GRAPH_ORDER_EXPECTED_SCHEMA");
        if (expectedSchema != null) {
            assertThat(jdbc.queryForObject("SELECT current_schemas(false)::text", String.class))
                .as("original regression must not fall back to public business tables").isEqualTo("{" + expectedSchema + "}");
            System.out.println("[GRAPH-ORDER-ORIGINAL-SCOPE] " + expectedSchema);
        }
        assertThat(AopUtils.isAopProxy(service)).as("save must use the real transaction proxy").isTrue();
        marker = "graph_pg_" + UUID.randomUUID().toString().replace("-", "");
        teacher = user("teacher", "TEACHER");
        outsider = user("outsider", "TEACHER");
        student = user("student", "STUDENT");
        admin = user("admin", "ADMIN");
        course = course("main");
        otherCourse = course("other");
        teacherBearer = bearer(teacher, "TEACHER");
        successfulEmbeddings();
    }

    @AfterEach
    void cleanup() {
        for (String key : ticketKeys) {
            redis.delete(key);
            assertThat(redis.hasKey(key)).isFalse();
        }
        for (Long id : ownedCourses) {
            assertThat(jdbc.update("DELETE FROM course WHERE id=? AND teacher_id=? AND title LIKE ?", id, teacher, marker + "%"))
                .as("exact owned course was removed").isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE id=?", Long.class, id)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_entity WHERE course_id=?", Long.class, id)).isZero();
        }
        for (Long id : ownedUsers) {
            caches.getCache("userStatus").evict(id);
            assertThat(jdbc.update("DELETE FROM users WHERE id=? AND username LIKE ?", id, marker + "%"))
                .as("exact owned user was removed").isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id=?", Long.class, id)).isZero();
        }
    }

    @Test
    void distinctTicketsForExistingEntitiesSerializeBeforeWritingOneRelation() throws Exception {
        EntityExtractionResult initial = extract("GraphAlpha", "GraphBeta", .2);
        assertSaved(save(initial, List.of()), 2, 0);
        List<Long> originalIds = entityIds();
        EntityExtractionResult first = extract("GraphAlpha", "GraphBeta", .4);
        EntityExtractionResult second = extract("GraphAlpha", "GraphBeta", .8);

        List<SaveResult> results = saveWhileFirstTransactionIsUncommitted(first, second);

        results.forEach(result -> assertSaved(result, 2, 1));
        assertThat(entityIds()).containsExactlyElementsOf(originalIds);
        assertSingleRelation(.8);
        assertConsumed(first);
        assertConsumed(second);
    }

    @Test
    void distinctTicketsForNewEntitiesConvergeWithoutUniqueConstraintFailure() throws Exception {
        EntityExtractionResult first = extract("GraphAlpha", "GraphBeta", .4);
        EntityExtractionResult second = extract("GraphAlpha", "GraphBeta", .8);

        List<SaveResult> results = saveWhileFirstTransactionIsUncommitted(first, second);

        results.forEach(result -> assertSaved(result, 2, 1));
        assertThat(entityIds()).hasSize(2);
        assertSingleRelation(.8);
        assertConsumed(first);
        assertConsumed(second);
    }

    @Test
    void caseVariantNamesUseTheSameScopeIdentityAsTheDatabaseUniqueIndex() throws Exception {
        EntityExtractionResult initial = extract("GraphAlpha", "GraphBeta", .4);
        assertSaved(save(initial, initial.relations()), 2, 1);
        List<Long> originalIds = entityIds();
        long originalRelationId = relationId();
        EntityExtractionResult variant = extract("graphalpha", "graphbeta", .8);

        assertSaved(save(variant, variant.relations()), 2, 1);

        assertThat(entityIds()).containsExactlyElementsOf(originalIds);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT lower(name)) FROM knowledge_entity WHERE course_id=?",
            Long.class, course)).isEqualTo(2);
        assertSingleRelation(.8);
        assertThat(relationId()).isEqualTo(originalRelationId);
        assertConsumed(variant);
    }

    @Test
    void providerFailureAfterAnInsertRollsBackAllRowsAndRestoresTheSameTicketForExplicitRetry() throws Exception {
        EntityExtractionResult extraction = extract("GraphAlpha", "GraphBeta", .6);
        AtomicInteger embeddingCalls = new AtomicInteger();
        when(embeddingModel.embed(anyList())).thenAnswer(invocation -> {
            if (embeddingCalls.incrementAndGet() == 2) {
                throw new IllegalStateException("synthetic embedding outage");
            }
            return List.of(vector());
        });

        SaveResult failed = save(extraction, extraction.relations());

        assertThat(embeddingCalls.get()).as("failure happens after the first entity was inserted and enriched").isEqualTo(2);
        assertThat(failed.entityCount()).isZero();
        assertThat(failed.relationCount()).isZero();
        assertThat(failed.error()).contains("synthetic embedding outage");
        assertThat(entityIds()).isEmpty();
        assertThat(relationCount()).isZero();
        assertThat(redis.hasKey(ticketKey(extraction))).as("actual rollback callback restores the Redis ticket").isTrue();

        successfulEmbeddings();
        assertSaved(save(extraction, extraction.relations()), 2, 1);
        assertSingleRelation(.6);
        assertConsumed(extraction);
        SaveResult duplicate = save(extraction, extraction.relations());
        assertThat(duplicate.entityCount()).isZero();
        assertThat(duplicate.relationCount()).isZero();
        assertThat(duplicate.error()).isNotBlank();
        assertThat(entityIds()).hasSize(2);
        assertSingleRelation(.6);
    }

    @Test
    void missingReferencedSectionIsNotMisreportedAsMissingSchemaAndDoesNotConsumeTheTicket() throws Exception {
        EntityExtractionResult extraction = extract("GraphAlpha", "GraphBeta", .6);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM section WHERE id=?", Long.class, Long.MAX_VALUE)).isZero();

        SaveResult failed = service.saveEntities(course, extraction.entities(), extraction.relations(), false,
            extraction.extractionToken(), Long.MAX_VALUE, null, teacher, "TEACHER");

        assertThat(failed.entityCount()).isZero();
        assertThat(failed.relationCount()).isZero();
        assertThat(failed.error()).contains("引用").doesNotContain("缺少字段");
        assertThat(entityIds()).isEmpty();
        assertThat(redis.hasKey(ticketKey(extraction))).isTrue();
        assertSaved(save(extraction, extraction.relations()), 2, 1);
        assertSingleRelation(.6);
        assertConsumed(extraction);
    }

    @Test
    void courseAccountRoleAndMockRejectionsDoNotConsumeTheOwnersTicketOrWriteRows() throws Exception {
        EntityExtractionResult extraction = extract("GraphAlpha", "GraphBeta", .6);
        Map<String, Object> request = saveRequest(course, extraction, false);

        mockMvc.perform(post("/api/knowledge-graph/save").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer(outsider, "TEACHER"))
                .content(objectMapper.writeValueAsBytes(request)))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(post("/api/knowledge-graph/save").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer(student, "STUDENT"))
                .content(objectMapper.writeValueAsBytes(request)))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        // The owner can write this second course, so this reaches ticket/course binding rather than an earlier ACL.
        rejectedSave(teacherBearer, saveRequest(otherCourse, extraction, false));
        // ADMIN bypasses the course ACL, but cannot reuse a ticket issued to the teacher's distinct account.
        rejectedSave(bearer(admin, "ADMIN"), request);
        rejectedSave(teacherBearer, saveRequest(course, extraction, true));

        assertThat(entityIds()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_entity WHERE course_id=?", Long.class, otherCourse)).isZero();
        assertThat(redis.hasKey(ticketKey(extraction))).isTrue();
        assertSaved(save(extraction, extraction.relations()), 2, 1);
        assertSingleRelation(.6);
    }

    private void rejectedSave(String bearer, Map<String, Object> request) throws Exception {
        mockMvc.perform(post("/api/knowledge-graph/save").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer).content(objectMapper.writeValueAsBytes(request)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.entityCount").value(0))
            .andExpect(jsonPath("$.data.relationCount").value(0))
            .andExpect(jsonPath("$.data.error").isNotEmpty());
    }

    private EntityExtractionResult extract(String source, String target, double strength) throws Exception {
        List<Map<String, Object>> entities = List.of(entity(source), entity(target));
        List<Map<String, Object>> relations = List.of(Map.of("source", source, "target", target,
            "type", "related", "strength", strength));
        String output = objectMapper.writeValueAsString(Map.of("entities", entities, "relations", relations));
        when(chatModel.call(any(Prompt.class)))
            .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(output)))));
        var result = mockMvc.perform(post("/api/knowledge-graph/extract").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", teacherBearer).content(objectMapper.writeValueAsBytes(Map.of(
                    "courseId", course, "content", source + " and " + target + " are related synthetic concepts."))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.mock").value(false)).andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        EntityExtractionResult extraction = objectMapper.treeToValue(data, EntityExtractionResult.class);
        assertThat(extraction.extractionToken()).isNotBlank();
        assertThat(extraction.entities()).hasSize(2);
        assertThat(extraction.relations()).hasSize(1);
        ticketKeys.add(ticketKey(extraction));
        assertThat(redis.hasKey(ticketKey(extraction))).isTrue();
        assertThat(redis.getExpire(ticketKey(extraction))).isPositive();
        return extraction;
    }

    private List<SaveResult> saveWhileFirstTransactionIsUncommitted(EntityExtractionResult firstExtraction,
                                                                   EntityExtractionResult secondExtraction) throws Exception {
        assertThat(firstExtraction.extractionToken()).isNotEqualTo(secondExtraction.extractionToken());
        var callers = Executors.newFixedThreadPool(2);
        CountDownLatch firstSaved = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        AtomicInteger firstPid = new AtomicInteger();
        AtomicInteger secondPid = new AtomicInteger();
        try {
            var first = callers.submit(() -> transaction().execute(status -> {
                firstPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                SaveResult result = save(firstExtraction, firstExtraction.relations());
                assertSaved(result, 2, 1);
                firstSaved.countDown();
                await(releaseFirst);
                return result;
            }));
            assertThat(firstSaved.await(15, TimeUnit.SECONDS)).as("first save holds an uncommitted real SQL transaction").isTrue();
            AtomicReference<SaveResult> secondResult = new AtomicReference<>();
            var second = callers.submit(() -> {
                try {
                    return transaction().execute(status -> {
                        secondPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                        secondStarted.countDown();
                        SaveResult result = save(secondExtraction, secondExtraction.relations());
                        secondResult.set(result);
                        return result;
                    });
                } catch (UnexpectedRollbackException ex) {
                    // Preserve the service's concrete failure for assertions when its participating transaction rolls back.
                    assertThat(secondResult.get()).isNotNull();
                    assertThat(secondResult.get().error()).isNotBlank();
                    return secondResult.get();
                }
            });
            assertThat(secondStarted.await(15, TimeUnit.SECONDS)).isTrue();
            assertThat(secondPid.get()).isNotEqualTo(firstPid.get());
            boolean waiting = false;
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (!waiting && System.nanoTime() < deadline) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE pid=? AND wait_event_type='Lock')
                    """, Boolean.class, secondPid.get()));
                if (!waiting) Thread.sleep(25);
            }
            assertThat(waiting).as("second independent connection really waits on the uncommitted save").isTrue();
            assertThat(second.isDone()).isFalse();
            releaseFirst.countDown();
            return List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        } finally {
            releaseFirst.countDown();
            callers.shutdownNow();
            assertThat(callers.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        }
    }

    private TransactionTemplate transaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        transaction.setTimeout(30);
        return transaction;
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(25, TimeUnit.SECONDS)) throw new IllegalStateException("synthetic transaction coordination timeout");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private SaveResult save(EntityExtractionResult extraction, List<Map<String, Object>> relations) {
        return service.saveEntities(course, extraction.entities(), relations, false, extraction.extractionToken(),
            null, null, teacher, "TEACHER");
    }

    private Map<String, Object> saveRequest(long courseId, EntityExtractionResult extraction, boolean mock) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("courseId", courseId);
        request.put("entities", extraction.entities());
        request.put("relations", extraction.relations());
        request.put("mock", mock);
        request.put("extractionToken", extraction.extractionToken());
        return request;
    }

    private static Map<String, Object> entity(String name) {
        return Map.of("name", name, "type", "concept", "description", "Synthetic concept " + name, "importance", 3);
    }

    private void successfulEmbeddings() {
        when(embeddingModel.embed(anyList())).thenAnswer(invocation -> List.of(vector()));
    }

    private static float[] vector() {
        float[] vector = new float[1536];
        vector[0] = 1.0f;
        return vector;
    }

    private long user(String suffix, String role) {
        long id = jdbc.queryForObject("INSERT INTO users(username,role,created_at) VALUES (?,?,now()) RETURNING id",
            Long.class, marker + "_" + suffix, role);
        ownedUsers.add(id);
        return id;
    }

    private long course(String suffix) {
        long id = jdbc.queryForObject("INSERT INTO course(title,teacher_id,status,created_at) VALUES (?,?,1,now()) RETURNING id",
            Long.class, marker + "_" + suffix, teacher);
        ownedCourses.add(id);
        return id;
    }

    private String bearer(long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        return "Bearer " + tokens.generateTokenPair(user).accessToken();
    }

    private List<Long> entityIds() {
        return jdbc.queryForList("SELECT id FROM knowledge_entity WHERE course_id=? ORDER BY id", Long.class, course);
    }

    private long relationCount() {
        return jdbc.queryForObject("""
            SELECT count(*) FROM knowledge_relation r
            WHERE EXISTS (SELECT 1 FROM knowledge_entity e WHERE e.course_id=? AND e.id=r.source_id)
            """, Long.class, course);
    }

    private void assertSingleRelation(double strength) {
        assertThat(relationCount()).isEqualTo(1);
        Map<String, Object> relation = jdbc.queryForMap("""
            SELECT r.source_id, r.target_id, r.relation_type, r.strength FROM knowledge_relation r
            JOIN knowledge_entity e ON e.id=r.source_id WHERE e.course_id=?
            """, course);
        Long source = jdbc.queryForObject("SELECT id FROM knowledge_entity WHERE course_id=? AND lower(name)='graphalpha'",
            Long.class, course);
        Long target = jdbc.queryForObject("SELECT id FROM knowledge_entity WHERE course_id=? AND lower(name)='graphbeta'",
            Long.class, course);
        assertThat(relation).containsEntry("source_id", source).containsEntry("target_id", target)
            .containsEntry("relation_type", "related").containsEntry("strength", strength);
    }

    private long relationId() {
        return jdbc.queryForObject("""
            SELECT r.id FROM knowledge_relation r
            JOIN knowledge_entity e ON e.id=r.source_id WHERE e.course_id=?
            """, Long.class, course);
    }

    private static void assertSaved(SaveResult result, int entities, int relations) {
        assertThat(result.error()).isNull();
        assertThat(result.entityCount()).isEqualTo(entities);
        assertThat(result.relationCount()).isEqualTo(relations);
    }

    private void assertConsumed(EntityExtractionResult extraction) {
        assertThat(redis.hasKey(ticketKey(extraction))).isFalse();
    }

    private static String ticketKey(EntityExtractionResult extraction) {
        return "knowledge-graph:extraction:" + extraction.extractionToken();
    }
}


/** Isolated-schema reverse-order regression; the original six public-fixture tests above remain unchanged. */
class KnowledgeGraphReverseOrderPostgresTest {
    private org.springframework.jdbc.datasource.DriverManagerDataSource administrator;
    private JdbcTemplate adminJdbc;
    private JdbcTemplate scopedJdbc;
    private org.springframework.jdbc.datasource.DataSourceTransactionManager manager;
    private org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory redisFactory;
    private StringRedisTemplate scopedRedis;
    private KnowledgeGraphService target;
    private KnowledgeGraphService isolatedService;
    private org.springframework.ai.chat.model.ChatModel scopedChat;
    private EmbeddingModel scopedEmbedding;
    private String schema;
    private final long actor = 424242424242L;
    private final long scopeCourse = 515151515151L;
    private final List<String> ownedTickets = new ArrayList<>();
    private final List<Map<String, Object>> sqlErrors = new java.util.concurrent.CopyOnWriteArrayList<>();
    private java.nio.file.Path evidence;

    @BeforeEach
    void isolatedFixture() throws Exception {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "");
        java.net.URI address = java.net.URI.create(url.substring("jdbc:".length()));
        assertThat(address.getHost()).isIn("127.0.0.1", "localhost");
        assertThat(address.getPort()).isEqualTo(55438);
        assertThat(address.getPath()).isEqualTo("/learning_core_20261030");
        String base = url.split("\\?", 2)[0];
        String user = System.getenv().getOrDefault("TEST_DB_USERNAME", "postgres");
        String password = System.getenv().getOrDefault("TEST_DB_PASSWORD", "");
        administrator = new org.springframework.jdbc.datasource.DriverManagerDataSource(base, user, password);
        adminJdbc = new JdbcTemplate(administrator);
        schema = "graph_order_" + UUID.randomUUID().toString().replace("-", "");
        adminJdbc.execute("CREATE SCHEMA " + schema);
        var raw = new org.springframework.jdbc.datasource.DriverManagerDataSource(base + "?currentSchema=" + schema, user, password);
        javax.sql.DataSource source = trackedSource(raw);
        scopedJdbc = new JdbcTemplate(source);
        assertThat(scopedJdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo(schema);
        assertThat(scopedJdbc.queryForObject("SELECT current_schemas(false)::text", String.class)).isEqualTo("{" + schema + "}");
        scopedJdbc.execute("CREATE TABLE users(id bigint PRIMARY KEY, role text NOT NULL)");
        scopedJdbc.execute("CREATE TABLE course(id bigint PRIMARY KEY, teacher_id bigint REFERENCES users(id))");
        scopedJdbc.update("INSERT INTO users(id,role) VALUES (?, 'TEACHER')", actor);
        scopedJdbc.update("INSERT INTO course(id,teacher_id) VALUES (?,?)", scopeCourse, actor);
        // Read shared table metadata only. Own identity sequences must not advance public sequences.
        scopedJdbc.execute("CREATE DOMAIN vector AS public.vector");
        for (String table : List.of("knowledge_entity", "knowledge_relation")) {
            scopedJdbc.execute("CREATE TABLE " + table + " (LIKE public." + table + " INCLUDING ALL)");
            String identity = scopedJdbc.queryForObject("SELECT is_identity FROM information_schema.columns WHERE table_schema=? AND table_name=? AND column_name='id'", String.class, schema, table);
            if (!"YES".equals(identity)) {
                scopedJdbc.execute("ALTER TABLE " + table + " ALTER COLUMN id DROP DEFAULT");
                scopedJdbc.execute("ALTER TABLE " + table + " ALTER COLUMN id ADD GENERATED BY DEFAULT AS IDENTITY");
            }
            assertThat(scopedJdbc.queryForObject("SELECT pg_get_serial_sequence(?, 'id')", String.class, schema + "." + table)).startsWith(schema + ".");
        }
        scopedJdbc.execute("ALTER TABLE knowledge_entity ADD FOREIGN KEY(course_id) REFERENCES course(id)");
        scopedJdbc.execute("ALTER TABLE knowledge_relation ADD FOREIGN KEY(source_id) REFERENCES knowledge_entity(id) ON DELETE CASCADE");
        scopedJdbc.execute("ALTER TABLE knowledge_relation ADD FOREIGN KEY(target_id) REFERENCES knowledge_entity(id) ON DELETE CASCADE");
        manager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(source);
        var configuration = new com.baomidou.mybatisplus.core.MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new org.apache.ibatis.mapping.Environment("owned-graph-order", new org.mybatis.spring.transaction.SpringManagedTransactionFactory(), source));
        configuration.addMapper(com.example.learning.modules.knowledge.mapper.KnowledgeEntityMapper.class);
        configuration.addMapper(com.example.learning.modules.knowledge.mapper.KnowledgeRelationMapper.class);
        var sessions = new org.mybatis.spring.SqlSessionTemplate(new com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder().build(configuration));
        scopedChat = org.mockito.Mockito.mock(org.springframework.ai.chat.model.ChatModel.class);
        scopedEmbedding = org.mockito.Mockito.mock(EmbeddingModel.class);
        var beans = new org.springframework.beans.factory.support.StaticListableBeanFactory();
        beans.addBean("chat", scopedChat);
        beans.addBean("embedding", scopedEmbedding);
        beans.addBean("entities", sessions.getMapper(com.example.learning.modules.knowledge.mapper.KnowledgeEntityMapper.class));
        beans.addBean("relations", sessions.getMapper(com.example.learning.modules.knowledge.mapper.KnowledgeRelationMapper.class));
        target = new KnowledgeGraphService(beans.getBeanProvider(org.springframework.ai.chat.model.ChatModel.class),
            beans.getBeanProvider(EmbeddingModel.class),
            beans.getBeanProvider(com.example.learning.modules.knowledge.mapper.KnowledgeEntityMapper.class),
            beans.getBeanProvider(com.example.learning.modules.knowledge.mapper.KnowledgeRelationMapper.class),
            false, 5000, 900000, true, 1536,
            org.mockito.Mockito.mock(com.example.learning.modules.admin.service.AdminSettingsService.class));
        String redisHost = System.getenv().getOrDefault("TEST_REDIS_HOST", "127.0.0.1");
        int redisPort = Integer.parseInt(System.getenv().getOrDefault("TEST_REDIS_PORT", "56380"));
        assertThat(redisHost).isIn("127.0.0.1", "localhost");
        assertThat(redisPort).isEqualTo(56380);
        var redisConfiguration = new org.springframework.data.redis.connection.RedisStandaloneConfiguration(redisHost, redisPort);
        String redisPassword = System.getenv().getOrDefault("TEST_REDIS_PASSWORD", "");
        if (!redisPassword.isEmpty()) redisConfiguration.setPassword(redisPassword);
        redisFactory = new org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory(redisConfiguration);
        redisFactory.afterPropertiesSet();
        scopedRedis = new StringRedisTemplate(redisFactory);
        scopedRedis.afterPropertiesSet();
        target.setRedisTemplate(scopedRedis);
        var proxy = new org.springframework.aop.framework.ProxyFactory(target);
        proxy.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(manager,
            new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        isolatedService = (KnowledgeGraphService) proxy.getProxy();
        assertThat(AopUtils.isAopProxy(isolatedService)).isTrue();
        ordinaryEmbedding();
        String directory = System.getenv().getOrDefault("GRAPH_ORDER_EVIDENCE_DIR", "");
        if (!directory.isBlank()) {
            evidence = java.nio.file.Path.of(directory).resolve(schema);
            java.nio.file.Files.createDirectories(evidence);
            Map<String, Object> collation = scopedJdbc.queryForMap("SELECT c.collname,c.collprovider,c.collisdeterministic FROM pg_attribute a JOIN pg_collation c ON c.oid=a.attcollation WHERE a.attrelid=CAST(? AS regclass) AND a.attname='name'", schema + ".knowledge_entity");
            assertThat(collation.get("collisdeterministic")).isEqualTo(true);
            write("schema.json", Map.of("schema", schema, "searchPath", scopedJdbc.queryForObject("SELECT current_schemas(false)::text", String.class),
                "nameCollation", collation, "entityIndexes", scopedJdbc.queryForList("SELECT indexdef FROM pg_indexes WHERE schemaname=? AND tablename='knowledge_entity'", schema),
                "vectorAlias", "owned domain over existing public.vector; no public relation fallback"));
        }
    }

    @AfterEach
    void isolatedCleanup() throws Exception {
        for (String key : ownedTickets) {
            if (scopedRedis != null) {
                scopedRedis.delete(key);
                assertThat(scopedRedis.hasKey(key)).isFalse();
            }
        }
        if (target != null) {
            var executor = (java.util.concurrent.ExecutorService) org.springframework.test.util.ReflectionTestUtils.getField(target, "executorService");
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
        if (redisFactory != null) redisFactory.destroy();
        if (schema != null && schema.matches("graph_order_[a-f0-9]{32}")) {
            adminJdbc.execute("DROP SCHEMA " + schema + " CASCADE");
            assertThat(adminJdbc.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname=?", Long.class, schema)).isZero();
            write("cleanup.json", Map.of("schema", schema, "schemaRemoved", true, "ownedRedisKeysRemoved", ownedTickets.size(),
                "publicBusinessRowsWritten", false, "serviceExecutorStopped", true));
        }
    }

    @Test
    void reversedExistingEntityOrderMustNotDeadlock() throws Exception { reverseScenario(true); }

    @Test
    void reversedNewEntityOrderMustNotDeadlock() throws Exception { reverseScenario(false); }

    @Test
    void isolatedRollbackRestoresItsTicketForOneExplicitRetry() throws Exception {
        var extraction = extract(List.of("GraphAlpha", "GraphBeta"), "rollback", .6);
        AtomicInteger calls = new AtomicInteger();
        when(scopedEmbedding.embed(anyList())).thenAnswer(invocation -> {
            if (calls.incrementAndGet() == 2) throw new IllegalStateException("synthetic isolated embedding failure");
            return List.of(vector());
        });
        SaveResult failed = save(extraction);
        assertThat(calls.get()).isEqualTo(2);
        assertThat(failed.error()).contains("synthetic isolated embedding failure");
        assertThat(failed.entityCount()).isZero();
        assertThat(rows()).isEmpty();
        assertThat(relationRows()).isEmpty();
        assertThat(scopedRedis.hasKey(key(extraction))).isTrue();
        ordinaryEmbedding();
        assertSaved(save(extraction));
        assertThat(scopedRedis.hasKey(key(extraction))).isFalse();
        SaveResult repeated = save(extraction);
        assertThat(repeated.entityCount()).isZero();
        assertThat(repeated.error()).isNotBlank();
        assertThat(rows()).hasSize(2);
        assertThat(relationRows()).hasSize(1);
        assertGraphRelation(.6);
        write("rollback-retry.json", Map.of("firstAttemptFailed", true, "rowsAfterRollback", 0,
            "ticketRestored", true, "explicitRetries", 1, "repeatedConsumedTicketRejected", true));
    }

    @Test
    void databaseIdentityOrderingRetainsDuplicateInputCountsAndLastValues() throws Exception {
        var extraction = extract(List.of("GraphBeta", "GraphAlpha", "graphalpha"), "duplicates", .7);
        List<Map<String, Object>> repeated = new ArrayList<>(extraction.entities());
        repeated.add(extraction.entities().get(0));
        SaveResult rejected = isolatedService.saveEntities(scopeCourse, repeated, extraction.relations(), false,
            extraction.extractionToken(), null, null, actor, "TEACHER");
        assertThat(rejected.error()).contains("重复");
        assertThat(rows()).isEmpty();
        assertThat(scopedRedis.hasKey(key(extraction))).isTrue();
        SaveResult saved = save(extraction);
        assertThat(saved.error()).isNull();
        assertThat(saved.entityCount()).as("retain one count per submitted entity, including equal database identities").isEqualTo(3);
        assertThat(saved.relationCount()).isEqualTo(1);
        assertThat(rows()).hasSize(2);
        assertThat(scopedJdbc.queryForObject("SELECT description FROM knowledge_entity WHERE lower(name)='graphalpha'", String.class))
            .isEqualTo("duplicates graphalpha");
        assertGraphRelation(.7);
        assertThat(scopedRedis.hasKey(key(extraction))).isFalse();
        write("duplicates.json", Map.of("inputCount", 3, "entityRows", rows(), "relations", relationRows(),
            "originalCanonicalTieOrderPreserved", true, "ticketConsumed", true));
    }

    private void reverseScenario(boolean preexisting) throws Exception {
        if (preexisting) {
            var seed = extract(List.of("GraphAlpha", "GraphBeta"), "seed", .2);
            SaveResult seeded = isolatedService.saveEntities(scopeCourse, seed.entities(), List.of(), false, seed.extractionToken(), null, null, actor, "TEACHER");
            assertThat(seeded.error()).isNull();
            assertThat(seeded.entityCount()).isEqualTo(2);
        }
        List<Long> initialIds = ids();
        var firstExtraction = extract(List.of("GraphAlpha", "GraphBeta"), "first", .4);
        var secondExtraction = extract(List.of("GraphBeta", "GraphAlpha"), "second", .8);
        assertThat(firstExtraction.extractionToken()).isNotEqualTo(secondExtraction.extractionToken());
        CountDownLatch firstReached = new CountDownLatch(1);
        CountDownLatch secondReached = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        var pids = new java.util.concurrent.ConcurrentHashMap<String, Integer>();
        var calls = new java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>();
        when(scopedEmbedding.embed(anyList())).thenAnswer(invocation -> {
            String name = Thread.currentThread().getName();
            if (name.startsWith("graph-order-") && calls.computeIfAbsent(name, ignored -> new AtomicInteger()).incrementAndGet() == 1) {
                if (name.endsWith("first")) firstReached.countDown(); else secondReached.countDown();
                await(release);
            }
            return List.of(vector());
        });
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("schema", schema); record.put("preexisting", preexisting);
        record.put("ticketValuesOmitted", true); record.put("externalProviders", "stubs");
        var callers = Executors.newFixedThreadPool(2);
        try {
            var first = callers.submit(() -> attempt("first", firstExtraction, pids, null));
            assertThat(firstReached.await(15, TimeUnit.SECONDS)).as("first transaction owns its first real entity row").isTrue();
            var second = callers.submit(() -> attempt("second", secondExtraction, pids, secondStarted));
            assertThat(secondStarted.await(15, TimeUnit.SECONDS)).isTrue();
            assertThat(pids.get("first")).isNotEqualTo(pids.get("second"));
            String coordination = null;
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (coordination == null && System.nanoTime() < deadline) {
                if (secondReached.getCount() == 0) coordination = "both-first-entity-writes-held";
                else if (Boolean.TRUE.equals(adminJdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE pid=? AND wait_event_type='Lock')", Boolean.class, pids.get("second")))) coordination = "second-serializes-before-first-embedding";
                else Thread.sleep(20);
            }
            assertThat(coordination).as("observe either opposite held rows or valid earlier serialization").isNotNull();
            record.put("coordination", coordination); record.put("backendPids", pids);
            record.put("rowsBeforeRelease", rows());
            record.put("secondTicketPresentBeforeRelease", Boolean.TRUE.equals(scopedRedis.hasKey(key(secondExtraction))));
            release.countDown();
            Attempt a = first.get(20, TimeUnit.SECONDS); Attempt b = second.get(20, TimeUnit.SECONDS);
            List<Attempt> attempts = List.of(a, b);
            List<Attempt> failed = attempts.stream().filter(value -> value.result().error() != null).toList();
            record.put("firstAttemptFailures", failed.size()); record.put("sqlErrors", new ArrayList<>(sqlErrors));
            record.put("attempts", attempts.stream().map(value -> Map.of("caller", value.name(), "rolledBack", value.rolledBack(),
                "entityCount", value.result().entityCount(), "relationCount", value.result().relationCount(),
                "error", value.result().error() == null ? "" : value.result().error())).toList());
            assertThat(rows()).hasSize(2); assertThat(relationRows()).hasSize(1);
            if (!initialIds.isEmpty()) assertThat(ids()).containsExactlyElementsOf(initialIds);
            if (!failed.isEmpty()) {
                assertThat(failed).hasSize(1);
                assertThat(sqlErrors).anySatisfy(value -> assertThat(value.get("sqlState")).isEqualTo("40P01"));
                Attempt loser = failed.get(0);
                Attempt winner = attempts.stream().filter(value -> value.result().error() == null).findFirst().orElseThrow();
                assertSaved(winner.result());
                assertGraphRelation(winner.name().equals("first") ? .4 : .8);
                assertThat(loser.rolledBack()).isTrue();
                assertThat(loser.result().entityCount()).isZero(); assertThat(loser.result().relationCount()).isZero();
                assertThat(rows()).allSatisfy(row -> assertThat(row.get("description").toString()).startsWith(winner.name()));
                var retry = loser.name().equals("first") ? firstExtraction : secondExtraction;
                assertThat(scopedRedis.hasKey(key(retry))).as("rollback restores exactly the losing Redis ticket").isTrue();
                assertThat(scopedRedis.getExpire(key(retry))).isPositive();
                record.put("ticketRestoredBeforeRetry", true); record.put("rowsAfterRollback", rows());
                List<Long> committedIds = ids();
                ordinaryEmbedding();
                assertSaved(save(retry));
                assertThat(ids()).containsExactlyElementsOf(committedIds);
                assertThat(rows()).allSatisfy(row -> assertThat(row.get("description").toString()).startsWith(loser.name()));
                assertThat(relationRows()).hasSize(1);
                assertGraphRelation(loser.name().equals("first") ? .4 : .8);
                assertThat(scopedRedis.hasKey(key(retry))).isFalse();
                record.put("explicitRetryVerified", true); record.put("explicitRetries", 1);
            } else {
                attempts.forEach(value -> assertSaved(value.result()));
                assertThat(sqlErrors).noneSatisfy(value -> assertThat(value.get("sqlState")).isEqualTo("40P01"));
                assertThat(scopedRedis.hasKey(key(firstExtraction))).isFalse();
                assertThat(scopedRedis.hasKey(key(secondExtraction))).isFalse();
                assertThat(rows()).allSatisfy(row -> assertThat(row.get("description").toString()).startsWith("second"));
                assertGraphRelation(.8);
                record.put("explicitRetries", 0);
            }
            record.put("rowsFinal", rows()); record.put("relationsFinal", relationRows());
            record.put("requirementMetOnFirstAttempts", failed.isEmpty());
            write(preexisting ? "reverse-existing.json" : "reverse-new.json", record);
            // An explicit successful retry must never turn the initial deadlock into a green regression.
            assertThat(failed).as("both opposite-order first saves must succeed without automatic retries").isEmpty();
        } finally {
            release.countDown(); callers.shutdownNow();
            assertThat(callers.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        }
    }

    private Attempt attempt(String name, EntityExtractionResult extraction,
                            java.util.concurrent.ConcurrentHashMap<String, Integer> pids, CountDownLatch started) {
        Thread.currentThread().setName("graph-order-" + name);
        AtomicReference<SaveResult> result = new AtomicReference<>();
        TransactionTemplate transaction = new TransactionTemplate(manager); transaction.setTimeout(30);
        try {
            SaveResult saved = transaction.execute(status -> {
                scopedJdbc.execute("SET LOCAL lock_timeout='10s'");
                assertThat(scopedJdbc.queryForObject("SELECT current_schemas(false)::text", String.class)).isEqualTo("{" + schema + "}");
                pids.put(name, scopedJdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                if (started != null) started.countDown();
                SaveResult value = save(extraction); result.set(value); return value;
            });
            return new Attempt(name, saved, false);
        } catch (UnexpectedRollbackException rollback) {
            assertThat(result.get()).isNotNull(); assertThat(result.get().error()).isNotBlank();
            return new Attempt(name, result.get(), true);
        }
    }

    private EntityExtractionResult extract(List<String> order, String description, double strength) throws Exception {
        List<Map<String, Object>> entities = order.stream().map(name -> Map.<String, Object>of("name", name, "type", "concept",
            "description", description + " " + name, "importance", 3)).toList();
        var relation = Map.<String, Object>of("source", "GraphAlpha", "target", "GraphBeta", "type", "related", "strength", strength);
        String output = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of("entities", entities, "relations", List.of(relation)));
        when(scopedChat.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(output)))));
        EntityExtractionResult result = isolatedService.extractEntities(scopeCourse, "GraphAlpha and GraphBeta are synthetic related concepts.", actor, "TEACHER");
        assertThat(result.mock()).isFalse(); assertThat(result.extractionToken()).isNotBlank();
        assertThat(result.entities()).hasSize(order.size()); assertThat(result.relations()).hasSize(1);
        ownedTickets.add(key(result)); assertThat(scopedRedis.hasKey(key(result))).isTrue();
        return result;
    }
    private SaveResult save(EntityExtractionResult extraction) {
        return isolatedService.saveEntities(scopeCourse, extraction.entities(), extraction.relations(), false,
            extraction.extractionToken(), null, null, actor, "TEACHER");
    }
    private void ordinaryEmbedding() { when(scopedEmbedding.embed(anyList())).thenAnswer(invocation -> List.of(vector())); }
    private static float[] vector() { float[] vector = new float[1536]; vector[0] = 1; return vector; }
    private static String key(EntityExtractionResult result) { return "knowledge-graph:extraction:" + result.extractionToken(); }
    private List<Map<String, Object>> rows() { return scopedJdbc.queryForList("SELECT id,name,description FROM knowledge_entity ORDER BY id"); }
    private List<Long> ids() { return scopedJdbc.queryForList("SELECT id FROM knowledge_entity ORDER BY id", Long.class); }
    private List<Map<String, Object>> relationRows() { return scopedJdbc.queryForList("SELECT source_id,target_id,relation_type,strength FROM knowledge_relation ORDER BY id"); }
    private void assertGraphRelation(double strength) {
        Map<String, Object> relation = scopedJdbc.queryForMap("SELECT s.name AS source_name,t.name AS target_name,r.relation_type,r.strength FROM knowledge_relation r JOIN knowledge_entity s ON s.id=r.source_id JOIN knowledge_entity t ON t.id=r.target_id");
        assertThat(relation).containsEntry("source_name", "GraphAlpha").containsEntry("target_name", "GraphBeta")
            .containsEntry("relation_type", "related").containsEntry("strength", strength);
    }
    private void write(String name, Object value) throws Exception {
        if (evidence != null) new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules().writerWithDefaultPrettyPrinter().writeValue(evidence.resolve(name).toFile(), value);
    }
    private static void assertSaved(SaveResult value) { assertThat(value.error()).isNull(); assertThat(value.entityCount()).isEqualTo(2); assertThat(value.relationCount()).isEqualTo(1); }
    private static void await(CountDownLatch latch) throws InterruptedException { assertThat(latch.await(25, TimeUnit.SECONDS)).isTrue(); }
    private record Attempt(String name, SaveResult result, boolean rolledBack) { }

    private javax.sql.DataSource trackedSource(javax.sql.DataSource actual) {
        return new org.springframework.jdbc.datasource.AbstractDataSource() {
            @Override public java.sql.Connection getConnection() throws java.sql.SQLException { return tracked(actual.getConnection()); }
            @Override public java.sql.Connection getConnection(String user, String password) throws java.sql.SQLException { return tracked(actual.getConnection(user, password)); }
        };
    }
    private java.sql.Connection tracked(java.sql.Connection actual) {
        return (java.sql.Connection) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {java.sql.Connection.class}, (proxy, method, arguments) -> {
            Object value = invoke(method, actual, arguments);
            if (method.getName().equals("prepareStatement") && value instanceof java.sql.PreparedStatement statement) {
                return java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {java.sql.PreparedStatement.class}, (p, m, args) -> {
                    try { return invoke(m, statement, args); }
                    catch (java.sql.SQLException failure) {
                        sqlErrors.add(Map.of("thread", Thread.currentThread().getName(), "sqlState", failure.getSQLState() == null ? "" : failure.getSQLState(), "method", m.getName()));
                        throw failure;
                    }
                });
            }
            return value;
        });
    }
    private static Object invoke(java.lang.reflect.Method method, Object target, Object[] arguments) throws Throwable {
        try { return method.invoke(target, arguments); }
        catch (java.lang.reflect.InvocationTargetException failure) { throw failure.getCause(); }
    }
}
