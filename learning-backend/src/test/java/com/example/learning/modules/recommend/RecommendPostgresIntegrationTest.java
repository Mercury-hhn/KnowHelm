package com.example.learning.modules.recommend;

import com.example.learning.config.RedisCacheConfig;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real random-port HTTP with production JWT/security and PostgreSQL; not MockMvc. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.main.allow-bean-definition-overriding=false", "server.address=127.0.0.1"})
@ActiveProfiles("test")
@Import(RecommendPostgresIntegrationTest.ProductionCacheConfiguration.class)
class RecommendPostgresIntegrationTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class ProductionCacheConfiguration {
        @Bean
        CacheManager redisCacheManager(RedisConnectionFactory factory) {
            return new RedisCacheConfig().redisCacheManager(factory);
        }
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TokenService tokens;
    @Autowired private ObjectMapper mapper;
    @Autowired private ApplicationContext context;
    @MockBean private ChatModel chatModel;
    @LocalServerPort private int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final List<Long> users = new ArrayList<>();
    private final List<Long> courses = new ArrayList<>();
    private long teacher;
    private long student;
    private long peer;
    private String unique;

    @BeforeEach
    void fixture() {
        unique = "recommend_pg_" + UUID.randomUUID();
        teacher = user("teacher", "TEACHER");
        student = user("student", "STUDENT");
        peer = user("peer", "STUDENT");
    }

    @AfterEach
    void cleanup() {
        for (long course : courses) {
            jdbc.update("DELETE FROM favorite WHERE course_id = ?", course);
            jdbc.update("DELETE FROM course WHERE id = ?", course);
        }
        for (long user : users) jdbc.update("DELETE FROM users WHERE id = ?", user);
    }

    @Test
    void httpPublishedOnlyDeterministicOrdersAndLimit() throws Exception {
        List<Long> published = new ArrayList<>();
        for (int index = 0; index < 10; index++) {
            published.add(course(1, unique, 2_000_000_000, 2_000_000_000,
                LocalDateTime.of(2090, 1, 1, 0, 0).plusDays(index)));
        }
        long draft = course(0, unique, Integer.MAX_VALUE, Integer.MAX_VALUE, LocalDateTime.of(2099, 1, 1, 0, 0));
        long removed = course(2, unique, Integer.MAX_VALUE, Integer.MAX_VALUE, LocalDateTime.of(2099, 1, 1, 0, 0));
        favorite(student, published.get(0));
        favorite(student, draft);
        var response = request("GET", "/api/recommend/home", student);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        JsonNode data = mapper.readTree(response.body()).path("data");
        List<Long> descending = new ArrayList<>(published);
        Collections.reverse(descending);
        List<Long> expected = descending.subList(0, 8);
        assertThat(ids(data.path("hot"))).isEqualTo(expected);
        assertThat(ids(data.path("latest"))).isEqualTo(expected);
        assertThat(ids(data.path("byTags"))).isEqualTo(expected);
        assertThat(data.path("personal")).isEqualTo(data.path("latest"));
        for (String group : List.of("hot", "latest", "personal", "byTags")) {
            assertThat(ids(data.path(group))).doesNotContain(draft, removed).hasSize(8);
            data.path(group).forEach(item -> {
                assertThat(item.path("aiScore").isNull()).isTrue();
                assertThat(item.path("progress").isNull()).isTrue();
            });
        }
        // Independent sort keys: newest differs from heat; heat uses views after enrollment.
        jdbc.update("UPDATE course SET enroll_count = ?, view_count = ? WHERE id = ?", Integer.MAX_VALUE, 1, published.get(0));
        jdbc.update("UPDATE course SET enroll_count = ?, view_count = ? WHERE id = ?", Integer.MAX_VALUE, 2, published.get(1));
        assertThat(ids(home(student).path("hot")).subList(0, 2)).containsExactly(published.get(1), published.get(0));
        assertThat(ids(home(student).path("latest"))).isEqualTo(expected);
        for (long id : published) jdbc.update("UPDATE course SET created_at = ? WHERE id = ?", now(), id);
        assertThat(ids(home(student).path("latest"))).isEqualTo(expected);
    }

    @Test
    void exactCsvTagsTreatWildcardsAndSqlCharactersLiterallyAndKeepStatusGrouped() throws Exception {
        String tag = unique + "_100%_x' OR 1=1 --";
        long seed = course(1, " " + tag + " , " + unique + "_java ", 1, 1, now());
        long exact = course(1, "other, " + tag + " ", 1, 1, now());
        long java = course(1, unique + "_java", 1, 1, now());
        long substring = course(1, unique + "_javascript", 1, 1, now());
        long wildcard = course(1, tag.replace("%", "expanded").replace("_", "q"), 1, 1, now());
        long hidden = course(0, tag + "," + unique + "_java", 1, 1, now());
        long hiddenFavorite = course(0, unique + "_hidden", 1, 1, now());
        long hiddenTagCandidate = course(1, unique + "_hidden", 1, 1, now());
        favorite(student, seed);
        favorite(student, hiddenFavorite);
        assertThat(ids(home(student).path("byTags"))).containsExactly(java, exact, seed)
            .doesNotContain(substring, wildcard, hidden, hiddenTagCandidate);
    }

