package com.example.learning.modules.work;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.notification.entity.Notification;
import com.example.learning.modules.notification.mapper.NotificationMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentAuditMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
public class AssignmentControllerTest extends AbstractIntegrationTest {

    @Autowired
    private AssignmentAuditMapper assignmentAuditMapper;

    @Autowired
    private AssignmentMapper assignmentMapper;

    @Autowired
    private ClassActivityLogMapper classActivityLogMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private EnrollMapper enrollMapper;

    @Autowired
    private NotificationMapper notificationMapper;

    @Autowired
    private SubmissionMapper submissionMapper;

    @Autowired
    private UserMapper userMapper;

    private long auditCount;
    private long activityCount;
    private long notificationCount;

    @BeforeEach
    void captureBaseline() {
        auditCount = safeCount(() -> assignmentAuditMapper.selectCount(new LambdaQueryWrapper<AssignmentAudit>()));
        activityCount = safeCount(() -> classActivityLogMapper.selectCount(null));
        notificationCount = safeCount(() -> notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()));
    }

    @Test
    @WithMockUser(username = "3", authorities = "STUDENT")
    void submitAssignment() throws Exception {
        AssignmentFixture fixture = createAssignmentFixture(false);

        mockMvc.perform(post("/api/submissions")
                .param("assignmentId", String.valueOf(fixture.assignmentId()))
                .param("content", "My latest answer"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.content").value("My latest answer"));

        assertThat(safeCount(() -> assignmentAuditMapper.selectCount(new LambdaQueryWrapper<AssignmentAudit>())))
            .isGreaterThan(auditCount);
        assertThat(safeCount(() -> classActivityLogMapper.selectCount(null)))
            .isGreaterThan(activityCount);
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void manualGradeSubmission() throws Exception {
        AssignmentFixture fixture = createAssignmentFixture(true);
        String payload = "{\"score\":95}";
        mockMvc.perform(put("/api/submissions/{id}/score", fixture.submissionId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));

        assertThat(safeCount(() -> assignmentAuditMapper.selectCount(new LambdaQueryWrapper<AssignmentAudit>())))
            .isGreaterThan(auditCount);
        assertThat(safeCount(() -> classActivityLogMapper.selectCount(null)))
            .isGreaterThan(activityCount);
        assertThat(safeCount(() -> notificationMapper.selectCount(new LambdaQueryWrapper<Notification>())))
            .isGreaterThan(notificationCount);
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void adminCanGradeSubmission() throws Exception {
        AssignmentFixture fixture = createAssignmentFixture(true);

        mockMvc.perform(put("/api/submissions/{id}/score", fixture.submissionId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"score\":88}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));

        assertThat(safeCount(() -> assignmentAuditMapper.selectCount(new LambdaQueryWrapper<AssignmentAudit>())))
            .isGreaterThan(auditCount);
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void aiGradeSubmission() throws Exception {
        AssignmentFixture fixture = createAssignmentFixture(true);
        Submission before = submissionMapper.selectById(fixture.submissionId());
        long submissionCount = safeCount(() -> submissionMapper.selectCount(new LambdaQueryWrapper<Submission>()
            .eq(Submission::getAssignmentId, fixture.assignmentId())
            .eq(Submission::getUserId, 3L)));
        String payload = """
            {"assignmentId":%d,"userId":3,"content":"Answer text","submissionId":%d,"rubric":"Clarity","maxScore":100}
            """.formatted(fixture.assignmentId(), fixture.submissionId());
        mockMvc.perform(post("/api/ai/grade").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.score").value(80));

        Submission after = submissionMapper.selectById(fixture.submissionId());
        assertThat(after.getContent()).isEqualTo(before.getContent());
        assertThat(after.getScore()).isEqualTo(80);
        assertThat(safeCount(() -> submissionMapper.selectCount(new LambdaQueryWrapper<Submission>()
            .eq(Submission::getAssignmentId, fixture.assignmentId())
            .eq(Submission::getUserId, 3L)))).isEqualTo(submissionCount);
        assertThat(safeCount(() -> assignmentAuditMapper.selectCount(new LambdaQueryWrapper<AssignmentAudit>())))
            .isGreaterThan(auditCount);
        assertThat(safeCount(() -> classActivityLogMapper.selectCount(null)))
            .isGreaterThan(activityCount);
        assertThat(safeCount(() -> notificationMapper.selectCount(new LambdaQueryWrapper<Notification>())))
            .isGreaterThan(notificationCount);
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void aiGradeRequiresSubmissionIdAndDoesNotCreateSubmission() throws Exception {
        AssignmentFixture fixture = createAssignmentFixture(false);
        long submissionCountBefore = safeCount(() -> submissionMapper.selectCount(new LambdaQueryWrapper<Submission>()
            .eq(Submission::getAssignmentId, fixture.assignmentId())
            .eq(Submission::getUserId, 3L)));
        String payload = """
            {"assignmentId":%d,"userId":3,"content":"Answer text","rubric":"Clarity","maxScore":100}
            """.formatted(fixture.assignmentId());

        mockMvc.perform(post("/api/ai/grade").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.msg").value("提交 ID 不能为空"))
            .andExpect(jsonPath("$.data").doesNotExist());

        assertThat(safeCount(() -> submissionMapper.selectCount(new LambdaQueryWrapper<Submission>()
            .eq(Submission::getAssignmentId, fixture.assignmentId())
            .eq(Submission::getUserId, 3L)))).isEqualTo(submissionCountBefore);
        assertThat(safeCount(() -> assignmentAuditMapper.selectCount(new LambdaQueryWrapper<AssignmentAudit>())))
            .isEqualTo(auditCount);
        assertThat(safeCount(() -> classActivityLogMapper.selectCount(null)))
            .isEqualTo(activityCount);
        assertThat(safeCount(() -> notificationMapper.selectCount(new LambdaQueryWrapper<Notification>())))
            .isEqualTo(notificationCount);
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void listTeachingAssignments() throws Exception {
        createAssignmentFixture(false);

        mockMvc.perform(get("/api/assignments/teaching"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @WithMockUser(username = "3", authorities = "STUDENT")
    void listLearningAssignments() throws Exception {
        createAssignmentFixture(false);

        mockMvc.perform(get("/api/assignments/learning"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data").isArray());
    }

    private AssignmentFixture createAssignmentFixture(boolean withSubmission) {
        ensureUser(1L, "assignment_admin", "ADMIN");
        ensureUser(2L, "assignment_teacher", "TEACHER");
        ensureUser(3L, "assignment_student", "STUDENT");

        Course course = new Course();
        course.setTeacherId(2L);
        course.setTitle("Assignment Course");
        course.setDescription("Course for assignment controller tests");
        course.setStatus(1);
        course.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(course);

        Enroll enroll = new Enroll();
        enroll.setCourseId(course.getId());
        enroll.setUserId(3L);
        enroll.setCreatedAt(LocalDateTime.now());
        enrollMapper.insert(enroll);

        Assignment assignment = new Assignment();
        assignment.setCourseId(course.getId());
        assignment.setTitle("Assignment Controller Task");
        assignment.setCreatedAt(LocalDateTime.now());
        assignmentMapper.insert(assignment);

        Long submissionId = null;
        if (withSubmission) {
            Submission submission = new Submission();
            submission.setAssignmentId(assignment.getId());
            submission.setUserId(3L);
            submission.setContent("Initial answer");
            submission.setCreatedAt(LocalDateTime.now());
            submissionMapper.insert(submission);
            submissionId = submission.getId();
        }

        return new AssignmentFixture(assignment.getId(), submissionId);
    }

    private void ensureUser(Long id, String username, String role) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setPasswordHash("noop");
        user.setRole(role);
        user.setNickname(username);
        user.setCreatedAt(LocalDateTime.now());
        if (userMapper.selectById(id) == null) {
            userMapper.insert(user);
        } else {
            userMapper.updateById(user);
        }
    }

    private long safeCount(CountSupplier supplier) {
        Long count = supplier.get();
        return count == null ? 0L : count;
    }

    @FunctionalInterface
    private interface CountSupplier {
        Long get();
    }

    private record AssignmentFixture(Long assignmentId, Long submissionId) {
    }
}

