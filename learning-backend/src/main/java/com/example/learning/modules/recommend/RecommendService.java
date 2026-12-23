package com.example.learning.modules.recommend;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.service.LearnService;
import com.example.learning.modules.recommend.model.CourseSummary;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.IntStream;
import java.util.stream.Collectors;

/**
 * Published-course discovery by heat, exact favorite tags, and newest creation time.
 * The personal group is a compatibility alias for latest, not a personalized algorithm.
 */
@Service
public class RecommendService {

    // Fixed SQL limit: the bound must not depend on an optional pagination interceptor.
    private static final String HOME_LIMIT = "LIMIT 8";
    // String.trim removes ASCII characters <= 32. PostgreSQL text cannot contain NUL.
    private static final String TAG_TRIM_CHARACTERS = IntStream.rangeClosed(1, 32)
        .mapToObj(value -> String.valueOf((char) value)).collect(Collectors.joining());

    private final CourseMapper courseMapper;
    private final LearnService learnService;

    public RecommendService(CourseMapper courseMapper, LearnService learnService) {
        this.courseMapper = courseMapper;
        this.learnService = learnService;
    }

    public Map<String, List<CourseSummary>> home(Long userId) {
        Map<String, List<CourseSummary>> result = new HashMap<>();
        Set<Long> favoriteIds = learnService.favoriteCourseIds(userId);
        result.put("hot", hotCourses(favoriteIds));
        Set<String> tags = userTags(favoriteIds);
        result.put("byTags", tags.isEmpty() ? List.of() : byTags(tags, favoriteIds));
        List<CourseSummary> latest = latest(favoriteIds);
        result.put("latest", latest);
        result.put("personal", latest);
        return result;
    }

    private List<CourseSummary> hotCourses(Set<Long> favoriteIds) {
        return courseMapper
            .selectList(published().orderByDesc(Course::getEnrollCount, Course::getViewCount, Course::getId).last(HOME_LIMIT))
            .stream()
            .map(course -> toSummary(course, favoriteIds.contains(course.getId())))
            .toList();
    }

    private Set<String> userTags(Set<Long> favoriteIds) {
        return favoriteIds.isEmpty() ? Set.of() : courseMapper.selectList(published().in(Course::getId, favoriteIds)).stream()
            .filter(course -> course != null && course.getTags() != null)
            .flatMap(course -> List.of(course.getTags().split(",")).stream())
            .map(String::trim)
            .filter(tag -> !tag.isBlank())
            .collect(Collectors.toSet());
    }

    private List<CourseSummary> byTags(Set<String> tags, Set<Long> favoriteIds) {
        // Compare individual trimmed CSV tokens, with bound values so % and _
        // remain literal and tags can never introduce SQL or bypass status.
        LambdaQueryWrapper<Course> wrapper = published().and(group -> {
            for (String tag : tags) {
                group.or().apply("EXISTS (SELECT 1 FROM unnest(string_to_array(COALESCE(tags, ''), ',')) "
                    + "AS course_tag(value) WHERE btrim(course_tag.value, {1}) = {0})", tag, TAG_TRIM_CHARACTERS);
            }
        }).orderByDesc(Course::getEnrollCount, Course::getViewCount, Course::getId);
        return courseMapper.selectList(wrapper.last(HOME_LIMIT)).stream()
            .map(course -> toSummary(course, favoriteIds.contains(course.getId())))
            .toList();
    }

    private LambdaQueryWrapper<Course> published() {
        return new LambdaQueryWrapper<Course>().eq(Course::getStatus, 1);
    }

    private List<CourseSummary> latest(Set<Long> favoriteIds) {
        return courseMapper.selectList(published().orderByDesc(Course::getCreatedAt, Course::getId).last(HOME_LIMIT))
            .stream()
            .map(course -> toSummary(course, favoriteIds.contains(course.getId())))
            .toList();
    }

    private CourseSummary toSummary(Course course, boolean favored) {
        if (course == null) {
            return null;
        }
        List<String> tagList = tagsToList(course.getTags());
        double baseScore = computeBaseScore(course, favored);
        return new CourseSummary(
            course.getId(),
            course.getTitle(),
            course.getDescription(),
            course.getCover(),
            course.getTags(),
            course.getEnrollCount(),
            course.getViewCount(),
            null,
            favored,
            baseScore,
            null,
            null,
            tagList
        );
    }

    private List<String> tagsToList(String tags) {
        if (tags == null || tags.isBlank()) {
            return List.of();
        }
        return Stream.of(tags.split(","))
            .map(String::trim)
            .filter(tag -> !tag.isBlank())
            .map(String::toLowerCase)
            .distinct()
            .toList();
    }

    /** Heat/favorite heuristic only; aiScore stays unavailable until actual AI reranking. */
    private double computeBaseScore(Course course, boolean favored) {
        int enroll = course.getEnrollCount() == null ? 0 : Math.max(course.getEnrollCount(), 0);
        int view = course.getViewCount() == null ? 0 : Math.max(course.getViewCount(), 0);
        double enrollScore = Math.log1p(enroll);
        double viewScore = Math.log1p(view) * 0.6;
        double favoriteBoost = favored ? 0.8 : 0.0;
        return Math.round((enrollScore + viewScore + favoriteBoost) * 100.0) / 100.0;
    }
}
