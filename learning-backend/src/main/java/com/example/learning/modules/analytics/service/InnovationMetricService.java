package com.example.learning.modules.analytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.analytics.entity.InnovationMetricEvent;
import com.example.learning.modules.analytics.mapper.InnovationMetricEventMapper;
import com.example.learning.modules.analytics.model.TeacherInnovationEvaluationView;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.KnowledgeMasteryMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class InnovationMetricService {

    private final InnovationMetricEventMapper innovationMetricEventMapper;
    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;
    private final EnrollMapper enrollMapper;
    private final ProgressMapper progressMapper;
    private final StudySessionMapper studySessionMapper;
    private final SubmissionMapper submissionMapper;
    private final KnowledgeMasteryMapper knowledgeMasteryMapper;

    public void recordCourseEvent(Long userId, Long courseId, String featureKey, String eventType) {
        if (courseId == null) {
            return;
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null || course.getTeacherId() == null) {
            return;
        }
        recordEvent(course.getTeacherId(), userId, courseId, featureKey, eventType);
    }

    public void recordSectionEvent(Long userId, Long sectionId, String featureKey, String eventType) {
        if (sectionId == null) {
            return;
        }
        Section section = sectionMapper.selectById(sectionId);
        if (section == null || section.getCourseId() == null) {
            return;
        }
        recordCourseEvent(userId, section.getCourseId(), featureKey, eventType);
    }

    public void recordTeacherEvent(Long teacherId, String featureKey, String eventType) {
        recordEvent(teacherId, null, null, featureKey, eventType);
    }

    public TeacherInnovationEvaluationView evaluation(Long teacherId, LocalDate start, LocalDate end) {
        if (teacherId == null) {
            return TeacherInnovationEvaluationView.empty();
        }
        LocalDateTime from = (start == null ? LocalDate.now().minusDays(6) : start).atStartOfDay();
        LocalDateTime to = ((end == null ? LocalDate.now() : end).plusDays(1)).atStartOfDay();

        List<Course> teacherCourses = courseMapper.selectList(new LambdaQueryWrapper<Course>()
            .eq(Course::getTeacherId, teacherId));
        if (teacherCourses.isEmpty()) {
            return TeacherInnovationEvaluationView.empty();
        }
        Map<Long, Course> courseMap = new LinkedHashMap<>();
        LinkedHashSet<Long> courseIds = new LinkedHashSet<>();
        for (Course course : teacherCourses) {
            if (course == null || course.getId() == null) {
                continue;
            }
            courseMap.put(course.getId(), course);
            courseIds.add(course.getId());
        }
        if (courseIds.isEmpty()) {
            return TeacherInnovationEvaluationView.empty();
        }

        LinkedHashSet<Long> enrolledStudentIds = new LinkedHashSet<>();
        List<Enroll> enrollments = enrollMapper.selectList(new LambdaQueryWrapper<Enroll>()
            .in(Enroll::getCourseId, courseIds));
        for (Enroll enroll : enrollments) {
            if (enroll != null && enroll.getUserId() != null) {
                enrolledStudentIds.add(enroll.getUserId());
            }
        }

        List<Long> activeUserIds = innovationMetricEventMapper.listDistinctUserIds(teacherId, from, to);
        LinkedHashSet<Long> baselineUserIds = new LinkedHashSet<>(enrolledStudentIds);
        baselineUserIds.removeAll(activeUserIds);

        long totalEvents = defaultLong(innovationMetricEventMapper.countEvents(teacherId, from, to));
        int activeUsers = activeUserIds.size();
        int totalStudents = enrolledStudentIds.size();
        int participatingCourses = (int) defaultLong(innovationMetricEventMapper.countDistinctCourses(teacherId, from, to));
        double adoptionRate = totalStudents > 0 ? round(activeUsers * 100d / totalStudents) : 0d;
        double averageMastery = averageMastery(activeUserIds, courseIds);

        TeacherInnovationEvaluationView.CohortComparison cohortComparison = buildCohortComparison(
            activeUserIds,
            new ArrayList<>(baselineUserIds),
            courseIds
        );

        List<TeacherInnovationEvaluationView.FeatureStat> features = buildFeatureStats(teacherId, from, to, courseIds);
        List<TeacherInnovationEvaluationView.CourseImpact> courses = buildCourseStats(teacherId, from, to, courseMap);

        return new TeacherInnovationEvaluationView(
            new TeacherInnovationEvaluationView.Summary(
                totalEvents,
                activeUsers,
                totalStudents,
                participatingCourses,
                adoptionRate,
                averageMastery
            ),
            cohortComparison,
            features,
            courses
        );
    }

    private void recordEvent(Long teacherId, Long userId, Long courseId, String featureKey, String eventType) {
        if (teacherId == null || featureKey == null || eventType == null) {
            return;
        }
        InnovationMetricEvent event = new InnovationMetricEvent();
        event.setTeacherId(teacherId);
        event.setUserId(userId);
        event.setCourseId(courseId);
        event.setFeatureKey(featureKey);
        event.setEventType(eventType);
        event.setCreatedAt(LocalDateTime.now());
        try {
            innovationMetricEventMapper.insert(event);
        } catch (Exception ex) {
            log.warn("[INNOVATION][METRIC] failed to record | teacher={} course={} feature={} type={}",
                teacherId, courseId, featureKey, eventType, ex);
        }
    }

    private TeacherInnovationEvaluationView.CohortComparison buildCohortComparison(Collection<Long> activeUserIds,
                                                                                   Collection<Long> baselineUserIds,
                                                                                   Collection<Long> courseIds) {
        double activeCompletion = averageCompletion(activeUserIds, courseIds);
        double baselineCompletion = averageCompletion(baselineUserIds, courseIds);
        double activeStudyHours = averageStudyHours(activeUserIds, courseIds);
        double baselineStudyHours = averageStudyHours(baselineUserIds, courseIds);
        double activeScore = averageScore(activeUserIds, courseIds);
        double baselineScore = averageScore(baselineUserIds, courseIds);
        double activeMastery = averageMastery(activeUserIds, courseIds);
        double baselineMastery = averageMastery(baselineUserIds, courseIds);

        return new TeacherInnovationEvaluationView.CohortComparison(
            activeUserIds == null ? 0 : activeUserIds.size(),
            baselineUserIds == null ? 0 : baselineUserIds.size(),
            activeCompletion,
            baselineCompletion,
            round(activeCompletion - baselineCompletion),
            activeStudyHours,
            baselineStudyHours,
            round(activeStudyHours - baselineStudyHours),
            activeScore,
            baselineScore,
            round(activeScore - baselineScore),
            activeMastery,
            baselineMastery,
            round(activeMastery - baselineMastery)
        );
    }

    private List<TeacherInnovationEvaluationView.FeatureStat> buildFeatureStats(Long teacherId,
                                                                                LocalDateTime from,
                                                                                LocalDateTime to,
                                                                                Collection<Long> courseIds) {
        List<TeacherInnovationEvaluationView.FeatureStat> stats = new ArrayList<>();
        for (InnovationMetricEventMapper.FeatureUsageRow row : innovationMetricEventMapper.summarizeByFeature(teacherId, from, to)) {
            List<Long> userIds = innovationMetricEventMapper.listDistinctUserIdsByFeature(teacherId, row.featureKey(), from, to);
            stats.add(new TeacherInnovationEvaluationView.FeatureStat(
                row.featureKey(),
                row.eventType(),
                defaultLong(row.eventCount()),
                userIds.size(),
                (int) defaultLong(row.courseCount()),
                averageCompletion(userIds, courseIds),
                averageStudyHours(userIds, courseIds),
                averageScore(userIds, courseIds),
                averageMastery(userIds, courseIds)
            ));
        }
        return stats;
    }

    private List<TeacherInnovationEvaluationView.CourseImpact> buildCourseStats(Long teacherId,
                                                                                LocalDateTime from,
                                                                                LocalDateTime to,
                                                                                Map<Long, Course> courseMap) {
        List<TeacherInnovationEvaluationView.CourseImpact> stats = new ArrayList<>();
        for (InnovationMetricEventMapper.CourseUsageRow row : innovationMetricEventMapper.summarizeByCourse(teacherId, from, to, 6)) {
            if (row.courseId() == null) {
                continue;
            }
            List<Long> userIds = innovationMetricEventMapper.listDistinctUserIdsByCourse(teacherId, row.courseId(), from, to);
            Course course = courseMap.get(row.courseId());
            stats.add(new TeacherInnovationEvaluationView.CourseImpact(
                row.courseId(),
                course == null ? "课程 " + row.courseId() : course.getTitle(),
                defaultLong(row.eventCount()),
                userIds.size(),
                round(defaultDouble(progressMapper.averageCompletionRateForUsers(userIds, row.courseId()))),
                round(defaultDouble(studySessionMapper.averageHoursForUsers(userIds, row.courseId()))),
                round(defaultDouble(submissionMapper.averageScoreForUsers(userIds, row.courseId(), null))),
                round(defaultDouble(knowledgeMasteryMapper.averageMasteryScoreForUsers(userIds, row.courseId())))
            ));
        }
        return stats;
    }

    private double averageCompletion(Collection<Long> userIds, Collection<Long> courseIds) {
        if (isEmpty(userIds) || isEmpty(courseIds)) {
            return 0d;
        }
        return round(defaultDouble(progressMapper.averageCompletionRateForUsersByCourses(userIds, courseIds)));
    }

    private double averageStudyHours(Collection<Long> userIds, Collection<Long> courseIds) {
        if (isEmpty(userIds) || isEmpty(courseIds)) {
            return 0d;
        }
        return round(defaultDouble(studySessionMapper.averageHoursForUsersByCourses(userIds, courseIds)));
    }

    private double averageScore(Collection<Long> userIds, Collection<Long> courseIds) {
        if (isEmpty(userIds) || isEmpty(courseIds)) {
            return 0d;
        }
        return round(defaultDouble(submissionMapper.averageScoreForUsersByCourses(userIds, courseIds)));
    }

    private double averageMastery(Collection<Long> userIds, Collection<Long> courseIds) {
        if (isEmpty(userIds) || isEmpty(courseIds)) {
            return 0d;
        }
        return round(defaultDouble(knowledgeMasteryMapper.averageMasteryScoreForUsersByCourses(userIds, courseIds)));
    }

    private boolean isEmpty(Collection<Long> values) {
        return values == null || values.isEmpty();
    }

    private long defaultLong(Long value) {
        return value == null ? 0L : value;
    }

    private double defaultDouble(Double value) {
        return value == null ? 0d : value;
    }

    private double round(double value) {
        return Math.round(value * 10d) / 10d;
    }
}