    @Test
    void asciiControlWhitespaceTrimsIdenticallyInFavoriteSourceAndSqlCandidates() throws Exception {
        String tag = unique + "_java";
        String whitespace = " \t\r\n\f" + (char) 11;
        long seed = course(1, whitespace + tag + whitespace, 1, 1, now());
        long exact = course(1, "other," + whitespace + tag + whitespace, 1, 1, now());
        long plain = course(1, tag, 1, 1, now());
        long different = course(1, tag + "script", 1, 1, now());
        long hidden = course(0, whitespace + tag + whitespace, 1, 1, now());
        favorite(student, seed);
        assertThat(ids(home(student).path("byTags"))).containsExactly(plain, exact, seed)
            .doesNotContain(different, hidden);
    }

    @Test
    void favoritesWithNullOrBlankTagsDoNotCreateRecommendations() throws Exception {
        long noTags = course(1, null, 0, 0, now());
        long blankTags = course(1, " ,  , ", 0, 0, now());
        favorite(student, noTags);
        favorite(student, blankTags);
        assertThat(home(student).path("byTags").isEmpty()).isTrue();
    }

    @Test
    void repeatHttpReadsReflectFavoritesUnpublishDeleteAndPrincipalIsolation() throws Exception {
        long course = course(1, unique, Integer.MAX_VALUE, Integer.MAX_VALUE, LocalDateTime.of(2099, 1, 1, 0, 0));
        assertThat(context.containsBean("testEnvironmentGuard")).isTrue();
        assertThat(context.getBean(CacheManager.class)).isInstanceOf(RedisCacheManager.class);
        assertThat(home(student).path("byTags").isEmpty()).isTrue();
        assertThat(home(peer).path("byTags").isEmpty()).isTrue();
        assertThat(request("POST", "/api/fav/" + course, student).statusCode()).isEqualTo(200);
        JsonNode studentHome = home(student);
        assertThat(studentHome.path("hot").get(0).path("favored").asBoolean()).isTrue();
        assertThat(ids(studentHome.path("byTags"))).containsExactly(course);
        // Query-supplied user IDs must never override the authenticated JWT principal.
        JsonNode peerHome = mapper.readTree(request("GET", "/api/recommend/home?userId=" + student, peer).body()).path("data");
        assertThat(peerHome.path("hot").get(0).path("favored").asBoolean()).isFalse();
        assertThat(peerHome.path("byTags").isEmpty()).isTrue();
        assertThat(request("DELETE", "/api/fav/" + course, student).statusCode()).isEqualTo(200);
        assertThat(home(student).path("hot").get(0).path("favored").asBoolean()).isFalse();
        assertThat(home(student).path("byTags").isEmpty()).isTrue();
        favorite(student, course);
        jdbc.update("UPDATE course SET status = 0 WHERE id = ?", course);
        assertAbsent(home(student), course);
        jdbc.update("UPDATE course SET status = 1 WHERE id = ?", course);
        assertThat(ids(home(student).path("latest"))).contains(course);
        jdbc.update("DELETE FROM favorite WHERE course_id = ?", course);
        jdbc.update("DELETE FROM course WHERE id = ?", course);
        assertAbsent(home(student), course);
        assertThat(request("GET", "/api/recommend/home", null).statusCode()).isEqualTo(403);
        var invalid = client.send(HttpRequest.newBuilder(URI.create(base() + "/api/recommend/home"))
            .header("Authorization", "Bearer invalid-token").GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(invalid.statusCode()).isEqualTo(403);
        assertThat(invalid.body()).doesNotContain(unique, "\"hot\"", "\"latest\"");
    }

    private void assertAbsent(JsonNode data, long course) {
        for (String group : List.of("hot", "latest", "personal", "byTags")) {
            assertThat(ids(data.path(group))).doesNotContain(course);
        }
        assertThat(data.path("byTags").isEmpty()).isTrue();
    }

    private List<Long> ids(JsonNode array) {
        List<Long> ids = new ArrayList<>();
        array.forEach(course -> ids.add(course.path("id").asLong()));
        return ids;
    }

    private JsonNode home(long user) throws Exception {
        var response = request("GET", "/api/recommend/home", user);
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body()).path("data");
    }

    private HttpResponse<String> request(String method, String path, Long userId) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base() + path)).timeout(Duration.ofSeconds(15));
        if (userId != null) {
            User user = new User();
            user.setId(userId);
            user.setRole("STUDENT");
            request.header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken());
        }
        return client.send(request.method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }

    private String base() { return "http://127.0.0.1:" + port; }
    private LocalDateTime now() { return LocalDateTime.of(2090, 1, 1, 0, 0); }
    private void favorite(long user, long course) {
        jdbc.update("INSERT INTO favorite(user_id, course_id) VALUES (?, ?)", user, course);
    }
    private long user(String suffix, String role) {
        long id = jdbc.queryForObject("INSERT INTO users(username, role) VALUES (?, ?) RETURNING id", Long.class, unique + suffix, role);
        users.add(id);
        return id;
    }
    private long course(int status, String tags, int enroll, int views, LocalDateTime createdAt) {
        long id = jdbc.queryForObject("""
            INSERT INTO course(title, teacher_id, status, tags, enroll_count, view_count, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
            """, Long.class, unique, teacher, status, tags, enroll, views, createdAt);
        courses.add(id);
        return id;
    }
}
