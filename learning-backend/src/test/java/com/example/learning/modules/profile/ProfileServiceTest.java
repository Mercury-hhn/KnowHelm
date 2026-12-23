package com.example.learning.modules.profile;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.profile.entity.TeacherProfile;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.service.ProfileService;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional
class ProfileServiceTest extends AbstractIntegrationTest {

    @Autowired
    private ProfileService profileService;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private StudySessionMapper studySessionMapper;
    @Autowired
    private ProgressMapper progressMapper;
    @Autowired
    private CourseMapper courseMapper;
    @Autowired
    private ClassroomMapper classroomMapper;
    @Autowired
    private ClassMemberMapper classMemberMapper;
    @Autowired
    private AssignmentMapper assignmentMapper;
    @Autowired
    private SubmissionMapper submissionMapper;
    @Autowired
    private AssignmentAuditMapper assignmentAuditMapper;
    @Autowired
    private ClassActivityLogMapper classActivityLogMapper;

    @Test
    void refreshUserProfileSnapshotAggregatesSessionsAndProgress() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        User user = createUser("STUDENT");
        Long userId = user.getId();
        Long teacherId = createUser("TEACHER").getId();
        Course courseOne = createCourse(teacherId, "Profile Snapshot Course A", now.minusDays(10));
        Course courseTwo = createCourse(teacherId, "Profile Snapshot Course B", now.minusDays(8));

        profileService.getOrCreateUserProfile(userId);

        StudySession sessionToday = new StudySession();
        sessionToday.setUserId(userId);
        sessionToday.setCourseId(courseOne.getId());
        sessionToday.setSource("assistant");
        sessionToday.setStatus(StudySessionStatus.COMPLETED);
        sessionToday.setStartAt(now.minusHours(2));
        sessionToday.setEndAt(now.minusHours(1));
        sessionToday.setDurationSeconds(3600);
        studySessionMapper.insert(sessionToday);

        StudySession sessionTwoDaysAgo = new StudySession();
        sessionTwoDaysAgo.setUserId(userId);
        sessionTwoDaysAgo.setCourseId(courseOne.getId());
        sessionTwoDaysAgo.setSource("course");
        sessionTwoDaysAgo.setStatus(StudySessionStatus.COMPLETED);
        sessionTwoDaysAgo.setStartAt(now.minusDays(2).withHour(9));
        sessionTwoDaysAgo.setEndAt(now.minusDays(2).withHour(10).withMinute(30));
        sessionTwoDaysAgo.setDurationSeconds(5400);
        studySessionMapper.insert(sessionTwoDaysAgo);

        StudySession sessionTenDaysAgo = new StudySession();
        sessionTenDaysAgo.setUserId(userId);
        sessionTenDaysAgo.setCourseId(courseTwo.getId());
        sessionTenDaysAgo.setSource("course");
        sessionTenDaysAgo.setStatus(StudySessionStatus.COMPLETED);
        sessionTenDaysAgo.setStartAt(now.minusDays(10).withHour(8));
        sessionTenDaysAgo.setEndAt(now.minusDays(10).withHour(8).withMinute(30));
        sessionTenDaysAgo.setDurationSeconds(1800);
        studySessionMapper.insert(sessionTenDaysAgo);

        Progress recentProgress = new Progress();
        recentProgress.setUserId(userId);
        recentProgress.setCourseId(courseOne.getId());
        recentProgress.setProgress(100);
        recentProgress.setLastLearnAt(now.minusDays(1));
        progressMapper.insert(recentProgress);

        Progress olderProgress = new Progress();
        olderProgress.setUserId(userId);
        olderProgress.setCourseId(courseTwo.getId());
        olderProgress.setProgress(40);
        olderProgress.setLastLearnAt(now.minusDays(8));
        progressMapper.insert(olderProgress);

        profileService.refreshUserProfileSnapshot(userId);

