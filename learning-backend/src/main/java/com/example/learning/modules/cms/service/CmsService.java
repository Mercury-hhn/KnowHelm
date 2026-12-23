package com.example.learning.modules.cms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.cms.entity.Comment;
import com.example.learning.modules.cms.entity.CommentLike;
import com.example.learning.modules.cms.entity.CourseRating;
import com.example.learning.modules.cms.entity.Notice;
import com.example.learning.modules.cms.mapper.CommentMapper;
import com.example.learning.modules.cms.mapper.CommentLikeMapper;
import com.example.learning.modules.cms.mapper.CourseRatingMapper;
import com.example.learning.modules.cms.mapper.NoticeMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.notification.NotificationMessage;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static java.util.Objects.requireNonNullElse;

/**
 * CMS 服务：处理留言、评分和公告相关逻辑。
 */
@Service
public class CmsService {

    private final CommentMapper commentMapper;
    private final CommentLikeMapper commentLikeMapper;
    private final CourseRatingMapper ratingMapper;
    private final NoticeMapper noticeMapper;
    private final CourseMapper courseMapper;
    private final UserService userService;
    private final NotificationService notificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.learning.modules.learn.mapper.EnrollMapper enrollMapper;

    public CmsService(CommentMapper commentMapper,
                      CommentLikeMapper commentLikeMapper,
                      CourseRatingMapper ratingMapper,
                      NoticeMapper noticeMapper,
                      CourseMapper courseMapper,
                      UserService userService,
                      NotificationService notificationService) {
        this.commentMapper = commentMapper;
        this.commentLikeMapper = commentLikeMapper;
        this.ratingMapper = ratingMapper;
        this.noticeMapper = noticeMapper;
        this.courseMapper = courseMapper;
        this.userService = userService;
        this.notificationService = notificationService;
    }

    /**
     * 获取课程留言列表。
     */
    public CommentPage listComments(Long courseId, Long viewerId, int page, int size, String keyword) {
        assertCourseVisible(courseId, viewerId);
        int pageNo = Math.max(page, 1);
        int pageSize = Math.min(100, Math.max(size, 1));
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<Comment>()
            .eq(Comment::getCourseId, courseId)
            .orderByDesc(Comment::getCreatedAt)
            .orderByDesc(Comment::getId);
        if (keyword != null && !keyword.isBlank()) {
            String pattern = "%" + keyword.trim().replace("!", "!!").replace("%", "!%")
                .replace("_", "!_") + "%";
            wrapper.apply("content ILIKE {0} ESCAPE '!'", pattern);
        }
        Page<Comment> result = commentMapper.selectPage(Page.of(pageNo, pageSize), wrapper);
        return new CommentPage(buildCommentViews(result.getRecords(), viewerId), result.getTotal(), pageNo, pageSize, requireNonNullElse(keyword, ""));
    }

    /**
     * 新增留言。
     */
    @Transactional
    public CommentView addComment(Long courseId, Long userId, String content) {
        if (userId == null) {
            throw new BizException(401, "未登录或会话已过期");
        }
        if (content == null || content.trim().isBlank()) {
            throw new BizException(400, "评论内容不能为空");
        }
        assertCourseVisible(courseId, userId);
        Comment comment = new Comment();
        comment.setCourseId(courseId);
        comment.setUserId(userId);
        comment.setContent(content.trim());
        comment.setCreatedAt(LocalDateTime.now());
        commentMapper.insert(comment);
        return toCommentView(comment, resolveUserMap(List.of(comment)).get(comment.getUserId()), 0L, false);
    }

