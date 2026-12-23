package com.example.learning.modules.stats;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.stats.model.CourseCount;
import com.example.learning.modules.stats.model.CourseOverviewView;
import com.example.learning.modules.stats.model.CourseStatsView;
import com.example.learning.modules.stats.model.TeacherSectionStatView;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 课程统计子服务：负责单门课程与全部课程维度的报名/完成情况统计，以及教师端章节完成率分析。
 */
@Slf4j
@Service
public class CourseStatsSubService {

    private final EnrollMapper enrollMapper;
    private final ProgressMapper progressMapper;
    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;

    public CourseStatsSubService(EnrollMapper enrollMapper,
                                ProgressMapper progressMapper,
                                CourseMapper courseMapper,
                                SectionMapper sectionMapper) {
        this.enrollMapper = enrollMapper;
        this.progressMapper = progressMapper;
        this.courseMapper = courseMapper;
        this.sectionMapper = sectionMapper;
    }

    /**
     * 查询单门课程的报名与完成情况。
     *
     * @param courseId 课程 ID
     * @return 包含 enrollCount 和 finishRate 的 Map
     */
    public CourseStatsView courseStats(Long courseId) {
        long enrollCount = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>().eq(Enroll::getCourseId, courseId));
        long finishCount = progressMapper.selectCount(new LambdaQueryWrapper<Progress>()
            .eq(Progress::getCourseId, courseId)
            .eq(Progress::getProgress, 100));
        return new CourseStatsView(
            enrollCount,
            enrollCount == 0 ? 0 : (double) finishCount / enrollCount
        );
    }

    public CourseStatsView courseStats(Long courseId, Long operatorId, boolean isAdmin) {
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new com.example.learning.common.exception.BizException(404, "课程不存在");
        }
        boolean published = Integer.valueOf(1).equals(course.getStatus());
        if (!published && !isAdmin && !Objects.equals(course.getTeacherId(), operatorId)) {
            throw new com.example.learning.common.exception.BizException(403, "无权查看未发布课程统计");
        }
        return courseStats(courseId);
    }

    /**
     * 查询所有课程的报名及完成情况列表。
     *
     * @return 每门课程的 courseId、title、enrollCount、finishRate
     */
    public List<CourseOverviewView> coursesOverview() {
        return coursesOverview(null, false, true);
    }

    public List<CourseOverviewView> coursesOverview(Long operatorId, boolean isTeacher, boolean isAdmin) {
        LambdaQueryWrapper<Course> query = new LambdaQueryWrapper<>();
        if (!isAdmin) {
            if (isTeacher && operatorId != null) {
                query.and(w -> w.eq(Course::getStatus, 1).or().eq(Course::getTeacherId, operatorId));
            } else {
                query.eq(Course::getStatus, 1);
            }
        }
        List<Course> courses = courseMapper.selectList(query);
        if (courses == null || courses.isEmpty()) {
            return List.of();
        }

        Set<Long> courseIds = courses.stream()
            .map(Course::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Map<Long, Long> enrollCounts = courseIds.isEmpty()
            ? Map.of()
            : enrollMapper.countByCourseIds(courseIds).stream()
                .filter(row -> row.getCourseId() != null)
                .collect(Collectors.toMap(
                    CourseCount::getCourseId,
                    row -> row.getCount() == null ? 0L : row.getCount(),
                    Long::sum
                ));

        Map<Long, Long> finishCounts = courseIds.isEmpty()
            ? Map.of()
            : progressMapper.countFinishedByCourseIds(courseIds).stream()
                .filter(row -> row.getCourseId() != null)
                .collect(Collectors.toMap(
                    CourseCount::getCourseId,
                    row -> row.getCount() == null ? 0L : row.getCount(),
                    Long::sum
                ));

        List<CourseOverviewView> result = new ArrayList<>();
        for (Course course : courses) {
            Long courseId = course.getId();
            long enrollCount = courseId == null ? 0L : enrollCounts.getOrDefault(courseId, 0L);
            long finishCount = courseId == null ? 0L : finishCounts.getOrDefault(courseId, 0L);
            result.add(new CourseOverviewView(
                course.getId(),
                course.getTitle(),
                enrollCount,
                enrollCount == 0 ? 0 : (double) finishCount / enrollCount
            ));
        }
        return result;
    }

    /**
     * 教师端章节完成率统计：返回各章节的完成率与难度评估。
     *
     * @param teacherId 教师 ID
     * @param classId   班级 ID（可选）
     * @param period    统计周期（保留参数，暂未使用）
     * @return 各章节统计信息列表
     */
    public List<TeacherSectionStatView> teacherSectionStats(Long teacherId, Long classId, String period) {
        if (teacherId == null) {
            return List.of();
        }

        List<Course> courses = courseMapper.selectList(new LambdaQueryWrapper<Course>()
            .eq(Course::getTeacherId, teacherId));
        if (courses.isEmpty()) {
            return List.of();
        }

        Set<Long> courseIds = courses.stream()
            .map(Course::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        List<Section> sections = sectionMapper.selectList(new LambdaQueryWrapper<Section>()
            .in(Section::getCourseId, courseIds)
            .orderByAsc(Section::getSort));

        if (sections.isEmpty()) {
            return List.of();
        }

        // 获取各章节的学习进度
        List<Progress> allProgress = progressMapper.selectList(new LambdaQueryWrapper<Progress>()
            .in(Progress::getCourseId, courseIds)
            .isNotNull(Progress::getSectionId));

        Map<Long, List<Progress>> progressBySection = allProgress.stream()
            .collect(Collectors.groupingBy(Progress::getSectionId));

        List<TeacherSectionStatView> result = new ArrayList<>();
        for (Section section : sections) {
            List<Progress> sectionProgress = progressBySection.getOrDefault(section.getId(), List.of());

            int totalStudents = sectionProgress.size();
            int completedStudents = (int) sectionProgress.stream()
                .filter(p -> p.getProgress() != null && p.getProgress() >= 80)
                .count();

            double completionRate = totalStudents > 0
                ? Math.round((completedStudents * 100.0 / totalStudents) * 10) / 10.0
                : 0;

            // 根据完成率估算难度
            int difficulty = completionRate >= 80 ? 1
                : completionRate >= 60 ? 2
                : completionRate >= 40 ? 3
                : completionRate >= 20 ? 4 : 5;

            result.add(new TeacherSectionStatView(
                section.getId(),
                section.getTitle(),
                section.getCourseId(),
                completionRate,
                difficulty,
                totalStudents,
                completedStudents
            ));
        }

        return result;
    }
}
