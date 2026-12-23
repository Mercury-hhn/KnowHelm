package com.example.learning.modules.search;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.cms.service.CmsService;
import com.example.learning.modules.dashboard.service.DashboardService;
import com.example.learning.modules.search.model.SearchResult;
import com.example.learning.modules.search.service.SearchService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.work.service.AssignmentQuerySubService;
import com.example.learning.security.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Three PostgreSQL scenarios for real search projections and their navigation permissions. */
@Transactional
class SearchPostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SearchService search;
    @Autowired private CmsService cms;
    @Autowired private AssignmentQuerySubService assignments;
    @Autowired private DashboardService dashboard;
    @Autowired private TokenService tokens;

    private final Map<String, Long> ids = new HashMap<>();
    private String keyword;

    @BeforeEach
    void createIsolatedFixture() throws Exception {
        try (var connection = jdbc.getDataSource().getConnection()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
        }
        keyword = "search" + UUID.randomUUID().toString().replace("-", "");
        user("a", "STUDENT"); user("b", "STUDENT"); user("teacher", "TEACHER");
        user("foreignTeacher", "TEACHER"); user("admin", "ADMIN"); user("pending", "PENDING");
        course("published", "teacher", 1);
        course("draft", "teacher", 0);
        course("foreignDraft", "foreignTeacher", 0);
        course("foreignPublished", "foreignTeacher", 1);
        course("literal%_!", "teacher", 1);
        for (String student : List.of("a", "b")) {
            jdbc.update("INSERT INTO enroll(user_id, course_id) VALUES (?, ?)", id(student), id("published"));
        }
        for (String className : List.of("classA", "classB")) {
            ids.put(className, jdbc.queryForObject("""
                INSERT INTO classroom(name, teacher_id) VALUES (?, ?) RETURNING id
                """, Long.class, keyword + className, id("teacher")));
        }
        jdbc.update("INSERT INTO class_member(class_id, user_id) VALUES (?, ?), (?, ?)",
            id("classA"), id("a"), id("classB"), id("b"));
        assignment("courseWork", "published", null);
        assignment("classAWork", "published", "classA");
        assignment("classBWork", "published", "classB");
        assignment("draftWork", "draft", null);
        assignment("foreignWork", "foreignPublished", null);
        comment("publicComment", "published", "public discussion");
        comment("literalComment", "published", "100%_! literal discussion");
        comment("draftComment", "draft", "hidden owner discussion");
        comment("foreignComment", "foreignDraft", "hidden foreign discussion");
    }

    @Test
    void searchRespectsTwoStudentsClassesTeacherOwnershipAndAdminVisibility() {
        var first = search.search(id("a"), "STUDENT", keyword, 10);
        var second = search.search(id("b"), "STUDENT", keyword, 10);
        assertThat(resultIds(first, "course")).containsExactlyInAnyOrder(id("published"), id("foreignPublished"), id("literal%_!"));
        assertThat(resultIds(first, "assignment")).containsExactlyInAnyOrder(id("courseWork"), id("classAWork"));
        assertThat(resultIds(second, "assignment")).containsExactlyInAnyOrder(id("courseWork"), id("classBWork"));
        assertThat(resultIds(first, "discussion")).containsExactly(id("literalComment"), id("publicComment"));

        var teacher = search.search(id("teacher"), "TEACHER", keyword, 10);
        assertThat(resultIds(teacher, "course")).contains(id("draft")).doesNotContain(id("foreignDraft"));
        assertThat(resultIds(teacher, "assignment")).containsExactlyInAnyOrder(
            id("courseWork"), id("classAWork"), id("classBWork"), id("draftWork"));
        assertThat(resultIds(teacher, "discussion")).contains(id("draftComment")).doesNotContain(id("foreignComment"));

        var admin = search.search(id("admin"), "ADMIN", keyword, 10);
        assertThat(resultIds(admin, "course")).hasSize(5).contains(id("foreignDraft"));
        assertThat(resultIds(admin, "assignment")).hasSize(5).contains(id("foreignWork"));
        assertThat(resultIds(admin, "discussion")).hasSize(4).contains(id("foreignComment"));
        assertThat(first).allSatisfy(item -> {
            assertThat(item.title()).startsWith(keyword);
            assertThat(item.description()).isNotNull();
            assertThat(item.courseId()).isNotNull();
        });
    }

    @Test
    void jwtEndpointBoundsResultsRejectsUnsupportedRolesAndTreatsWildcardsLiterally() throws Exception {
        String authorization = token("a", "STUDENT");
        mockMvc.perform(get("/api/search").header(HttpHeaders.AUTHORIZATION, authorization).param("q", "   "))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        mockMvc.perform(get("/api/search").header(HttpHeaders.AUTHORIZATION, authorization).param("q", "x".repeat(101)))
            .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(get("/api/search").header(HttpHeaders.AUTHORIZATION, authorization).param("q", keyword).param("limit", "0"))
            .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(get("/api/search").param("q", keyword)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/search").header(HttpHeaders.AUTHORIZATION, token("pending", "PENDING")).param("q", keyword))
            .andExpect(status().isForbidden());

        var literal = search.search(id("a"), "STUDENT", "  %_!  ", 10);
        assertThat(resultIds(literal, "course")).containsExactly(id("literal%_!"));
        assertThat(resultIds(literal, "discussion")).containsExactly(id("literalComment"));
        assertThat(resultIds(literal, "assignment")).isEmpty();
        assertThat(search.search(id("a"), "STUDENT", "' OR 1=1 --", 10)).isEmpty();
        assertThat(cms.listComments(id("published"), id("a"), 1, 15, "%_!").items())
            .extracting(CmsService.CommentView::id).containsExactly(id("literalComment"));
        for (int index = 0; index < 12; index++) {
            comment("extra" + index, "published", "limit probe");
        }
        assertThat(resultIds(search.search(id("a"), "STUDENT", keyword, 100), "discussion")).hasSize(10);
        var body = mockMvc.perform(get("/api/search").header(HttpHeaders.AUTHORIZATION, authorization)
                .param("q", keyword).param("limit", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0)).andReturn().getResponse().getContentAsString();
        var items = objectMapper.readTree(body).path("data");
        assertThat(items).hasSize(3);
        assertThat(items.get(0).path("type").asText()).isEqualTo("course");
        assertThat(items.get(1).path("type").asText()).isEqualTo("assignment");
        assertThat(items.get(2).path("type").asText()).isEqualTo("discussion");
    }

    @Test
    void navigationGuardsAndDashboardCannotBypassSearchPermissions() throws Exception {
        assertThat(assignments.listLearningAssignments(id("a"))).extracting(view -> view.assignment().getId())
            .containsExactlyInAnyOrder(id("courseWork"), id("classAWork"));
        mockMvc.perform(get("/api/assignments/{id}", id("classBWork"))
                .header(HttpHeaders.AUTHORIZATION, token("a", "STUDENT")))
            .andExpect(jsonPath("$.code").value(404));
        assertThat(dashboard.getTodos(id("a"))).extracting(item -> item.getId())
            .containsExactlyInAnyOrder(id("courseWork"), id("classAWork"));
        assertThat(dashboard.getStats(id("a")).getPendingAssignments()).isEqualTo(2);
        assertNotFound(() -> dashboard.completeTodo(id("a"), id("classBWork")));
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> dashboard.completeTodo(id("a"), id("classAWork")))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
        }
        assertThat(dashboard.getStats(id("a")).getPendingAssignments()).isEqualTo(2);
        assertThat(dashboard.getTodos(id("a"))).extracting(item -> item.getId())
            .containsExactlyInAnyOrder(id("courseWork"), id("classAWork"));
        assertThat(dashboard.getStats(id("b")).getPendingAssignments()).isEqualTo(2);

        assertNotFound(() -> cms.listComments(id("draft"), id("a"), 1, 10, null));
        assertNotFound(() -> cms.addComment(id("draft"), id("a"), "hidden course write"));
        assertNotFound(() -> cms.likeComment(id("draftComment"), id("a")));
        assertNotFound(() -> cms.unlikeComment(id("draftComment"), id("a")));
        assertNotFound(() -> cms.deleteComment(id("draft"), id("draftComment"), id("a")));
        assertThat(cms.listComments(id("draft"), id("teacher"), 1, 10, null).items()).hasSize(1);
        assertThat(cms.listComments(id("foreignDraft"), id("admin"), 1, 10, null).items()).hasSize(1);
        mockMvc.perform(get("/api/courses/{id}/comments", id("draft")))
            .andExpect(jsonPath("$.code").value(404));
        assertThat(cms.listComments(id("published"), id("a"), 1, 15, keyword).items())
            .extracting(CmsService.CommentView::id).containsExactly(id("literalComment"), id("publicComment"));
    }

    private Long id(String name) { return ids.get(name); }

    private void user(String name, String role) {
        ids.put(name, jdbc.queryForObject("INSERT INTO users(username, role) VALUES (?, ?) RETURNING id",
            Long.class, keyword + name, role));
    }

    private void course(String name, String teacher, int state) {
        ids.put(name, jdbc.queryForObject("""
            INSERT INTO course(title, description, teacher_id, status) VALUES (?, ?, ?, ?) RETURNING id
            """, Long.class, keyword + " " + name, "Real search fixture description", id(teacher), state));
    }

    private void assignment(String name, String course, String classroom) {
        ids.put(name, jdbc.queryForObject("""
            INSERT INTO assignment(course_id, class_id, title, deadline)
            VALUES (?, ?, ?, now() + INTERVAL '3 days') RETURNING id
            """, Long.class, id(course), classroom == null ? null : id(classroom), keyword + " " + name));
    }

    private void comment(String name, String course, String content) {
        ids.put(name, jdbc.queryForObject("""
            INSERT INTO comment(course_id, user_id, content) VALUES (?, ?, ?) RETURNING id
            """, Long.class, id(course), id("a"), keyword + " " + content));
    }

    private List<Long> resultIds(List<SearchResult> results, String type) {
        return results.stream().filter(item -> type.equals(item.type())).map(SearchResult::id).toList();
    }

    private String token(String user, String role) {
        User account = new User(); account.setId(id(user)); account.setRole(role);
        return "Bearer " + tokens.generateTokenPair(account).accessToken();
    }

    private void assertNotFound(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BizException.class,
            failure -> assertThat(failure.getCode()).isEqualTo(404));
    }
}