    /**
     * 删除课程评论：学生可删除自己的评论，教师可删除自己课程的评论，管理员可删除所有评论。
     */
    @Transactional
    public void deleteComment(Long courseId, Long commentId, Long operatorId) {
        if (operatorId == null) {
            throw new BizException(401, "未登录或会话已过期");
        }
        Comment comment = commentMapper.selectById(commentId);
        if (comment == null || (courseId != null && !courseId.equals(comment.getCourseId()))) {
            throw new BizException(404, "评论不存在或已被删除");
        }
        assertCourseVisible(comment.getCourseId(), operatorId);
        if (!operatorId.equals(comment.getUserId())) {
            User operator = userService.findById(operatorId)
                .orElseThrow(() -> new BizException(403, "无权删除该评论"));
            String role = operator.getRole() == null ? "" : operator.getRole().toUpperCase();
            boolean allowed = false;
            if ("ADMIN".equals(role)) {
                allowed = true;
            } else if ("TEACHER".equals(role) && isTeacherOfCourse(operatorId, comment.getCourseId())) {
                allowed = true;
            }
            if (!allowed) {
                throw new BizException(403, "无权删除该评论");
            }
        }
        commentLikeMapper.delete(new LambdaQueryWrapper<CommentLike>().eq(CommentLike::getCommentId, commentId));
        commentMapper.deleteById(commentId);
    }

    /**
     * 点赞评论。
     */
    @Transactional
    public LikeResult likeComment(Long commentId, Long userId) {
        if (userId == null) {
            throw new BizException(401, "未登录或会话已过期");
        }
        assertCourseVisible(loadCommentOrThrow(commentId).getCourseId(), userId);
        CommentLike existing = commentLikeMapper.selectOne(new LambdaQueryWrapper<CommentLike>()
            .eq(CommentLike::getCommentId, commentId)
            .eq(CommentLike::getUserId, userId)
            .last("LIMIT 1"));
        if (existing == null) {
            CommentLike like = new CommentLike();
            like.setCommentId(commentId);
            like.setUserId(userId);
            like.setCreatedAt(LocalDateTime.now());
            commentLikeMapper.insert(like);
        }
        return new LikeResult(commentId, countLikes(commentId), true);
    }

    /**
     * 取消点赞评论。
     */
    @Transactional
    public LikeResult unlikeComment(Long commentId, Long userId) {
        if (userId == null) {
            throw new BizException(401, "未登录或会话已过期");
        }
        assertCourseVisible(loadCommentOrThrow(commentId).getCourseId(), userId);
        commentLikeMapper.delete(new LambdaQueryWrapper<CommentLike>()
            .eq(CommentLike::getCommentId, commentId)
            .eq(CommentLike::getUserId, userId));
        return new LikeResult(commentId, countLikes(commentId), false);
    }

    private boolean isTeacherOfCourse(Long teacherId, Long courseId) {
        if (teacherId == null || courseId == null || courseMapper == null) {
            return false;
        }
        Course course = courseMapper.selectById(courseId);
        return course != null && teacherId.equals(course.getTeacherId());
    }

    private void assertCourseVisible(Long courseId, Long viewerId) {
        Course course = courseId == null ? null : courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        if (Integer.valueOf(1).equals(course.getStatus())
                || (viewerId != null && Objects.equals(viewerId, course.getTeacherId()))) {
            return;
        }
        User viewer = viewerId == null ? null : userService.findById(viewerId).orElse(null);
        if (viewer != null && "ADMIN".equals(viewer.getRole())) {
            return;
        }
        throw new BizException(404, "课程不存在");
    }

    // ========================================
    // RATING METHODS
    // ========================================

    /**
     * 获取课程评分信息。
     */
    public RatingInfo getRatingInfo(Long courseId, Long userId) {
        assertCoursePublishedForRating(courseId, userId, false);
        Double average = ratingMapper.getAverageScore(courseId);
        Long count = ratingMapper.getRatingCount(courseId);
        Integer userScore = null;
        if (userId != null) {
            LambdaQueryWrapper<CourseRating> wrapper = new LambdaQueryWrapper<CourseRating>()
                .eq(CourseRating::getCourseId, courseId)
                .eq(CourseRating::getUserId, userId);
            CourseRating existing = ratingMapper.selectOne(wrapper);
            if (existing != null) {
                userScore = existing.getScore();
            }
        }
        return new RatingInfo(
            average == null ? 0.0 : Math.round(average * 10.0) / 10.0,
            count == null ? 0L : count,
            userScore
        );
    }

