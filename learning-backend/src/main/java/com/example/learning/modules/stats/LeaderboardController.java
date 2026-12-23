package com.example.learning.modules.stats;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.stats.model.HeatmapView;
import com.example.learning.modules.stats.model.KnowledgeRadarView;
import com.example.learning.modules.stats.model.LeaderboardResponseView;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * 排行榜接口。
 */
@RestController
@PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
@RequestMapping("/api")
public class LeaderboardController {

    private final LeaderboardService leaderboardService;

    @Autowired(required = false)
    private ClassroomMapper classroomMapper;

    @Autowired(required = false)
    private ClassMemberMapper classMemberMapper;

    @Autowired(required = false)
    private CourseMapper courseMapper;

    @Autowired(required = false)
    private EnrollMapper enrollMapper;

    public LeaderboardController(LeaderboardService leaderboardService) {
        this.leaderboardService = leaderboardService;
    }

    /**
     * 全局排行榜。
     */
    @GetMapping("/leaderboard/global")
    public ApiResponse<LeaderboardResponseView> globalLeaderboard(
            @RequestParam(defaultValue = "weekly") String period,
            @RequestParam(defaultValue = "duration") String metric,
            Authentication authentication) {
        return ApiResponse.ok(leaderboardService.getGlobalLeaderboard(period, metric, SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 班级排行榜。
     */
    @GetMapping("/leaderboard/class/{classId}")
    public ApiResponse<LeaderboardResponseView> classLeaderboard(
            @PathVariable Long classId,
            @RequestParam(defaultValue = "weekly") String period,
            @RequestParam(defaultValue = "duration") String metric,
            Authentication authentication) {
        assertCanAccessClass(classId, authentication);
        return ApiResponse.ok(leaderboardService.getClassLeaderboard(classId, period, metric, SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 课程排行榜。
     */
    @GetMapping("/leaderboard/course/{courseId}")
    public ApiResponse<LeaderboardResponseView> courseLeaderboard(
            @PathVariable Long courseId,
            @RequestParam(defaultValue = "weekly") String period,
            @RequestParam(defaultValue = "duration") String metric,
            Authentication authentication) {
        assertCanAccessCourse(courseId, authentication);
        return ApiResponse.ok(leaderboardService.getCourseLeaderboard(courseId, period, metric, SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 学习热力图。
     */
    @GetMapping("/stats/heatmap")
    public ApiResponse<HeatmapView> heatmap(
            @RequestParam(required = false) Integer year,
            Authentication authentication) {
        int resolvedYear = year != null ? year : java.time.LocalDate.now().getYear();
        return ApiResponse.ok(leaderboardService.getHeatmapData(SecurityUtils.currentUserId(authentication), resolvedYear));
    }

    /**
     * 知识点雷达图。
     */
    @GetMapping("/stats/knowledge-radar")
    public ApiResponse<KnowledgeRadarView> knowledgeRadar(
            @RequestParam(required = false) Long courseId,
            Authentication authentication) {
        if (courseId != null) {
            assertCanAccessCourse(courseId, authentication);
        }
        return ApiResponse.ok(leaderboardService.getKnowledgeRadar(SecurityUtils.currentUserId(authentication), courseId));
    }

    private void assertCanAccessClass(Long classId, Authentication authentication) {
        if (authentication == null || SecurityUtils.isAdmin(authentication)) {
            return;
        }
        if (classroomMapper == null || classMemberMapper == null) {
            return;
        }
        Classroom classroom = classroomMapper.selectById(classId);
        if (classroom == null) {
            throw new BizException(404, "班级不存在");
        }
        Long userId = SecurityUtils.currentUserId(authentication);
        if (Objects.equals(classroom.getTeacherId(), userId)) {
            return;
        }
        Long membership = classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
            .eq(ClassMember::getClassId, classId)
            .eq(ClassMember::getUserId, userId));
        if (membership == null || membership == 0) {
            throw new BizException(403, "仅班级成员或授课教师可查看班级排行榜");
        }
    }

    private void assertCanAccessCourse(Long courseId, Authentication authentication) {
        if (authentication == null || SecurityUtils.isAdmin(authentication)) {
            return;
        }
        if (courseMapper == null || enrollMapper == null) {
            return;
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        Long userId = SecurityUtils.currentUserId(authentication);
        if (Objects.equals(course.getTeacherId(), userId)) {
            return;
        }
        if (!Objects.equals(course.getStatus(), 1)) {
            throw new BizException(403, "课程未发布或已下架，无权查看该课程数据");
        }
        Long enrolled = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, userId)
            .eq(Enroll::getCourseId, courseId));
        if (enrolled == null || enrolled == 0) {
            throw new BizException(403, "仅选课学生或授课教师可查看该课程榜单与统计");
        }
    }
}
