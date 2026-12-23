package com.example.learning.modules.learn.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.entity.Favorite;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.entity.VideoProgress;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.FavoriteMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.VideoProgressMapper;
import com.example.learning.modules.learn.model.VideoProgressView;
import com.example.learning.modules.learn.model.EnrollmentCourseView;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 学习模块服务：封装选课、进度、收藏等业务逻辑。
 */
@Service
public class LearnService {

    private final EnrollMapper enrollMapper;
    private final ProgressMapper progressMapper;
    private final FavoriteMapper favoriteMapper;
    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;
    private final ResourceMapper resourceMapper;
    private final VideoProgressMapper videoProgressMapper;

    public LearnService(EnrollMapper enrollMapper, ProgressMapper progressMapper, 
                        FavoriteMapper favoriteMapper, CourseMapper courseMapper, 
                        SectionMapper sectionMapper, ResourceMapper resourceMapper,
                        VideoProgressMapper videoProgressMapper) {
        this.enrollMapper = enrollMapper;
        this.progressMapper = progressMapper;
        this.favoriteMapper = favoriteMapper;
        this.courseMapper = courseMapper;
        this.sectionMapper = sectionMapper;
        this.resourceMapper = resourceMapper;
        this.videoProgressMapper = videoProgressMapper;
    }

