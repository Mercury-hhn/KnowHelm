package com.example.learning.modules.calendar;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.calendar.entity.CalendarEvent;
import com.example.learning.modules.calendar.mapper.CalendarEventMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CalendarPostgresIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private CalendarEventMapper calendarEventMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenService tokenService;

    private Fixture fixture;

    @BeforeEach
    void createFixture() {
        String key = "calendar_pg_" + UUID.randomUUID();
        long ownerId = insertUser(key + "_owner");
        long otherUserId = insertUser(key + "_other");
        fixture = new Fixture(ownerId, otherUserId);
    }

    @AfterEach
    void removeFixture() {
        if (fixture == null) {
            return;
        }
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", fixture.ownerId(), fixture.otherUserId());
    }

    @Test
    void createsQueriesAndDeletesPersistedEventsWithinUserAndMonthBoundaries() throws Exception {
        long ownerFebruary = createEvent(fixture.ownerId(), "February end", "2026-02-28");
        createEvent(fixture.ownerId(), "March start", "2026-03-01");
        createEvent(fixture.otherUserId(), "Other user's February", "2026-02-28");

        mockMvc.perform(get("/api/calendar/events")
                .with(auth(fixture.ownerId()))
                .param("year", "2026")
                .param("month", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].id").value(ownerFebruary))
            .andExpect(jsonPath("$.data[0].title").value("February end"));

        mockMvc.perform(get("/api/calendar/events")
                .with(auth(fixture.ownerId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2));

        mockMvc.perform(get("/api/calendar/events")
                .with(auth(fixture.otherUserId()))
                .param("year", "2026")
                .param("month", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].title").value("Other user's February"));

        mockMvc.perform(delete("/api/calendar/events/{id}", ownerFebruary)
                .with(auth(fixture.otherUserId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));
        assertThat(calendarEventMapper.selectById(ownerFebruary)).isNotNull();

        mockMvc.perform(delete("/api/calendar/events/{id}", ownerFebruary)
                .with(auth(fixture.ownerId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));
        assertThat(calendarEventMapper.selectById(ownerFebruary)).isNull();
    }

    @Test
    void createsEventFromRequestAndPersistsAllSupportedFields() throws Exception {
        String payload = """
            {
              "title": "Exam review",
              "date": "2026-12-31",
              "time": "23:30",
              "type": "study",
              "note": "Year end boundary",
              "color": "#2f80ed"
            }
            """;

        var result = mockMvc.perform(post("/api/calendar/events")
                .with(auth(fixture.ownerId()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.title").value("Exam review"))
            .andExpect(jsonPath("$.data.date").value("2026-12-31"))
            .andExpect(jsonPath("$.data.time").value("23:30"))
            .andExpect(jsonPath("$.data.type").value("study"))
            .andExpect(jsonPath("$.data.note").value("Year end boundary"))
            .andExpect(jsonPath("$.data.color").value("#2f80ed"))
            .andReturn();

        long id = objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data").path("id").asLong();
        CalendarEvent saved = calendarEventMapper.selectById(id);
        assertThat(saved).isNotNull();
        assertThat(saved.getUserId()).isEqualTo(fixture.ownerId());
        assertThat(saved.getDate()).isEqualTo("2026-12-31");
    }

    @Test
    void rejectsMalformedEventsBeforeWritingAnyRows() throws Exception {
        for (Map<String, Object> invalid : List.<Map<String, Object>>of(
                Map.of("title", 123, "date", "2026-10-04"),
                Map.of("title", "Review", "date", "2026-02-29"),
                Map.of("title", "Review", "date", "2026-2-01"),
                Map.of("title", "Review", "date", "0000-01-01"),
                Map.of("title", "Review", "date", "2026-10-04", "time", "25:00"),
                Map.of("title", "Review", "date", "2026-10-04", "note", Map.of("text", "invalid")),
                Map.of("title", "Review", "date", "2026-10-04", "type", "x".repeat(31)),
                Map.of("title", "x".repeat(256), "date", "2026-10-04"))) {
            mockMvc.perform(post("/api/calendar/events")
                    .with(auth(fixture.ownerId()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM calendar_event WHERE user_id = ?",
            Long.class, fixture.ownerId())).isZero();
    }

    @Test
    void rejectsIncompleteOrOutOfRangeMonthFilters() throws Exception {
        for (String[] filter : List.of(new String[]{"2026", ""}, new String[]{"", "10"},
                new String[]{"2026", "13"}, new String[]{"0", "1"}, new String[]{"10000", "1"})) {
            var request = get("/api/calendar/events").with(auth(fixture.ownerId()));
            if (!filter[0].isEmpty()) request.param("year", filter[0]);
            if (!filter[1].isEmpty()) request.param("month", filter[1]);
            mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        }
    }

    @Test
    void authenticatesRealAccessTokensAndRejectsRefreshOrAnonymousRequests() throws Exception {
        TokenService.TokenPair owner = tokens(fixture.ownerId());
        TokenService.TokenPair other = tokens(fixture.otherUserId());
        var result = mockMvc.perform(post("/api/calendar/events")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"JWT review\",\"date\":\"2026-10-04\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.type").value("other"))
            .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();
        assertThat(calendarEventMapper.selectById(id).getUserId()).isEqualTo(fixture.ownerId());

        mockMvc.perform(get("/api/calendar/events")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
                .param("year", "2026").param("month", "10"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(id));
        mockMvc.perform(get("/api/calendar/events")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + other.accessToken()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(delete("/api/calendar/events/{id}", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + other.accessToken()))
            .andExpect(status().isOk());
        assertThat(calendarEventMapper.selectById(id)).isNotNull();

        for (String endpoint : List.of("/api/calendar/events", "/api/calendar/events/" + id)) {
            var anonymous = endpoint.endsWith("/events") ? get(endpoint) : delete(endpoint);
            var refresh = endpoint.endsWith("/events") ? get(endpoint) : delete(endpoint);
            mockMvc.perform(anonymous).andExpect(status().isForbidden());
            mockMvc.perform(refresh.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.refreshToken()))
                .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/calendar/events")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.refreshToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Rejected\",\"date\":\"2026-10-04\"}"))
            .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM calendar_event WHERE user_id = ?",
            Long.class, fixture.ownerId())).isEqualTo(1L);
        mockMvc.perform(delete("/api/calendar/events/{id}", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
            .andExpect(status().isOk());
        assertThat(calendarEventMapper.selectById(id)).isNull();
    }

    @Test
    void updatesAcrossMonthsRepeatedlyWithoutChangingIdentityOrCreationTime() throws Exception {
        long id = createEvent(fixture.ownerId(), "February review", "2026-02-28");
        jdbc.update("UPDATE calendar_event SET created_at = '2026-01-02 03:04:05' WHERE id = ?", id);
        var createdAt = calendarEventMapper.selectById(id).getCreatedAt();
        String payload = objectMapper.writeValueAsString(Map.of(
            "id", id + 1000, "userId", fixture.otherUserId(), "createdAt", "2000-01-01T00:00:00",
            "title", " March review ", "date", "2026-03-01", "time", "14:30",
            "type", "exam", "note", "Updated note", "color", "#123456"));

        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(put("/api/calendar/events/{id}", id)
                    .with(auth(fixture.ownerId()))
                    .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.userId").value(fixture.ownerId()))
                .andExpect(jsonPath("$.data.title").value("March review"))
                .andExpect(jsonPath("$.data.date").value("2026-03-01"))
                .andExpect(jsonPath("$.data.time").value("14:30"))
                .andExpect(jsonPath("$.data.type").value("exam"))
                .andExpect(jsonPath("$.data.note").value("Updated note"))
                .andExpect(jsonPath("$.data.color").value("#123456"));
        }
        CalendarEvent saved = calendarEventMapper.selectById(id);
        assertThat(saved.getUserId()).isEqualTo(fixture.ownerId());
        assertThat(saved.getCreatedAt()).isEqualTo(createdAt);
        assertThat(saved.getTitle()).isEqualTo("March review");
        assertThat(saved.getDate()).isEqualTo("2026-03-01");
        assertThat(saved.getTime()).isEqualTo("14:30");
        assertThat(saved.getType()).isEqualTo("exam");
        assertThat(saved.getNote()).isEqualTo("Updated note");
        assertThat(saved.getColor()).isEqualTo("#123456");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM calendar_event WHERE user_id = ?",
            Long.class, fixture.ownerId())).isEqualTo(1L);
        mockMvc.perform(get("/api/calendar/events").with(auth(fixture.ownerId()))
                .param("year", "2026").param("month", "2"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(get("/api/calendar/events").with(auth(fixture.ownerId()))
                .param("year", "2026").param("month", "3"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(id));
    }

    @Test
    void clearsExplicitNullAndOmittedOptionalFieldsInPersistedRows() throws Exception {
        long id = createEvent(fixture.ownerId(), "Review", "2026-10-04");
        for (String optionalFields : List.of(
                ",\"time\":null,\"note\":null,\"color\":null,\"type\":null", "")) {
            jdbc.update("UPDATE calendar_event SET time = '09:00', note = 'Old note', color = '#abcdef', type = 'study' WHERE id = ?", id);
            mockMvc.perform(put("/api/calendar/events/{id}", id)
                    .with(auth(fixture.ownerId()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"Review\",\"date\":\"2026-10-04\"" + optionalFields + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
            CalendarEvent saved = calendarEventMapper.selectById(id);
            assertThat(saved.getTime()).isNull();
            assertThat(saved.getNote()).isNull();
            assertThat(saved.getColor()).isNull();
            assertThat(saved.getType()).isEqualTo("other");
        }
    }

    @Test
    void rejectsInvalidUpdatesWithoutMutatingThePersistedEvent() throws Exception {
        long id = createEvent(fixture.ownerId(), "Keep original", "2026-10-04");
        CalendarEvent original = calendarEventMapper.selectById(id);
        for (String invalid : List.of(
                "null", "[]", "{", "{}",
                "{\"title\":null,\"date\":\"2026-10-04\"}",
                "{\"title\":123,\"date\":\"2026-10-04\"}",
                "{\"title\":\"Changed\",\"date\":null}",
                "{\"title\":\"Changed\",\"date\":123}",
                "{\"title\":\"Changed\",\"date\":\"2026-02-29\"}",
                "{\"title\":\"Changed\",\"date\":\"2026-2-01\"}",
                "{\"title\":\"Changed\",\"date\":\"0000-01-01\"}",
                "{\"title\":\"Changed\",\"date\":\"10000-01-01\"}",
                "{\"title\":\"Changed\",\"date\":\"2026-10-04\",\"time\":\"25:00\"}",
                "{\"title\":\"Changed\",\"date\":\"2026-10-04\",\"time\":12}",
                "{\"title\":\"Changed\",\"date\":\"2026-10-04\",\"note\":{}}",
                "{\"title\":\"Changed\",\"date\":\"2026-10-04\",\"color\":true}",
                objectMapper.writeValueAsString(Map.of("title", "Changed", "date", "2026-10-04", "type", "x".repeat(31))),
                objectMapper.writeValueAsString(Map.of("title", "x".repeat(256), "date", "2026-10-04")))) {
            mockMvc.perform(put("/api/calendar/events/{id}", id)
                    .with(auth(fixture.ownerId()))
                    .contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
            assertThat(calendarEventMapper.selectById(id)).isEqualTo(original);
        }
    }

    @Test
    void rejectsOtherUsersAndMissingEventsWithTheSameUnavailableContract() throws Exception {
        long id = createEvent(fixture.ownerId(), "Owner only", "2026-10-04");
        CalendarEvent original = calendarEventMapper.selectById(id);
        String payload = objectMapper.writeValueAsString(Map.of(
            "title", "Unauthorized edit", "date", "2026-10-05", "userId", fixture.ownerId()));
        for (long target : List.of(id, Long.MAX_VALUE)) {
            mockMvc.perform(put("/api/calendar/events/{id}", target)
                    .with(auth(fixture.otherUserId()))
                    .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.msg").value("日历事件不存在或不可用"));
        }
        mockMvc.perform(put("/api/calendar/events/{id}", Long.MAX_VALUE)
                .with(auth(fixture.ownerId()))
                .contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(404));
        assertThat(calendarEventMapper.selectById(id)).isEqualTo(original);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM calendar_event WHERE user_id IN (?, ?)",
            Long.class, fixture.ownerId(), fixture.otherUserId())).isEqualTo(1L);
    }

    private TokenService.TokenPair tokens(long userId) {
        User user = new User();
        user.setId(userId);
        user.setRole("STUDENT");
        return tokenService.generateTokenPair(user);
    }

    private long createEvent(long userId, String title, String date) {
        CalendarEvent event = new CalendarEvent();
        event.setUserId(userId);
        event.setTitle(title);
        event.setDate(date);
        event.setTime("09:00");
        event.setType("study");
        calendarEventMapper.insert(event);
        return event.getId();
    }

    private long insertUser(String key) {
        return jdbc.queryForObject("""
            INSERT INTO users (email, username, role, nickname, created_at)
            VALUES (?, ?, 'STUDENT', ?, now())
            RETURNING id
            """, Long.class, key + "@example.test", key, key);
    }

    private RequestPostProcessor auth(long userId) {
        return user(String.valueOf(userId))
            .authorities(new SimpleGrantedAuthority("STUDENT"));
    }

    private record Fixture(long ownerId, long otherUserId) {
    }
}
