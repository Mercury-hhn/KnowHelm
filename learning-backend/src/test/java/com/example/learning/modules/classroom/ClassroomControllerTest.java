package com.example.learning.modules.classroom;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.auth.otp.OtpStore;
import com.example.learning.modules.user.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for classroom flows.
 */
public class ClassroomControllerTest extends AbstractIntegrationTest {

    @Autowired
    private OtpStore otpStore;

    @Autowired
    private UserService userService;

    private String login(String email, String role) throws Exception {
        otpStore.save("email", email, "123456", Duration.ofMinutes(10));
        String payload = "{\"channel\":\"email\",\"receiver\":\"%s\",\"code\":\"123456\"}".formatted(email);
        MvcResult result = mockMvc.perform(post("/api/auth/otp/login").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        String token = node.path("accessToken").asText(node.path("token").asText());
        String currentRole = node.path("role").asText();
        if ("PENDING".equalsIgnoreCase(currentRole) && role != null) {
            String roleBody = "TEACHER".equalsIgnoreCase(role)
                ? "{\"role\":\"TEACHER\",\"inviteCode\":\"TEACH-2026\"}"
                : "{\"role\":\"" + role + "\"}";
            MvcResult roleResult = mockMvc.perform(post("/api/auth/role")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(roleBody))
                .andExpect(status().isOk())
                .andReturn();
            JsonNode roleData = objectMapper.readTree(roleResult.getResponse().getContentAsString()).path("data");
            token = roleData.path("accessToken").asText(roleData.path("token").asText());
        }
        assertThat(token).isNotBlank();
        return token;
    }

    @Test
    void teacherCreatesClassAndStudentJoins() throws Exception {
        String teacherToken = login("teacher@example.com", "TEACHER");
        String createPayload = "{\"name\":\"Spring Boot Class\",\"description\":\"Intensive training\"}";
        MvcResult createResult = mockMvc.perform(post("/api/classes")
                .header("Authorization", "Bearer " + teacherToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createPayload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").isNotEmpty())
            .andReturn();
        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String code = created.path("data").path("code").asText();
        assertThat(code).hasSize(6);

        String studentToken = login("student@example.com", "STUDENT");
        String joinPayload = "{\"code\":\"%s\"}".formatted(code);
        mockMvc.perform(post("/api/classes/join")
                .header("Authorization", "Bearer " + studentToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(joinPayload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value(code));

        MvcResult learningResult = mockMvc.perform(get("/api/classes/learning")
                .header("Authorization", "Bearer " + studentToken))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode learningNodes = objectMapper.readTree(learningResult.getResponse().getContentAsString()).path("data");
        assertThat(learningNodes).isNotNull();
        boolean learningContains = false;
        for (JsonNode node : learningNodes) {
            if (code.equals(node.path("code").asText())) {
                learningContains = true;
                break;
            }
        }
        assertThat(learningContains).isTrue();

        MvcResult teachingResult = mockMvc.perform(get("/api/classes/teaching")
                .header("Authorization", "Bearer " + teacherToken))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode teachingNodes = objectMapper.readTree(teachingResult.getResponse().getContentAsString()).path("data");
        boolean teachingContains = false;
        for (JsonNode node : teachingNodes) {
            if (code.equals(node.path("code").asText())) {
                teachingContains = true;
                break;
            }
        }
        assertThat(teachingContains).isTrue();
    }

    @Test
    void nicknameUpdatesRespectPermissions() throws Exception {
        String teacherToken = login("teacher@example.com", "TEACHER");
        String createPayload = "{\"name\":\"Nickname Class\",\"description\":\"Manage nicknames\"}";
        MvcResult createResult = mockMvc.perform(post("/api/classes")
                .header("Authorization", "Bearer " + teacherToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createPayload))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long classId = created.path("data").path("id").asLong();
        String code = created.path("data").path("code").asText();

        String studentToken = login("student@example.com", "STUDENT");
        String joinPayload = "{\"code\":\"%s\"}".formatted(code);
        mockMvc.perform(post("/api/classes/join")
                .header("Authorization", "Bearer " + studentToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(joinPayload))
            .andExpect(status().isOk());

        MvcResult membersResult = mockMvc.perform(get("/api/classes/" + classId + "/members")
                .header("Authorization", "Bearer " + teacherToken))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode members = objectMapper.readTree(membersResult.getResponse().getContentAsString()).path("data");
        JsonNode teacherMember = null;
        JsonNode studentMember = null;
        for (JsonNode node : members) {
            if ("TEACHER".equalsIgnoreCase(node.path("role").asText())) {
                teacherMember = node;
            } else if ("STUDENT".equalsIgnoreCase(node.path("role").asText())) {
                studentMember = node;
            }
        }
        assertThat(teacherMember).isNotNull();
        assertThat(studentMember).isNotNull();

        mockMvc.perform(put("/api/classes/{classId}/members/{memberId}/nickname", classId, studentMember.path("id").asLong())
                .header("Authorization", "Bearer " + teacherToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"小李\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nickname").value("小李"));

        mockMvc.perform(put("/api/classes/{classId}/members/{memberId}/nickname", classId, teacherMember.path("id").asLong())
                .with(user("1").authorities(new SimpleGrantedAuthority("ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"主讲老师\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nickname").value("主讲老师"));
    }

    @Test
    void membersRejectsTeacherFromAnotherClassroomLikeMissingClassroomWithoutLeakingProfiles() throws Exception {
        String teacherToken = login("teacher@example.com", "TEACHER");
        MvcResult createResult = mockMvc.perform(post("/api/classes")
                .header("Authorization", "Bearer " + teacherToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Private Class\",\"description\":\"Owner only\"}"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long classId = created.path("id").asLong();
        String code = created.path("code").asText();

        String studentToken = login("student@example.com", "STUDENT");
        mockMvc.perform(post("/api/classes/join")
                .header("Authorization", "Bearer " + studentToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\"}"))
            .andExpect(status().isOk());

        MvcResult existingExternalResult = mockMvc.perform(get("/api/classes/{id}/members", classId)
                .with(user("999").authorities(new SimpleGrantedAuthority("TEACHER"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(404))
            .andExpect(jsonPath("$.data").doesNotExist())
            .andReturn();

        MvcResult missingResult = mockMvc.perform(get("/api/classes/{id}/members", 999999999L)
                .with(user("999").authorities(new SimpleGrantedAuthority("TEACHER"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(404))
            .andExpect(jsonPath("$.data").doesNotExist())
            .andReturn();

        JsonNode existingExternal = objectMapper.readTree(existingExternalResult.getResponse().getContentAsString());
        JsonNode missing = objectMapper.readTree(missingResult.getResponse().getContentAsString());
        assertThat(existingExternal.path("code").asInt()).isEqualTo(missing.path("code").asInt());
        assertThat(existingExternal.path("msg").asText()).isEqualTo(missing.path("msg").asText());

        String responseBody = existingExternalResult.getResponse().getContentAsString();
        assertThat(responseBody).doesNotContain("student@example.com");
        assertThat(responseBody).doesNotContain("teacher@example.com");
    }

    @Test
    void adminCanListMembersForAnyClassroom() throws Exception {
        String teacherToken = login("teacher@example.com", "TEACHER");
        MvcResult createResult = mockMvc.perform(post("/api/classes")
                .header("Authorization", "Bearer " + teacherToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Admin Members Class\",\"description\":\"Admin visible\"}"))
            .andExpect(status().isOk())
            .andReturn();
        long classId = objectMapper.readTree(createResult.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();

        mockMvc.perform(get("/api/classes/{id}/members", classId)
                .with(user("1").authorities(new SimpleGrantedAuthority("ADMIN"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data[?(@.role=='TEACHER')].email").value(org.hamcrest.Matchers.hasItem("teacher@example.com")));
    }

    @Test
    void adminCanCreateClassForTeacher() throws Exception {
        login("teacher@example.com", "TEACHER");
        Long teacherId = userService.findByEmail("teacher@example.com").orElseThrow().getId();

        MvcResult result = mockMvc.perform(post("/api/classes")
                .with(user("1").authorities(new SimpleGrantedAuthority("ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "name": "Admin Class",
                      "description": "Managed centrally",
                      "teacherId": %d
                    }
                    """.formatted(teacherId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.teacherId").value(teacherId.intValue()))
            .andReturn();

        long classId = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(get("/api/classes/teaching")
                .with(user("1").authorities(new SimpleGrantedAuthority("ADMIN"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.id==" + classId + ")].teacherId").value(org.hamcrest.Matchers.hasItem(teacherId.intValue())));
    }

    @Test
    void adminCannotCreateClassForMissingOrNonTeacherUser() throws Exception {
        login("student@example.com", "STUDENT");
        Long studentId = userService.findByEmail("student@example.com").orElseThrow().getId();

        mockMvc.perform(post("/api/classes")
                .with(user("1").authorities(new SimpleGrantedAuthority("ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "name": "Missing Teacher Class",
                      "description": "Invalid assignment",
                      "teacherId": 999999999
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(404))
            .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(post("/api/classes")
                .with(user("1").authorities(new SimpleGrantedAuthority("ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "name": "Student Teacher Class",
                      "description": "Invalid assignment",
                      "teacherId": %d
                    }
                    """.formatted(studentId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void adminCannotReassignClassroomToNonTeacherUser() throws Exception {
        login("teacher@example.com", "TEACHER");
        login("student@example.com", "STUDENT");
        Long teacherId = userService.findByEmail("teacher@example.com").orElseThrow().getId();
        Long studentId = userService.findByEmail("student@example.com").orElseThrow().getId();

        MvcResult result = mockMvc.perform(post("/api/classes")
                .with(user("1").authorities(new SimpleGrantedAuthority("ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "name": "Reassign Guard Class",
                      "description": "Managed centrally",
                      "teacherId": %d
                    }
                    """.formatted(teacherId)))
            .andExpect(status().isOk())
            .andReturn();

        long classId = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(put("/api/classes/{id}", classId)
                .with(user("1").authorities(new SimpleGrantedAuthority("ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "name": "Reassign Guard Class",
                      "description": "Managed centrally",
                      "teacherId": %d
                    }
                    """.formatted(studentId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.data").doesNotExist());
    }
}