        UserProfile refreshed = profileService.getOrCreateUserProfile(userId);
        assertThat(refreshed.getTotalStudySeconds()).isEqualTo(10_800L);
        assertThat(refreshed.getWeeklyStudySeconds()).isEqualTo(9_000L);
        assertThat(refreshed.getMonthlyStudySeconds()).isEqualTo(10_800L);
        assertThat(refreshed.getActiveDays7d()).isGreaterThanOrEqualTo(2);
        assertThat(refreshed.getActiveDays30d()).isGreaterThanOrEqualTo(4);
        assertThat(refreshed.getCompletedCourses()).isEqualTo(1);
        assertThat(refreshed.getCompletionRate()).isEqualTo(70.0);
        assertThat(refreshed.getConsistencyScore()).isGreaterThan(0.0);
        assertThat(refreshed.getStreakDays()).isGreaterThanOrEqualTo(0);
        assertThat(refreshed.getAiSessionCount()).isEqualTo(1);
        assertThat(refreshed.getLastActiveAt()).isEqualTo(sessionToday.getEndAt());
    }

    @Test
    void refreshUserProfileDoesNotInventStudySecondsFromProgressOnly() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        User user = createUser("STUDENT");
        Course course = createCourse(createUser("TEACHER").getId(), "Progress Only Profile Course", now.minusDays(1));

        Progress progress = new Progress();
        progress.setUserId(user.getId());
        progress.setCourseId(course.getId());
        progress.setProgress(50);
        progress.setLastLearnAt(now.minusDays(1));
        progressMapper.insert(progress);

        profileService.refreshUserProfileSnapshot(user.getId());

        UserProfile refreshed = profileService.getOrCreateUserProfile(user.getId());
        assertThat(refreshed.getWeeklyStudySeconds()).isZero();
        assertThat(refreshed.getMonthlyStudySeconds()).isZero();
        assertThat(refreshed.getActiveDays7d()).isEqualTo(1);
        assertThat(refreshed.getActiveDays30d()).isEqualTo(1);
    }

    @Test
    void refreshTeacherProfileSnapshotAggregatesClassMetrics() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        User teacher = createUser("TEACHER");
        Long teacherId = teacher.getId();
        User studentA = createUser("STUDENT");
        User studentB = createUser("STUDENT");
        User studentC = createUser("STUDENT");

        profileService.getOrCreateTeacherProfile(teacherId);

        Course course = new Course();
        course.setTitle("Metrics Course");
        course.setDescription("For profile aggregation test");
        course.setTeacherId(teacherId);
        course.setStatus(1);
        course.setCreatedAt(now.minusDays(5));
        courseMapper.insert(course);

        Classroom classOne = new Classroom();
        classOne.setName("Class Alpha");
        classOne.setCode("CLS-" + randomSuffix());
        classOne.setTeacherId(teacherId);
        classOne.setCreatedAt(now.minusDays(20));
        classroomMapper.insert(classOne);

        Classroom classTwo = new Classroom();
        classTwo.setName("Class Beta");
        classTwo.setCode("CLS-" + randomSuffix());
        classTwo.setTeacherId(teacherId);
        classTwo.setCreatedAt(now.minusDays(15));
        classroomMapper.insert(classTwo);

        classMemberMapper.insert(buildStudentMember(classOne.getId(), studentA.getId(), now.minusDays(10)));
        classMemberMapper.insert(buildStudentMember(classOne.getId(), studentB.getId(), now.minusDays(9)));
        classMemberMapper.insert(buildStudentMember(classTwo.getId(), studentC.getId(), now.minusDays(8)));

        ClassActivityLog logOne = new ClassActivityLog();
        logOne.setClassId(classOne.getId());
        logOne.setCourseId(course.getId());
        logOne.setUserId(teacherId);
        logOne.setActivityType("NOTICE");
        logOne.setTitle("Weekly Reminder");
        logOne.setOccurredAt(now.minusDays(3));
        logOne.setCreatedAt(now.minusDays(3));
        classActivityLogMapper.insert(logOne);

        ClassActivityLog logTwo = new ClassActivityLog();
        logTwo.setClassId(classTwo.getId());
        logTwo.setCourseId(course.getId());
        logTwo.setUserId(teacherId);
        logTwo.setActivityType("ASSIGNMENT");
        logTwo.setTitle("Practice Assignment");
        logTwo.setOccurredAt(now.minusMinutes(10));
        logTwo.setCreatedAt(now.minusMinutes(10));
        classActivityLogMapper.insert(logTwo);

        Assignment assignment = new Assignment();
        assignment.setCourseId(course.getId());
        assignment.setClassId(classOne.getId());
        assignment.setTitle("Essay Draft");
        assignment.setDescription("Write an outline");
        assignment.setDeadline(now.plusDays(2));
        assignment.setCreatedAt(now.minusDays(1));
        assignmentMapper.insert(assignment);

        Submission submissionA = new Submission();
        submissionA.setAssignmentId(assignment.getId());
        submissionA.setUserId(studentA.getId());
        submissionA.setCreatedAt(now.minusHours(6));
        submissionA.setGradedAt(now.minusHours(4));
        submissionA.setScore(90);
        submissionMapper.insert(submissionA);

        Submission submissionB = new Submission();
        submissionB.setAssignmentId(assignment.getId());
        submissionB.setUserId(studentB.getId());
        submissionB.setCreatedAt(now.minusHours(2));
        submissionB.setGradedAt(now.minusHours(1));
        submissionB.setScore(85);
        submissionMapper.insert(submissionB);

        AssignmentAudit audit = new AssignmentAudit();
        audit.setAssignmentId(assignment.getId());
        audit.setSubmissionId(submissionA.getId());
        audit.setOperatorId(teacherId);
        audit.setAction("GRADE_AI");
        audit.setSource("AI");
        audit.setAiUsed(true);
        audit.setCreatedAt(now.minusMinutes(40));
        assignmentAuditMapper.insert(audit);

        profileService.refreshTeacherProfileSnapshot(teacherId);

        TeacherProfile profile = profileService.getOrCreateTeacherProfile(teacherId);
        assertThat(profile.getTotalClasses()).isEqualTo(2);
        assertThat(profile.getTotalLearners()).isEqualTo(3);
        assertThat(profile.getAvgGradingDelayHours()).isEqualTo(1.5);
        assertThat(profile.getResponseMedianMinutes()).isEqualTo(90.0);
        assertThat(profile.getActiveClassrooms30d()).isEqualTo(2);
        assertThat(profile.getAiReviewSessions()).isEqualTo(1);
        assertThat(profile.getLastActiveAt()).isEqualTo(logTwo.getOccurredAt());
    }

    private User createUser(String role) {
        User user = new User();
        user.setEmail(role.toLowerCase() + "+" + randomSuffix() + "@example.com");
        user.setUsername(role.toLowerCase() + "_" + randomSuffix());
        user.setRole(role);
        user.setCreatedAt(LocalDateTime.now().withNano(0));
        userMapper.insert(user);
        return user;
    }

    private Course createCourse(Long teacherId, String title, LocalDateTime createdAt) {
        Course course = new Course();
        course.setTeacherId(teacherId);
        course.setTitle(title);
        course.setDescription("Generated for profile tests");
        course.setStatus(1);
        course.setCreatedAt(createdAt);
        courseMapper.insert(course);
        return course;
    }

    private ClassMember buildStudentMember(Long classId, Long userId, LocalDateTime joinedAt) {
        ClassMember member = new ClassMember();
        member.setClassId(classId);
        member.setUserId(userId);
        member.setRole("STUDENT");
        member.setJoinedAt(joinedAt);
        return member;
    }

    private String randomSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