    /**
     * 选课，幂等处理。
     */
    @Transactional
    public void enroll(Long userId, Long courseId) {
        Course course = courseMapper.selectById(courseId);
        if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
            throw new BizException(404, "课程不存在或未发布");
        }
        Enroll exist = enrollMapper.selectOne(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, userId)
            .eq(Enroll::getCourseId, courseId));
        if (exist != null) {
            return;
        }
        Enroll enroll = new Enroll();
        enroll.setUserId(userId);
        enroll.setCourseId(courseId);
        enroll.setCreatedAt(LocalDateTime.now());
        enrollMapper.insert(enroll);
    }

    @Transactional
    public void unenroll(Long userId, Long courseId) {
        enrollMapper.delete(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, userId)
            .eq(Enroll::getCourseId, courseId));
    }

    /**
     * 更新学习进度。
     */
    @Transactional
    public void updateProgress(Long userId, Long courseId, Long sectionId, int progress) {
        if (progress < 0 || progress > 100) {
            throw new BizException(400, "进度需在 0~100 之间");
        }
        assertEnrolledCourse(userId, courseId);
        Section section = sectionMapper.selectById(sectionId);
        if (section == null || !Objects.equals(section.getCourseId(), courseId)) {
            throw new BizException(400, "章节不属于该课程");
        }
        Progress record = progressMapper.selectOne(new LambdaQueryWrapper<Progress>()
            .eq(Progress::getUserId, userId)
            .eq(Progress::getCourseId, courseId)
            .eq(Progress::getSectionId, sectionId));
        if (record == null) {
            record = new Progress();
            record.setUserId(userId);
            record.setCourseId(courseId);
            record.setSectionId(sectionId);
            record.setProgress(progress);
            record.setLastLearnAt(LocalDateTime.now());
            progressMapper.insert(record);
        } else {
            record.setProgress(progress);
            record.setLastLearnAt(LocalDateTime.now());
            progressMapper.updateById(record);
        }
    }

    /**
     * 收藏课程。
     */
    @Transactional
    public void favorite(Long userId, Long courseId) {
        Course course = courseMapper.selectById(courseId);
        if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
            throw new BizException(404, "课程不存在或未发布");
        }
        Favorite exist = favoriteMapper.selectOne(new LambdaQueryWrapper<Favorite>()
            .eq(Favorite::getUserId, userId)
            .eq(Favorite::getCourseId, courseId));
        if (exist != null) {
            return;
        }
        Favorite favorite = new Favorite();
        favorite.setUserId(userId);
        favorite.setCourseId(courseId);
        favorite.setCreatedAt(LocalDateTime.now());
        favoriteMapper.insert(favorite);
    }

    /**
     * 取消收藏。
     */
    @Transactional
    public void unfavorite(Long userId, Long courseId) {
        favoriteMapper.delete(new LambdaQueryWrapper<Favorite>()
            .eq(Favorite::getUserId, userId)
            .eq(Favorite::getCourseId, courseId));
    }

    /**
     * 查询收藏的课程 ID 集合。
     */
    public Set<Long> favoriteCourseIds(Long userId) {
        return favoriteMapper.selectList(new LambdaQueryWrapper<Favorite>().eq(Favorite::getUserId, userId))
            .stream()
            .map(Favorite::getCourseId)
            .collect(Collectors.toSet());
    }

    /**
     * 查询指定课程下各章节的进度。
     */
    public Map<Long, Integer> progressByCourse(Long userId, Long courseId) {
        List<Progress> records = progressMapper.selectList(new LambdaQueryWrapper<Progress>()
            .eq(Progress::getUserId, userId)
            .eq(Progress::getCourseId, courseId));
        Map<Long, Integer> map = new HashMap<>();
        if (records == null) throw new BizException(503, "学习进度暂不可用");
        for (Progress record : records) {
            map.put(record.getSectionId(), record.getProgress());
        }
        return map;
    }

    /**
     * Returns the authenticated learner's progress for the course's current sections.
     * Missing rows are reported as 0 (the same convention used by enrollments); an
     * explicitly invalid or null persisted value remains null so callers can show
     * an unknown state rather than inventing completion.
     */
    public Map<Long, Integer> currentSectionProgress(Long userId, Long courseId) {
        assertEnrolledCourse(userId, courseId);
        List<Section> sections = sectionMapper.selectList(new LambdaQueryWrapper<Section>()
            .eq(Section::getCourseId, courseId));
        Map<Long, Integer> stored = progressByCourse(userId, courseId);
        Map<Long, Integer> result = new HashMap<>();
        for (Section section : sections) {
            Integer value = stored.get(section.getId());
            if (!stored.containsKey(section.getId())) {
                value = Integer.valueOf(0);
            }
            if (value != null && (value < 0 || value > 100)) {
                value = null;
            }
            result.put(section.getId(), value);
        }
        return result;
    }

    public boolean enrolled(Long userId, Long courseId) {
        Long count = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, userId)
            .eq(Enroll::getCourseId, courseId));
        return count != null && count > 0;
    }

    public List<EnrollmentCourseView> listEnrolledCourses(Long userId) {
        List<EnrollmentCourseView> result = new ArrayList<>();
        for (Course course : courseMapper.selectEnrolledCoursesByUserId(userId)) {
            EnrollmentCourseView view = new EnrollmentCourseView();
            BeanUtils.copyProperties(course, view);
            List<Section> sections = sectionMapper.selectList(new LambdaQueryWrapper<Section>()
                .eq(Section::getCourseId, course.getId()));
            Map<Long, Integer> personal = progressByCourse(userId, course.getId());
            double sum = 0;
            boolean known = !sections.isEmpty();
            for (Section section : sections) {
                Integer value = personal.getOrDefault(section.getId(), 0);
                if (value == null || value < 0 || value > 100) {
                    known = false;
                    break;
                }
                sum += value;
            }
            view.setProgress(known ? sum / sections.size() : null);
            result.add(view);
        }
        return result;
    }

    // ==================== 视频进度方法 ====================

    /**
     * 获取视频播放进度
     */
    public VideoProgressView getVideoProgress(Long userId, Long resourceId) {
        Resource resource = loadAccessibleResource(userId, resourceId, null);
        VideoProgress vp = videoProgressMapper.findByUserAndResource(userId, resourceId);
        if (vp != null) {
            return new VideoProgressView(
                vp.getCurrentTime() != null ? vp.getCurrentTime().doubleValue() : 0,
                vp.getDuration() != null ? vp.getDuration().doubleValue() : 0,
                vp.getCompleted() != null && vp.getCompleted()
            );
        } else {
            return new VideoProgressView(0, 0, false);
        }
    }

    /**
     * 更新视频播放进度
     */
    @Transactional
    public void updateVideoProgress(Long userId, Long resourceId, Long courseId,
                                     Double currentTime, Double duration, Boolean completed) {
        // P2-06: 严格校验视频播放边界，防止传 currentTime=0, completed=true 伪造完播
        if (currentTime == null || duration == null
            || Double.isNaN(currentTime) || Double.isInfinite(currentTime)
            || Double.isNaN(duration) || Double.isInfinite(duration)
            || currentTime < 0 || duration < 0) {
            throw new BizException(400, "视频播放进度参数不合法");
        }
        if (duration > 0 && currentTime > duration + 2.0) {
            throw new BizException(400, "当前播放时间不能超过视频总时长");
        }
        double clampedCurrent = duration > 0 ? Math.min(currentTime, duration) : currentTime;
        boolean qualifiesCompleted = Boolean.TRUE.equals(completed)
            && duration > 0
            && (clampedCurrent / duration) >= 0.9;

        Resource resource = loadAccessibleResource(userId, resourceId, courseId);
        Long resolvedCourseId = resource.getCourseId();
        VideoProgress vp = videoProgressMapper.findByUserAndResource(userId, resourceId);
        if (vp == null) {
            vp = new VideoProgress();
            vp.setUserId(userId);
            vp.setResourceId(resourceId);
            vp.setCourseId(resolvedCourseId);
            vp.setCurrentTime(BigDecimal.valueOf(clampedCurrent));
            vp.setDuration(BigDecimal.valueOf(duration));
            vp.setCompleted(qualifiesCompleted);
            vp.setUpdatedAt(LocalDateTime.now());
            videoProgressMapper.insert(vp);
        } else {
            vp.setCurrentTime(BigDecimal.valueOf(clampedCurrent));
            vp.setDuration(BigDecimal.valueOf(duration));
            vp.setCompleted(Boolean.TRUE.equals(vp.getCompleted()) || qualifiesCompleted);
            vp.setUpdatedAt(LocalDateTime.now());
            vp.setCourseId(resolvedCourseId);
            videoProgressMapper.updateById(vp);
        }
    }

    private Resource loadAccessibleResource(Long userId, Long resourceId, Long requestCourseId) {
        Resource resource = resourceMapper.selectById(resourceId);
        if (resource == null) {
            throw new BizException(404, "资源不存在");
        }
        if (requestCourseId != null && !Objects.equals(resource.getCourseId(), requestCourseId)) {
            throw new BizException(400, "资源不属于该课程");
        }
        assertEnrolledCourse(userId, resource.getCourseId());
        if (resource.getSectionId() != null) {
            Section section = sectionMapper.selectById(resource.getSectionId());
            if (section == null || !Objects.equals(section.getCourseId(), resource.getCourseId())) {
                throw new BizException(400, "资源章节关系异常");
            }
        }
        return resource;
    }

    private void assertEnrolledCourse(Long userId, Long courseId) {
        Course course = courseMapper.selectById(courseId);
        if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
            throw new BizException(404, "课程不存在或未发布");
        }
        Long count = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, userId)
            .eq(Enroll::getCourseId, courseId));
        if (count == null || count == 0) {
            throw new BizException(403, "请先加入课程后再学习");
        }
    }
}
