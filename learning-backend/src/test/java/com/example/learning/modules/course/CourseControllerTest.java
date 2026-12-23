package com.example.learning.modules.course;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class CourseControllerTest extends AbstractIntegrationTest {

    @Autowired
    private SectionMapper sectionMapper;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private record TestCourse(long id, String title) {
    }

    private TestCourse createTestCourse() throws Exception {
        String title = "Test Course " + System.currentTimeMillis();
        String payload = """
            {
              "title": "%s",
              "description": "Generated during integration test",
              "tags": "test"
            }
            """.formatted(title);
        var result = mockMvc.perform(post("/api/courses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").isNumber())
            .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        return new TestCourse(data.path("id").asLong(), title);
    }

    @Test
    @WithMockUser(username = "1", authorities = "STUDENT")
    void listCourses() throws Exception {
        mockMvc.perform(get("/api/courses"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.records").isArray());
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void courseDetailIncludesSections() throws Exception {
        TestCourse course = createTestCourse();
        try {
            mockMvc.perform(get("/api/courses/" + course.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.course.id").value((int) course.id()))
                .andExpect(jsonPath("$.data.sections").isArray());

            mockMvc.perform(get("/api/courses/" + course.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.course.id").value((int) course.id()))
                .andExpect(jsonPath("$.data.sections").isArray());
        } finally {
            mockMvc.perform(delete("/api/courses/" + course.id()))
                .andExpect(status().isOk());
        }
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void createCourseAsTeacher() throws Exception {
        mockMvc.perform(post("/api/courses")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "title": "Test Course",
                      "description": "Generated during integration test",
                      "tags": "test"
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.title").value("Test Course"));
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void adminCanCreateCourseForTeacher() throws Exception {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, role, nickname, created_at)
            VALUES (2, 'course_ctrl_teacher_2', 'TEACHER', 'Teacher 2', now())
            ON CONFLICT (id) DO UPDATE SET role = 'TEACHER'
            """);
        var result = mockMvc.perform(post("/api/courses")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "title": "Admin Managed Course",
                      "description": "Created by admin",
                      "tags": "admin",
                      "teacherId": 2
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.teacherId").value(2))
            .andReturn();

        long courseId = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();
        mockMvc.perform(delete("/api/courses/" + courseId))
            .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void getAiProfileReturnsDraftWhenAbsent() throws Exception {
        TestCourse course = createTestCourse();
        try {
            mockMvc.perform(get("/api/courses/" + course.id() + "/ai-profile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.courseId").value((int) course.id()))
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.personaName", containsString(course.title())));
        } finally {
            mockMvc.perform(delete("/api/courses/" + course.id()))
                .andExpect(status().isOk());
        }
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void saveAndSyncAiProfile() throws Exception {
        TestCourse course = createTestCourse();
        try {
            mockMvc.perform(put("/api/courses/" + course.id() + "/ai-profile")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "enabled": true,
                          "personaName": "测试助教",
                          "tone": "活泼",
                          "expertiseLevel": 90,
                          "friendlinessLevel": 80,
                          "citationPreference": 70,
                          "knowledgeOutline": "自定义大纲",
                          "responseGuidelines": "自定义规则",
                          "sampleQuestions": "Q1\\nQ2"
                        }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.personaName").value("测试助教"));

            mockMvc.perform(post("/api/courses/" + course.id() + "/ai-profile/sync"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.courseId").value((int) course.id()))
                .andExpect(jsonPath("$.data.knowledgeOutline", containsString("课程名称：" + course.title())));

            mockMvc.perform(delete("/api/courses/" + course.id() + "/ai-profile"))
                .andExpect(status().isOk());
        } finally {
            mockMvc.perform(delete("/api/courses/" + course.id()))
                .andExpect(status().isOk());
        }
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void listSectionsSupportsPagination() throws Exception {
        TestCourse course = createTestCourse();
        Section first = createSection(course.id(), "Section A", 1);
        Section second = createSection(course.id(), "Section B", 2);
        try {
            mockMvc.perform(get("/api/sections")
                    .param("courseId", String.valueOf(course.id()))
                    .param("page", "1")
                    .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records").isArray())
                .andExpect(jsonPath("$.data.records.length()").value(1))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.current").value(1))
                .andExpect(jsonPath("$.data.size").value(1));
        } finally {
            sectionMapper.deleteById(first.getId());
            sectionMapper.deleteById(second.getId());
            mockMvc.perform(delete("/api/courses/" + course.id()))
                .andExpect(status().isOk());
        }
    }

    private Section createSection(long courseId, String title, int sort) {
        Section section = new Section();
        section.setCourseId(courseId);
        section.setTitle(title);
        section.setSort(sort);
        section.setCreatedAt(LocalDateTime.now());
        sectionMapper.insert(section);
        return section;
    }
}
