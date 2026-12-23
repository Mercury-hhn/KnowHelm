package com.example.learning.modules.peer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.peer.entity.PeerReviewAssignment;
import com.example.learning.modules.peer.entity.PeerReviewResult;
import com.example.learning.modules.peer.entity.PeerReviewTask;
import com.example.learning.modules.peer.mapper.PeerReviewAssignmentMapper;
import com.example.learning.modules.peer.mapper.PeerReviewResultMapper;
import com.example.learning.modules.peer.mapper.PeerReviewTaskMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class PeerReviewControllerTest extends AbstractIntegrationTest {

    @Autowired
    private AssignmentMapper assignmentMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private PeerReviewAssignmentMapper peerReviewAssignmentMapper;

    @Autowired
    private PeerReviewResultMapper peerReviewResultMapper;

    @Autowired
    private PeerReviewTaskMapper peerReviewTaskMapper;

    @Autowired
    private SubmissionMapper submissionMapper;

    @Autowired
    private UserMapper userMapper;

    @Test
    void databaseRejectsASecondTaskForTheSameAssignment() {
        PeerFixture fixture = createPeerFixture(7321L, 7322L, "Unique task", "Answer", 100);
        PeerReviewTask duplicate = new PeerReviewTask();
        duplicate.setAssignmentId(fixture.assignmentId());
        duplicate.setPeerCount(1);
        duplicate.setMaxScore(100);
        duplicate.setStatus("OPEN");
        assertThatThrownBy(() -> peerReviewTaskMapper.insert(duplicate))
            .isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
        // PostgreSQL marks the transaction failed after a constraint violation.
        // Do not query in this transaction; the test transaction rolls back.
    }

    @Test
    @WithMockUser(username = "7101", authorities = "STUDENT")
    void myAllTasksReturnsOnlyCurrentReviewerAssignmentsWithTaskAndSubmissionDetails() throws Exception {
        PeerFixture ownFirst = createPeerFixture(7101L, 7102L, "Peer Review One", "First answer", 50);
        PeerFixture ownSecond = createPeerFixture(7101L, 7103L, "Peer Review Two", "Second answer", 20);
        PeerFixture foreign = createPeerFixture(7199L, 7104L, "Foreign Review", "Foreign answer", 30);
        markSubmitted(ownSecond.taskId(), 7101L, ownSecond.submissionId(), 18, "Reviewed");

        mockMvc.perform(get("/api/peer-review/my-tasks"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data[*].taskId", hasItem(ownFirst.taskId().intValue())))
            .andExpect(jsonPath("$.data[*].taskId", hasItem(ownSecond.taskId().intValue())))
            .andExpect(jsonPath("$.data[*].taskId", not(hasItem(foreign.taskId().intValue()))))
            .andExpect(jsonPath("$.data[*].assignmentTitle", hasItem("Peer Review One")))
            .andExpect(jsonPath("$.data[*].content", hasItem("First answer")))
            .andExpect(jsonPath("$.data[*].rubric", hasItem("Clarity rubric")))
            .andExpect(jsonPath("$.data[*].maxScore", hasItem(50)))
            .andExpect(jsonPath("$.data[*].status", hasItem("PENDING")))
            .andExpect(jsonPath("$.data[*].status", hasItem("COMPLETED")))
            .andExpect(jsonPath("$.data[*].taskStatus", everyItem(org.hamcrest.Matchers.is("OPEN"))))
            .andExpect(jsonPath("$.data[?(@.taskId==%d)].score".formatted(ownSecond.taskId()), hasItem(18)))
            .andExpect(jsonPath("$.data[?(@.taskId==%d)].comment".formatted(ownSecond.taskId()), hasItem("Reviewed")));
    }

    @Test
    @WithMockUser(username = "7111", authorities = "STUDENT")
    void assignmentScopedLegacyMyTasksStillWorks() throws Exception {
        PeerFixture fixture = createPeerFixture(7111L, 7112L, "Legacy Peer Review", "Legacy answer", 100);
        createPeerFixture(7111L, 7113L, "Other Peer Review", "Other answer", 100);

        mockMvc.perform(get("/api/assignments/{id}/peer-review/my-tasks", fixture.assignmentId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data[*].assignmentId", everyItem(org.hamcrest.Matchers.is(fixture.assignmentId().intValue()))))
            .andExpect(jsonPath("$.data[*].submissionId", hasItem(fixture.submissionId().intValue())));
    }

    @Test
    @WithMockUser(username = "7121", authorities = "STUDENT")
    void submitRequiresAssignedReviewerForTaskAndSubmission() throws Exception {
        PeerFixture fixture = createPeerFixture(7122L, 7123L, "Unauthorized Peer Review", "Answer", 100);

        mockMvc.perform(post("/api/peer-review/{taskId}/submit", fixture.taskId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":%d,\"score\":80,\"comment\":\"没有被分配也不能提交\"}".formatted(fixture.submissionId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @WithMockUser(username = "7131", authorities = "STUDENT")
    void submitRejectsScoreOutsideTaskMaxScore() throws Exception {
        PeerFixture fixture = createPeerFixture(7131L, 7132L, "Boundary Peer Review", "Answer", 30);

        mockMvc.perform(post("/api/peer-review/{taskId}/submit", fixture.taskId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":%d,\"score\":31,\"comment\":\"超过上限\"}".formatted(fixture.submissionId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @WithMockUser(username = "7133", authorities = "STUDENT")
    void submitRejectsDecimalAndOverflowIntegerInputs() throws Exception {
        PeerFixture fixture = createPeerFixture(7133L, 7134L, "Exact Integer Peer Review", "Answer", 100);

        mockMvc.perform(post("/api/peer-review/{taskId}/submit", fixture.taskId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":%d,\"score\":88.5,\"comment\":\"小数分数不能提交\"}".formatted(fixture.submissionId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/api/peer-review/{taskId}/submit", fixture.taskId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":9223372036854775808,\"score\":88,\"comment\":\"溢出提交ID不能提交\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @WithMockUser(username = "7135", authorities = "STUDENT")
    void submitRejectsClosedPeerReviewTask() throws Exception {
        PeerFixture fixture = createPeerFixture(7135L, 7136L, "Closed Peer Review", "Answer", 100);
        PeerReviewTask task = peerReviewTaskMapper.selectById(fixture.taskId());
        task.setStatus("CLOSED");
        peerReviewTaskMapper.updateById(task);

        mockMvc.perform(post("/api/peer-review/{taskId}/submit", fixture.taskId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":%d,\"score\":88,\"comment\":\"已经关闭的任务不能再次提交\"}".formatted(fixture.submissionId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(409));
    }

    @Test
    @WithMockUser(username = "7141", authorities = "STUDENT")
    void submitRejectsSecondWriteAfterSubmitted() throws Exception {
        PeerFixture fixture = createPeerFixture(7141L, 7142L, "Duplicate Peer Review", "Answer", 100);

        mockMvc.perform(post("/api/peer-review/{taskId}/submit", fixture.taskId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":%d,\"score\":88,\"comment\":\"第一次提交不少于十字\"}".formatted(fixture.submissionId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/peer-review/{taskId}/submit", fixture.taskId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":%d,\"score\":90,\"comment\":\"第二次重复提交应当被拒绝\"}".formatted(fixture.submissionId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(409));

        PeerReviewResult saved = peerReviewResultMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewResult>()
                .eq(PeerReviewResult::getTaskId, fixture.taskId())
                .eq(PeerReviewResult::getReviewerId, 7141L)
                .eq(PeerReviewResult::getSubmissionId, fixture.submissionId()));
        assertThat(saved.getScore()).isEqualTo(88);
        assertThat(saved.getComment()).isEqualTo("第一次提交不少于十字");
        assertThat(saved.getSubmittedAt()).isNotNull();
    }

    @Test
    @WithMockUser(username = "7143", authorities = "STUDENT")
    void submitFinalizesExistingDraftUsingProductionMapper() throws Exception {
        PeerFixture fixture = createPeerFixture(7143L, 7144L, "Draft Peer Review", "Answer", 100);
        markDraft(fixture.taskId(), 7143L, fixture.submissionId(), 10, "draft");
        PeerReviewResult draft = peerReviewResultMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewResult>()
                .eq(PeerReviewResult::getTaskId, fixture.taskId()));

        mockMvc.perform(post("/api/peer-review/{taskId}/submit", fixture.taskId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":%d,\"score\":88,\"comment\":\"final feedback\"}".formatted(fixture.submissionId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.id").value(draft.getId().intValue()));

        PeerReviewResult saved = peerReviewResultMapper.selectById(draft.getId());
        assertThat(saved.getScore()).isEqualTo(88);
        assertThat(saved.getComment()).isEqualTo("final feedback");
        assertThat(saved.getSubmittedAt()).isNotNull();
        assertThat(peerReviewResultMapper.selectCount(new LambdaQueryWrapper<PeerReviewResult>()
            .eq(PeerReviewResult::getTaskId, fixture.taskId()))).isEqualTo(1);
    }

    @Test
    @WithMockUser(username = "7201", authorities = "TEACHER")
    void setupAllowsAssignmentOwner() throws Exception {
        Long assignmentId = createOwnedAssignment(7201L, "Owner Setup Peer Review");
        addSetupSubmissions(assignmentId);

        mockMvc.perform(post("/api/assignments/{id}/peer-review/setup", assignmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"peerCount\":1,\"rubric\":\"Owner rubric\",\"maxScore\":50}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.assignmentId").value(assignmentId.intValue()))
            .andExpect(jsonPath("$.data.createdBy").value(7201));
    }

    @Test
    @WithMockUser(username = "7205", authorities = "TEACHER")
    void setupRejectsDuplicatePeerReviewTaskForAssignment() throws Exception {
        PeerFixture fixture = createPeerFixture(7206L, 7207L, "Duplicate Setup Peer Review", "Answer", 50);
        Long assignmentId = fixture.assignmentId();
        Course course = courseMapper.selectById(assignmentMapper.selectById(assignmentId).getCourseId());
        ensureUser(7205L, "peer_owner_7205", "TEACHER");
        course.setTeacherId(7205L);
        courseMapper.updateById(course);
        PeerReviewTask existing = new PeerReviewTask();
        existing.setAssignmentId(assignmentId);
        existing.setPeerCount(1);
        existing.setRubric("Existing rubric");
        existing.setMaxScore(50);
        existing.setStatus("OPEN");
        existing.setCreatedBy(7205L);
        existing.setCreatedAt(OffsetDateTime.now());
        existing.setId(fixture.taskId());
        peerReviewTaskMapper.updateById(existing);

        mockMvc.perform(post("/api/assignments/{id}/peer-review/setup", assignmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"peerCount\":1,\"rubric\":\"New rubric\",\"maxScore\":50}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(409));

        Long taskCount = peerReviewTaskMapper.selectCount(
            new LambdaQueryWrapper<PeerReviewTask>().eq(PeerReviewTask::getAssignmentId, assignmentId));
        assertThat(taskCount).isEqualTo(1);
    }

    @Test
    @WithMockUser(username = "7202", authorities = "TEACHER")
    void setupRejectsCrossTeacherAssignment() throws Exception {
        Long assignmentId = createOwnedAssignment(7203L, "Foreign Setup Peer Review");

        mockMvc.perform(post("/api/assignments/{id}/peer-review/setup", assignmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"peerCount\":1,\"rubric\":\"Foreign rubric\",\"maxScore\":50}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void setupAllowsAdminForAnyAssignment() throws Exception {
        Long assignmentId = createOwnedAssignment(7204L, "Admin Setup Peer Review");
        addSetupSubmissions(assignmentId);

        mockMvc.perform(post("/api/assignments/{id}/peer-review/setup", assignmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"peerCount\":1,\"rubric\":\"Admin rubric\",\"maxScore\":60}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.assignmentId").value(assignmentId.intValue()));
    }

    @Test
    @WithMockUser(username = "7211", authorities = "TEACHER")
    void reportAllowsAssignmentOwner() throws Exception {
        PeerFixture fixture = createReportFixture(7211L, 7212L, 7213L, "Owner Report Peer Review");
        markDraft(fixture.taskId(), 7298L, fixture.submissionId(), 99, "Draft comment");
        markDraft(fixture.taskId(), 7299L, fixture.submissionId(), null, "Missing score comment");
        markSubmitted(fixture.taskId(), 7300L, fixture.submissionId(), 101, "Invalid score comment");

        mockMvc.perform(get("/api/assignments/{id}/peer-review/report", fixture.assignmentId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data[0].submissionId").value(fixture.submissionId().intValue()))
            .andExpect(jsonPath("$.data[0].avgScore").value(42))
            .andExpect(jsonPath("$.data[0].reviewCount").value(1))
            .andExpect(jsonPath("$.data[0].comments", not(hasItem("Draft comment"))))
            .andExpect(jsonPath("$.data[0].comments", not(hasItem("Missing score comment"))))
            .andExpect(jsonPath("$.data[0].comments", not(hasItem("Invalid score comment"))));
    }

    @Test
    @WithMockUser(username = "7214", authorities = "TEACHER")
    void reportRejectsCrossTeacherAssignment() throws Exception {
        PeerFixture fixture = createReportFixture(7215L, 7216L, 7217L, "Foreign Report Peer Review");

        mockMvc.perform(get("/api/assignments/{id}/peer-review/report", fixture.assignmentId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void reportAllowsAdminForAnyAssignment() throws Exception {
        PeerFixture fixture = createReportFixture(7218L, 7219L, 7220L, "Admin Report Peer Review");

        mockMvc.perform(get("/api/assignments/{id}/peer-review/report", fixture.assignmentId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data[0].submissionId").value(fixture.submissionId().intValue()));
    }

    @Test
    @WithMockUser(username = "7341", authorities = "TEACHER")
    void closeIsIdempotentAndPreservesReportAndAllocations() throws Exception {
        var fixture = createReportFixture(7341L, 7342L, 7343L, "Close owner");
        for (int repeat = 0; repeat < 2; repeat++) {
            mockMvc.perform(put("/api/assignments/{id}/peer-review/close", fixture.assignmentId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(fixture.taskId().intValue()))
                .andExpect(jsonPath("$.data.status").value("CLOSED"));
        }
        assertThat(peerReviewAssignmentMapper.selectCount(new LambdaQueryWrapper<PeerReviewAssignment>()
            .eq(PeerReviewAssignment::getTaskId, fixture.taskId()))).isEqualTo(1);
        assertThat(peerReviewResultMapper.selectCount(new LambdaQueryWrapper<PeerReviewResult>()
            .eq(PeerReviewResult::getTaskId, fixture.taskId()))).isEqualTo(1);
        mockMvc.perform(get("/api/assignments/{id}/peer-review/report", fixture.assignmentId()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].avgScore").value(42));
        mockMvc.perform(post("/api/assignments/{id}/peer-review/setup", fixture.assignmentId())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(409));
    }

    @Test
    @WithMockUser(username = "7344", authorities = "TEACHER")
    void closeRejectsForeignAssignmentAndMissingTask() throws Exception {
        var foreign = createReportFixture(7345L, 7346L, 7347L, "Close foreign");
        mockMvc.perform(put("/api/assignments/{id}/peer-review/close", foreign.assignmentId()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(403));
        assertThat(peerReviewTaskMapper.selectById(foreign.taskId()).getStatus()).isEqualTo("OPEN");
        var missingTask = createOwnedAssignment(7344L, "Close absent task");
        mockMvc.perform(put("/api/assignments/{id}/peer-review/close", missingTask))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(404));
        mockMvc.perform(put("/api/assignments/{id}/peer-review/close", Long.MAX_VALUE))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @WithMockUser(username = "7348", authorities = "STUDENT")
    void closeRejectsStudentRoleWithoutMutation() throws Exception {
        var fixture = createReportFixture(7349L, 7348L, 7350L, "Close student refusal");
        mockMvc.perform(put("/api/assignments/{id}/peer-review/close", fixture.assignmentId()))
            .andExpect(status().isForbidden());
        assertThat(peerReviewTaskMapper.selectById(fixture.taskId()).getStatus()).isEqualTo("OPEN");
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void closeAllowsAdminOnForeignAssignment() throws Exception {
        var fixture = createReportFixture(7351L, 7352L, 7353L, "Close admin");
        mockMvc.perform(put("/api/assignments/{id}/peer-review/close", fixture.assignmentId()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.id").value(fixture.taskId().intValue()))
            .andExpect(jsonPath("$.data.status").value("CLOSED"));
    }

    @Test
    @WithMockUser(username = "7361", authorities = "TEACHER")
    void taskStateDistinguishesAbsentOpenEmptyAllocatedAndClosedWithoutMutating() throws Exception {
        Long assignment = createOwnedAssignment(7361L, "Task state owner");
        String url = "/api/assignments/" + assignment + "/peer-review/task";
        mockMvc.perform(get(url)).andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "private, no-store"))
            .andExpect(jsonPath("$.code").value(0)).andExpect(jsonPath("$.data").isEmpty());
        addSetupSubmissions(assignment);
        var task = new PeerReviewTask();
        task.setAssignmentId(assignment); task.setPeerCount(1); task.setMaxScore(50);
        task.setRubric("Original rules"); task.setStatus("OPEN"); task.setCreatedBy(7361L);
        peerReviewTaskMapper.insert(task);
        mockMvc.perform(get(url)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(task.getId()))
            .andExpect(jsonPath("$.data.assignmentId").value(assignment))
            .andExpect(jsonPath("$.data.status").value("OPEN"))
            .andExpect(jsonPath("$.data.peerCount").value(1))
            .andExpect(jsonPath("$.data.maxScore").value(50))
            .andExpect(jsonPath("$.data.rubric").value("Original rules"))
            .andExpect(jsonPath("$.data.assignmentCount").value(0));
        mockMvc.perform(post("/api/assignments/{id}/peer-review/setup", assignment)
                .contentType(MediaType.APPLICATION_JSON).content("{\"peerCount\":2,\"maxScore\":100}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        for (int repeat = 0; repeat < 2; repeat++) {
            mockMvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(task.getId()))
                .andExpect(jsonPath("$.data.peerCount").value(1))
                .andExpect(jsonPath("$.data.maxScore").value(50))
                .andExpect(jsonPath("$.data.assignmentCount").value(2));
        }
        mockMvc.perform(put("/api/assignments/{id}/peer-review/close", assignment))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(get(url)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CLOSED"))
            .andExpect(jsonPath("$.data.assignmentCount").value(2));
        assertThat(peerReviewTaskMapper.selectById(task.getId()).getRubric()).isEqualTo("Original rules");
        assertThat(peerReviewAssignmentMapper.selectCount(new LambdaQueryWrapper<PeerReviewAssignment>()
            .eq(PeerReviewAssignment::getTaskId, task.getId()))).isEqualTo(2);
    }

    @Test
    @WithMockUser(username = "7362", authorities = "TEACHER")
    void taskStateRejectsForeignAssignmentAndMissingAssignment() throws Exception {
        var foreign = createReportFixture(7363L, 7364L, 7365L, "Task state foreign");
        mockMvc.perform(get("/api/assignments/{id}/peer-review/task", foreign.assignmentId()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(get("/api/assignments/{id}/peer-review/task", Long.MAX_VALUE))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(404));
        assertThat(peerReviewTaskMapper.selectById(foreign.taskId()).getStatus()).isEqualTo("OPEN");
    }

    @Test
    @WithMockUser(username = "1", authorities = "ADMIN")
    void taskStateAllowsAdminReadWithoutChangingResultsOrScores() throws Exception {
        var fixture = createReportFixture(7366L, 7367L, 7368L, "Task state admin");
        mockMvc.perform(get("/api/assignments/{id}/peer-review/task", fixture.assignmentId()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.id").value(fixture.taskId()))
            .andExpect(jsonPath("$.data.assignmentCount").value(1));
        assertThat(peerReviewResultMapper.selectCount(new LambdaQueryWrapper<PeerReviewResult>()
            .eq(PeerReviewResult::getTaskId, fixture.taskId()))).isEqualTo(1);
        assertThat(submissionMapper.selectById(fixture.submissionId()).getScore()).isNull();
    }

    @Test
    @WithMockUser(username = "7369", authorities = "STUDENT")
    void taskStateRejectsStudentRole() throws Exception {
        var fixture = createReportFixture(7370L, 7369L, 7371L, "Task state student");
        mockMvc.perform(get("/api/assignments/{id}/peer-review/task", fixture.assignmentId()))
            .andExpect(status().isForbidden());
    }

    private PeerFixture createPeerFixture(Long reviewerId, Long submitterId, String title, String content, Integer maxScore) {
        ensureUser(reviewerId, "peer_reviewer_" + reviewerId, "STUDENT");
        ensureUser(submitterId, "peer_submitter_" + submitterId, "STUDENT");

        Assignment assignment = createOwnedAssignmentEntity(9001L, title);

        Submission submission = new Submission();
        submission.setAssignmentId(assignment.getId());
        submission.setUserId(submitterId);
        submission.setContent(content);
        submission.setCreatedAt(LocalDateTime.now().minusHours(2));
        submissionMapper.insert(submission);

        PeerReviewTask task = new PeerReviewTask();
        task.setAssignmentId(assignment.getId());
        task.setPeerCount(1);
        task.setRubric("Clarity rubric");
        task.setMaxScore(maxScore);
        task.setStatus("OPEN");
        task.setCreatedBy(9001L);
        task.setCreatedAt(OffsetDateTime.now().minusHours(1));
        peerReviewTaskMapper.insert(task);

        PeerReviewAssignment reviewAssignment = new PeerReviewAssignment();
        reviewAssignment.setTaskId(task.getId());
        reviewAssignment.setReviewerId(reviewerId);
        reviewAssignment.setSubmissionId(submission.getId());
        peerReviewAssignmentMapper.insert(reviewAssignment);

        return new PeerFixture(assignment.getId(), task.getId(), submission.getId());
    }

    private PeerFixture createReportFixture(Long teacherId, Long reviewerId, Long submitterId, String title) {
        ensureUser(reviewerId, "peer_report_reviewer_" + reviewerId, "STUDENT");
        ensureUser(submitterId, "peer_report_submitter_" + submitterId, "STUDENT");

        Assignment assignment = createOwnedAssignmentEntity(teacherId, title);

        Submission submission = new Submission();
        submission.setAssignmentId(assignment.getId());
        submission.setUserId(submitterId);
        submission.setContent("Report answer");
        submission.setCreatedAt(LocalDateTime.now().minusHours(2));
        submissionMapper.insert(submission);

        PeerReviewTask task = new PeerReviewTask();
        task.setAssignmentId(assignment.getId());
        task.setPeerCount(1);
        task.setRubric("Report rubric");
        task.setMaxScore(100);
        task.setStatus("OPEN");
        task.setCreatedBy(teacherId);
        task.setCreatedAt(OffsetDateTime.now().minusHours(1));
        peerReviewTaskMapper.insert(task);

        PeerReviewAssignment allocation = new PeerReviewAssignment();
        allocation.setTaskId(task.getId());
        allocation.setReviewerId(reviewerId);
        allocation.setSubmissionId(submission.getId());
        peerReviewAssignmentMapper.insert(allocation);
        markSubmitted(task.getId(), reviewerId, submission.getId(), 42, "Report comment");
        return new PeerFixture(assignment.getId(), task.getId(), submission.getId());
    }

    private void addSetupSubmissions(Long assignmentId) {
        for (long userId : new long[]{7311L, 7312L}) {
            ensureUser(userId, "peer_setup_student_" + userId, "STUDENT");
            Submission submission = new Submission();
            submission.setAssignmentId(assignmentId);
            submission.setUserId(userId);
            submission.setContent("Setup answer");
            submission.setCreatedAt(LocalDateTime.now());
            submissionMapper.insert(submission);
        }
    }

    private Long createOwnedAssignment(Long teacherId, String title) {
        return createOwnedAssignmentEntity(teacherId, title).getId();
    }

    private Assignment createOwnedAssignmentEntity(Long teacherId, String title) {
        ensureUser(teacherId, "peer_teacher_" + teacherId, "TEACHER");

        Course course = new Course();
        course.setTeacherId(teacherId);
        course.setTitle(title + " Course");
        course.setDescription("Course for peer review ownership tests");
        course.setStatus(1);
        course.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(course);

        Assignment assignment = new Assignment();
        assignment.setCourseId(course.getId());
        assignment.setTitle(title);
        assignment.setDeadline(LocalDateTime.now().plusDays(3));
        assignment.setCreatedAt(LocalDateTime.now());
        assignmentMapper.insert(assignment);
        return assignment;
    }

    private void markSubmitted(Long taskId, Long reviewerId, Long submissionId, Integer score, String comment) {
        PeerReviewResult result = new PeerReviewResult();
        result.setTaskId(taskId);
        result.setReviewerId(reviewerId);
        result.setSubmissionId(submissionId);
        result.setScore(score);
        result.setComment(comment);
        result.setSubmittedAt(OffsetDateTime.now());
        peerReviewResultMapper.insert(result);
    }

    private void markDraft(Long taskId, Long reviewerId, Long submissionId, Integer score, String comment) {
        PeerReviewResult result = new PeerReviewResult();
        result.setTaskId(taskId);
        result.setReviewerId(reviewerId);
        result.setSubmissionId(submissionId);
        result.setScore(score);
        result.setComment(comment);
        peerReviewResultMapper.insert(result);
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

    private record PeerFixture(Long assignmentId, Long taskId, Long submissionId) {
    }
}
