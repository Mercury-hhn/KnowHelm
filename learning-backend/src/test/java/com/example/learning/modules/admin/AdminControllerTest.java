package com.example.learning.modules.admin;

import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.mapper.AdminUserStatusMapper;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.cms.entity.Notice;
import com.example.learning.modules.cms.mapper.NoticeMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class AdminControllerTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @MockBean
    protected ChatModel chatModel;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private ClassroomMapper classroomMapper;

    @Autowired
    private AdminSettingsMapper adminSettingsMapper;

    @Autowired
    private AdminUserStatusMapper adminUserStatusMapper;

    @Autowired
    private NoticeMapper noticeMapper;

    @Autowired
    private ClassActivityLogMapper classActivityLogMapper;

    @BeforeEach
    void ensureAdminPrincipalExists() {
        ensureUser(1L, "ADMIN");
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void updateSettingsPersistsAcrossRead() throws Exception {
        AdminSettings original = adminSettingsMapper.selectById(1L);
        AdminSettings snapshot = copySettings(original);
        try {
            mockMvc.perform(put("/api/admin/settings")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "platformName": "Learning OS QA",
                          "description": "Settings should persist",
                          "contactEmail": "ops@example.com",
                          "allowRegistration": false,
                          "enableAI": true,
                          "maintenanceMode": true
                        }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

            mockMvc.perform(get("/api/admin/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.platformName").value("Learning OS QA"))
                .andExpect(jsonPath("$.data.description").value("Settings should persist"))
                .andExpect(jsonPath("$.data.contactEmail").value("ops@example.com"))
                .andExpect(jsonPath("$.data.allowRegistration").value(false))
                .andExpect(jsonPath("$.data.enableAI").value(true))
                .andExpect(jsonPath("$.data.maintenanceMode").value(true));

            AdminSettings stored = adminSettingsMapper.selectById(1L);
            assertThat(stored).isNotNull();
            assertThat(stored.getPlatformName()).isEqualTo("Learning OS QA");
            assertThat(stored.getContactEmail()).isEqualTo("ops@example.com");
            assertThat(stored.getAllowRegistration()).isFalse();
            assertThat(stored.getEnableAi()).isTrue();
            assertThat(stored.getMaintenanceMode()).isTrue();
            assertThat(stored.getUpdatedBy()).isEqualTo(1L);
        } finally {
            restoreSettings(snapshot);
        }
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void updateUserStatusPersistsInAdminList() throws Exception {
        User user = createUser();
        try {
            mockMvc.perform(put("/api/admin/users/{id}/status", user.getId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"enabled": false}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

            assertThat(queryEnabled(user.getId(), user.getUsername())).isFalse();

            mockMvc.perform(put("/api/admin/users/{id}/status", user.getId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"enabled": true}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

            assertThat(queryEnabled(user.getId(), user.getUsername())).isTrue();
        } finally {
            adminUserStatusMapper.deleteById(user.getId());
            userMapper.deleteById(user.getId());
        }
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void updateUserStatusReturns404WhenUserMissing() throws Exception {
        mockMvc.perform(put("/api/admin/users/{id}/status", 99999999L)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"enabled": false}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(404))
            .andExpect(jsonPath("$.msg").value("用户不存在"));
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void adminCanCreateTeacherUser() throws Exception {
        String stamp = String.valueOf(System.currentTimeMillis());
        String username = "teacher_" + stamp;
        String email = "teacher-" + stamp + "@example.com";
        Long createdUserId = null;
        try {
            MvcResult result = mockMvc.perform(post("/api/admin/users")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "username": "%s",
                          "nickname": "Teacher %s",
                          "email": "%s",
                          "role": "TEACHER",
                          "password": "secret123"
                        }
                        """.formatted(username, stamp, email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value(username))
                .andExpect(jsonPath("$.data.role").value("TEACHER"))
                .andReturn();

            createdUserId = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asLong();

            User created = userMapper.selectById(createdUserId);
            assertThat(created).isNotNull();
            assertThat(created.getPasswordHash()).isNotBlank();
        } finally {
            if (createdUserId != null) {
                adminUserStatusMapper.deleteById(createdUserId);
                userMapper.deleteById(createdUserId);
            }
        }
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void adminCanDeleteUser() throws Exception {
        User user = createUser();
        try {
            mockMvc.perform(delete("/api/admin/users/{id}", user.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

            assertThat(userMapper.selectById(user.getId())).isNull();
        } finally {
            adminUserStatusMapper.deleteById(user.getId());
            userMapper.deleteById(user.getId());
        }
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void adminNoticePriorityPersistsInAdminList() throws Exception {
        Long noticeId = null;
        try {
            mockMvc.perform(post("/api/admin/notices")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "title": "Priority Notice",
                          "content": "Need immediate attention",
                          "priority": "HIGH"
                        }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();

            Notice created = noticeMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Notice>()
                .eq(Notice::getTitle, "Priority Notice")
                .orderByDesc(Notice::getId)
                .last("limit 1"));
            assertThat(created).isNotNull();
            noticeId = created.getId();
            assertThat(created.getPriority()).isEqualTo("HIGH");
            assertThat(created.getCreatedBy()).isEqualTo(1L);

            mockMvc.perform(put("/api/admin/notices/{id}", noticeId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "priority": "NORMAL"
                        }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

            MvcResult listResult = mockMvc.perform(get("/api/admin/notices")
                    .param("page", "1")
                    .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();

            JsonNode records = objectMapper.readTree(listResult.getResponse().getContentAsString())
                .path("data")
                .path("records");
            JsonNode target = null;
            for (JsonNode node : records) {
                if (node.path("id").asLong() == noticeId) {
                    target = node;
                    break;
                }
            }
            assertThat(target).isNotNull();
            assertThat(target.path("priority").asText()).isEqualTo("NORMAL");
            assertThat(target.path("creatorName").asText()).isNotBlank();
        } finally {
            if (noticeId != null) {
                noticeMapper.deleteById(noticeId);
            }
        }
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void adminLogsSupportTypeAndTimeRangeFilters() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        String activityType = "ADMIN_LOG_TEST_" + System.currentTimeMillis();
        User teacher = createUser("TEACHER");
        Course course = createCourse(teacher.getId());
        Classroom classroom = createClassroom(teacher.getId());
        ClassActivityLog matched = createActivityLog(classroom.getId(), course.getId(), teacher.getId(), activityType, "Log Match", "within range", now.minusMinutes(10));
        ClassActivityLog filteredOut = createActivityLog(classroom.getId(), course.getId(), teacher.getId(), "ADMIN_LOG_OTHER_" + System.currentTimeMillis(), "Log Skip", "outside type", now.minusDays(2));
        try {
            mockMvc.perform(get("/api/admin/logs")
                    .param("page", "1")
                    .param("size", "10")
                    .param("type", activityType)
                    .param("start", now.minusHours(1).toString())
                    .param("end", now.plusMinutes(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(matched.getId()))
                .andExpect(jsonPath("$.data.records[0].activityType").value(activityType))
                .andExpect(jsonPath("$.data.records[0].title").value("Log Match"))
                .andExpect(jsonPath("$.data.records[0].summary").value("within range"))
                .andExpect(jsonPath("$.data.records[0].userName").isNotEmpty())
                .andExpect(jsonPath("$.data.records[0].occurredAt").isNotEmpty());
        } finally {
            classActivityLogMapper.deleteById(matched.getId());
            classActivityLogMapper.deleteById(filteredOut.getId());
            classroomMapper.deleteById(classroom.getId());
            courseMapper.deleteById(course.getId());
            userMapper.deleteById(teacher.getId());
        }
    }

    private User createUser() {
        return createUser("STUDENT");
    }

    private User createUser(String role) {
        String stamp = String.valueOf(System.nanoTime());
        User user = new User();
        user.setEmail("admin-status-" + stamp + "@example.com");
        user.setUsername("admin_status_" + stamp);
        user.setRole(role);
        user.setNickname("Admin Status");
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    private void ensureUser(Long userId, String role) {
        if (userMapper.selectById(userId) != null) {
            return;
        }
        User user = new User();
        user.setId(userId);
        user.setEmail("admin-principal-" + userId + "@example.com");
        user.setUsername("admin_principal_" + userId);
        user.setRole(role);
        user.setNickname("Admin Principal " + userId);
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);
    }

    private Course createCourse(Long teacherId) {
        Course course = new Course();
        course.setTitle("Admin log course " + System.currentTimeMillis());
        course.setDescription("FK-safe admin log fixture");
        course.setTeacherId(teacherId);
        course.setStatus(1);
        course.setViewCount(0);
        course.setEnrollCount(0);
        course.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(course);
        return course;
    }

    private Classroom createClassroom(Long teacherId) {
        String code = "AL" + Long.toUnsignedString(System.nanoTime(), 36);
        Classroom classroom = new Classroom();
        classroom.setName("Admin log class " + System.currentTimeMillis());
        classroom.setCode(code.length() > 16 ? code.substring(0, 16) : code);
        classroom.setDescription("FK-safe admin log fixture");
        classroom.setTeacherId(teacherId);
        classroom.setCreatedAt(LocalDateTime.now());
        classroomMapper.insert(classroom);
        return classroom;
    }

    private ClassActivityLog createActivityLog(Long classId, Long courseId, Long userId, String activityType, String title, String summary, LocalDateTime occurredAt) {
        ClassActivityLog log = new ClassActivityLog();
        log.setClassId(classId);
        log.setCourseId(courseId);
        log.setUserId(userId);
        log.setActivityType(activityType);
        log.setTitle(title);
        log.setSummary(summary);
        log.setImportance(1);
        log.setOccurredAt(occurredAt);
        log.setCreatedAt(occurredAt);
        classActivityLogMapper.insert(log);
        return log;
    }

    private Boolean queryEnabled(Long userId, String keyword) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/admin/users")
                .param("page", "1")
                .param("size", "20")
                .param("keyword", keyword))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andReturn();
        JsonNode records = objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path("records");
        for (JsonNode node : records) {
            if (node.path("id").asLong() == userId) {
                return node.path("enabled").asBoolean();
            }
        }
        return null;
    }

    private AdminSettings copySettings(AdminSettings source) {
        if (source == null) {
            return null;
        }
        AdminSettings snapshot = new AdminSettings();
        snapshot.setId(source.getId());
        snapshot.setPlatformName(source.getPlatformName());
        snapshot.setDescription(source.getDescription());
        snapshot.setContactEmail(source.getContactEmail());
        snapshot.setAllowRegistration(source.getAllowRegistration());
        snapshot.setEnableAi(source.getEnableAi());
        snapshot.setMaintenanceMode(source.getMaintenanceMode());
        snapshot.setUpdatedAt(source.getUpdatedAt());
        snapshot.setUpdatedBy(source.getUpdatedBy());
        return snapshot;
    }

    private void restoreSettings(AdminSettings snapshot) {
        if (snapshot == null) {
            adminSettingsMapper.deleteById(1L);
            return;
        }
        if (adminSettingsMapper.selectById(snapshot.getId()) == null) {
            adminSettingsMapper.insert(snapshot);
        } else {
            adminSettingsMapper.updateById(snapshot);
        }
    }
}
