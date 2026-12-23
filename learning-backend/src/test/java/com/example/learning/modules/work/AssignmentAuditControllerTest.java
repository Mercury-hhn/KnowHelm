package com.example.learning.modules.work;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentAuditMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class AssignmentAuditControllerTest extends AbstractIntegrationTest {

    @Autowired
    private AssignmentAuditMapper assignmentAuditMapper;

    @Autowired
    private AssignmentMapper assignmentMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private SubmissionMapper submissionMapper;

    @Autowired
    private UserMapper userMapper;

    private AssignmentFixture createAssignmentFixture() {
        ensureUser(2L, "audit_teacher", "TEACHER");
        ensureUser(3L, "audit_admin", "ADMIN");
        ensureUser(4L, "audit_student", "STUDENT");
        ensureUser(5L, "audit_other_teacher", "TEACHER");

        Course course = new Course();
        course.setTeacherId(2L);
        course.setTitle("Audit Course");
        course.setDescription("Course for assignment audit controller tests");
        course.setStatus(1);
        course.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(course);

        Assignment assignment = new Assignment();
        assignment.setCourseId(course.getId());
        assignment.setTitle("Audit Assignment");
        assignment.setCreatedAt(LocalDateTime.now());
        assignmentMapper.insert(assignment);

        Submission submission = new Submission();
        submission.setAssignmentId(assignment.getId());
        submission.setUserId(4L);
        submission.setContent("Audit submission");
        submission.setCreatedAt(LocalDateTime.now());
        submissionMapper.insert(submission);

        return new AssignmentFixture(assignment.getId(), course.getId(), submission.getId());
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

    private void insertAudit(AssignmentFixture fixture, Long operatorId, boolean aiUsed) {
        AssignmentAudit audit = new AssignmentAudit();
        audit.setAssignmentId(fixture.assignmentId());
        audit.setSubmissionId(fixture.submissionId());
        audit.setOperatorId(operatorId);
        audit.setAction(aiUsed ? "GRADE_AI" : "GRADE_MANUAL");
        audit.setSource(aiUsed ? "AI" : "MANUAL");
        audit.setBeforeScore(BigDecimal.valueOf(80));
        audit.setAfterScore(BigDecimal.valueOf(90));
        audit.setMessage(aiUsed ? "AI score applied" : "Manual adjustment");
        audit.setAiUsed(aiUsed);
        audit.setCreatedAt(LocalDateTime.now().minusMinutes(aiUsed ? 5 : 1));
        assignmentAuditMapper.insert(audit);
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void teacherCanViewAuditRecords() throws Exception {
        AssignmentFixture fixture = createAssignmentFixture();
        insertAudit(fixture, 2L, false);
        insertAudit(fixture, 2L, true);

        mockMvc.perform(get("/api/assignments/{id}/audits", fixture.assignmentId())
                .param("page", "1")
                .param("size", "5")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.total").value(2))
            .andExpect(jsonPath("$.data.records[0].assignmentId").value(fixture.assignmentId()))
            .andExpect(jsonPath("$.data.records[0].courseId").value(fixture.courseId()));
    }

    @Test
    @WithMockUser(username = "5", authorities = "TEACHER")
    void otherTeacherCannotAccessAudits() throws Exception {
        AssignmentFixture fixture = createAssignmentFixture();
        insertAudit(fixture, 2L, false);

        mockMvc.perform(get("/api/assignments/{id}/audits", fixture.assignmentId())
                .param("page", "1")
                .param("size", "5")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @WithMockUser(username = "3", authorities = "ADMIN")
    void adminCanViewAllAudits() throws Exception {
        AssignmentFixture fixture = createAssignmentFixture();
        insertAudit(fixture, 2L, false);

        mockMvc.perform(get("/api/assignments/{id}/audits", fixture.assignmentId())
                .param("page", "1")
                .param("size", "5")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.records[0].operatorId").value(2));
    }

    private record AssignmentFixture(Long assignmentId, Long courseId, Long submissionId) {
    }
}