    /**
     * 提交或更新评分。
     */
    @Transactional
    public CourseRating submitRating(Long courseId, Long userId, Integer score) {
        if (score == null || score < 1 || score > 5) {
            throw new BizException(400, "评分必须在1-5之间");
        }
        assertCoursePublishedForRating(courseId, userId, true);
        LambdaQueryWrapper<CourseRating> wrapper = new LambdaQueryWrapper<CourseRating>()
            .eq(CourseRating::getCourseId, courseId)
            .eq(CourseRating::getUserId, userId);
        CourseRating existing = ratingMapper.selectOne(wrapper);
        LocalDateTime now = LocalDateTime.now();
        if (existing != null) {
            existing.setScore(score);
            existing.setUpdatedAt(now);
            ratingMapper.updateById(existing);
            return existing;
        } else {
            CourseRating rating = new CourseRating();
            rating.setCourseId(courseId);
            rating.setUserId(userId);
            rating.setScore(score);
            rating.setCreatedAt(now);
            rating.setUpdatedAt(now);
            ratingMapper.insert(rating);
            return rating;
        }
    }

    private void assertCoursePublishedForRating(Long courseId, Long userId, boolean requireEnrollment) {
        if (courseMapper == null) {
            return;
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        boolean isPublished = Integer.valueOf(1).equals(course.getStatus());
        boolean isOwnerOrAdmin = false;
        if (userId != null) {
            if (Objects.equals(course.getTeacherId(), userId)) {
                isOwnerOrAdmin = true;
            } else if (userService != null) {
                User user = userService.findById(userId).orElse(null);
                if (user != null && "ADMIN".equalsIgnoreCase(user.getRole())) {
                    isOwnerOrAdmin = true;
                }
            }
        }
        if (!isPublished && !isOwnerOrAdmin) {
            throw new BizException(403, "课程未发布，无法查看或提交评分");
        }
        if (requireEnrollment && !isOwnerOrAdmin && enrollMapper != null) {
            Long enrolled = enrollMapper.selectCount(new LambdaQueryWrapper<com.example.learning.modules.learn.entity.Enroll>()
                .eq(com.example.learning.modules.learn.entity.Enroll::getCourseId, courseId)
                .eq(com.example.learning.modules.learn.entity.Enroll::getUserId, userId));
            if (enrolled == null || enrolled == 0) {
                throw new BizException(403, "请先选修该课程后再进行评分");
            }
        }
    }

    /**
     * 公告列表。
     */
    public List<Notice> listNotices() {
        List<Notice> notices = noticeMapper.selectList(new LambdaQueryWrapper<Notice>().orderByDesc(Notice::getCreatedAt));
        populateNoticeMetadata(notices);
        return notices;
    }

    /**
     * 发布公告。
     */
    @Transactional
    public Notice addNotice(String title, String content, String priority, Long userId) {
        Notice notice = new Notice();
        notice.setTitle(title);
        notice.setContent(content);
        notice.setPriority(normalizeNoticePriority(priority));
        notice.setCreatedAt(LocalDateTime.now());
        notice.setCreatedBy(userId);
        noticeMapper.insert(notice);
        populateNoticeMetadata(List.of(notice));
        
        // 广播公告通知
        NotificationMessage msg = NotificationMessage.notice(
            notice.getId(),
            notice.getTitle(),
            content.length() > 50 ? content.substring(0, 50) + "..." : content,
            notice.getId()
        );
        notificationService.broadcast(msg);
        
        return notice;
    }

    private void populateNoticeMetadata(List<Notice> notices) {
        if (notices == null || notices.isEmpty()) {
            return;
        }
        Map<Long, String> creatorNameMap = userService.findByIds(notices.stream()
                .map(Notice::getCreatedBy)
                .filter(Objects::nonNull)
                .distinct()
                .toList())
            .stream()
            .collect(Collectors.toMap(
                User::getId,
                user -> {
                    if (user.getNickname() != null && !user.getNickname().isBlank()) {
                        return user.getNickname();
                    }
                    if (user.getUsername() != null && !user.getUsername().isBlank()) {
                        return user.getUsername();
                    }
                    return "系统";
                }));
        notices.forEach(notice -> {
            notice.setPriority(normalizeNoticePriority(notice.getPriority()));
            notice.setCreatorName(creatorNameMap.getOrDefault(notice.getCreatedBy(), "系统"));
        });
    }

    private String normalizeNoticePriority(String priority) {
        if (priority == null || priority.isBlank()) {
            return "NORMAL";
        }
        return "HIGH".equalsIgnoreCase(priority.trim()) ? "HIGH" : "NORMAL";
    }

    private List<CommentView> buildCommentViews(List<Comment> comments, Long viewerId) {
        if (comments == null || comments.isEmpty()) {
            return List.of();
        }
        Map<Long, User> userMap = resolveUserMap(comments);
        Set<Long> commentIds = comments.stream()
            .map(Comment::getId)
            .filter(id -> id != null)
            .collect(Collectors.toCollection(HashSet::new));
        Map<Long, Long> likeCounts = resolveLikeCounts(commentIds);
        Set<Long> likedIds = resolveLikedCommentIds(commentIds, viewerId);
        return comments.stream()
            .map(comment -> toCommentView(
                comment,
                userMap.get(comment.getUserId()),
                likeCounts.getOrDefault(comment.getId(), 0L),
                likedIds.contains(comment.getId())
            ))
            .toList();
    }

    private Map<Long, User> resolveUserMap(List<Comment> comments) {
        Set<Long> userIds = comments.stream()
            .map(Comment::getUserId)
            .filter(id -> id != null)
            .collect(Collectors.toCollection(HashSet::new));
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userService.findByIds(userIds).stream()
            .filter(user -> user.getId() != null)
            .collect(Collectors.toMap(User::getId, user -> user));
    }

    private Map<Long, Long> resolveLikeCounts(Set<Long> commentIds) {
        if (commentIds == null || commentIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> counts = new HashMap<>();
        List<CommentLike> likes = commentLikeMapper.selectList(new LambdaQueryWrapper<CommentLike>()
            .in(CommentLike::getCommentId, commentIds));
        for (CommentLike like : likes) {
            if (like.getCommentId() == null) {
                continue;
            }
            counts.merge(like.getCommentId(), 1L, Long::sum);
        }
        return counts;
    }

    private Set<Long> resolveLikedCommentIds(Set<Long> commentIds, Long viewerId) {
        if (viewerId == null || commentIds == null || commentIds.isEmpty()) {
            return Set.of();
        }
        return commentLikeMapper.selectList(new LambdaQueryWrapper<CommentLike>()
                .eq(CommentLike::getUserId, viewerId)
                .in(CommentLike::getCommentId, commentIds))
            .stream()
            .map(CommentLike::getCommentId)
            .filter(id -> id != null)
            .collect(Collectors.toCollection(HashSet::new));
    }

    private CommentView toCommentView(Comment comment, User user, long likes, boolean liked) {
        return new CommentView(
            comment.getId(),
            comment.getCourseId(),
            comment.getUserId(),
            resolveDisplayName(user, comment.getUserId()),
            comment.getContent(),
            comment.getCreatedAt(),
            likes,
            liked
        );
    }

    private String resolveDisplayName(User user, Long userId) {
        if (user == null) {
            return userId == null ? "匿名用户" : "用户#" + userId;
        }
        if (user.getNickname() != null && !user.getNickname().isBlank()) {
            return user.getNickname();
        }
        if (user.getUsername() != null && !user.getUsername().isBlank()) {
            return user.getUsername();
        }
        return "用户#" + user.getId();
    }

    private Comment loadCommentOrThrow(Long commentId) {
        Comment comment = commentMapper.selectById(commentId);
        if (comment == null) {
            throw new BizException(404, "评论不存在或已被删除");
        }
        return comment;
    }

    private long countLikes(Long commentId) {
        Long count = commentLikeMapper.selectCount(new LambdaQueryWrapper<CommentLike>()
            .eq(CommentLike::getCommentId, commentId));
        return count == null ? 0L : count;
    }

    public record CommentPage(List<CommentView> items, long total, int page, int size, String keyword) { }
    public record CommentView(Long id, Long courseId, Long userId, String username, String content,
                              LocalDateTime createdAt, long likes, boolean isLiked) { }
    public record LikeResult(Long commentId, long likes, boolean liked) { }
    public record RatingInfo(Double average, Long count, Integer userScore) { }
}
