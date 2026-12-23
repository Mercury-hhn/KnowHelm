package com.example.learning.security;

import com.example.learning.AbstractIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 覆盖核心角色与受保护接口的授权矩阵，避免前后端角色漂移。
 */
public class AuthorizationMatrixTest extends AbstractIntegrationTest {

    @Test
    @DisplayName("学生无法访问教师专属的课程创建接口")
    @WithMockUser(username = "10", authorities = "STUDENT")
    void studentCannotCreateCourse() throws Exception {
        mockMvc.perform(post("/api/courses")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "title": "Forbidden Course",
                      "description": "Student should not create this",
                      "tags": "forbidden"
                    }
                    """))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("学生无法访问教师的教学作业列表")
    @WithMockUser(username = "11", authorities = "STUDENT")
    void studentCannotViewTeachingAssignments() throws Exception {
        mockMvc.perform(get("/api/assignments/teaching"))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("教师无法发布平台公告")
    @WithMockUser(username = "12", authorities = "TEACHER")
    void teacherCannotCreateNotice() throws Exception {
        mockMvc.perform(post("/api/notices")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "title": "Teacher Should Not Publish",
                      "content": "Only admins can publish notices."
                    }
                    """))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("管理员可以发布平台公告")
    @WithMockUser(username = "1", authorities = "ADMIN")
    void adminCanCreateNotice() throws Exception {
        mockMvc.perform(post("/api/notices")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "title": "Admin Broadcast",
                      "content": "System maintenance window announced by admin."
                    }
                    """))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("管理员可访问教学作业列表以协助教师")
    @WithMockUser(username = "1", authorities = "ADMIN")
    void adminCanViewTeachingAssignments() throws Exception {
        mockMvc.perform(get("/api/assignments/teaching"))
            .andExpect(status().isOk());
    }
}
