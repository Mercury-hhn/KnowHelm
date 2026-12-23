package com.example.learning.modules.cms;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.cms.entity.Comment;
import com.example.learning.modules.cms.entity.CommentLike;
import com.example.learning.modules.cms.entity.Notice;
import com.example.learning.modules.cms.mapper.CommentLikeMapper;
import com.example.learning.modules.cms.mapper.CommentMapper;
import com.example.learning.modules.cms.mapper.NoticeMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class CmsControllerTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @MockBean
    protected ChatModel chatModel;

    @Autowired
    private CommentMapper commentMapper;

    @Autowired
    private CommentLikeMapper commentLikeMapper;

    @Autowired
    private NoticeMapper noticeMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private UserMapper userMapper;

    private Long createComment(Long courseId, Long userId, String content) {
        Comment comment = new Comment();
        comment.setCourseId(courseId);
        comment.setUserId(userId);
        comment.setContent(content);
        comment.setCreatedAt(LocalDateTime.now());
        commentMapper.insert(comment);
        return comment.getId();
    }

    @Test
    void listNotices() throws Exception {
        User admin = createUser("ADMIN");
        Notice notice = createNotice(admin.getId(), "CMS Notice " + System.nanoTime(), "HIGH");
        try {
            MvcResult result = mockMvc.perform(get("/api/notices")
                    .with(auth(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isArray())
                .andReturn();

            JsonNode notices = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
            JsonNode target = findById(notices, notice.getId());
            assertThat(target).isNotNull();
            assertThat(target.path("priority").asText()).isEqualTo("HIGH");
            assertThat(target.path("creatorName").asText()).isNotBlank();
        } finally {
            noticeMapper.deleteById(notice.getId());
            userMapper.deleteById(admin.getId());
        }
    }

    @Test
    void addNotice() throws Exception {
        User admin = createUser("ADMIN");
        String payload = "{\"title\":\"New Notice\",\"content\":\"Details\",\"priority\":\"HIGH\"}";
        Notice created = null;
        try {
            mockMvc.perform(post("/api/notices")
                    .with(auth(admin))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.title").value("New Notice"))
                .andExpect(jsonPath("$.data.priority").value("HIGH"))
                .andExpect(jsonPath("$.data.creatorName").isNotEmpty());
            created = noticeMapper.selectOne(new LambdaQueryWrapper<Notice>()
                .eq(Notice::getTitle, "New Notice")
                .eq(Notice::getCreatedBy, admin.getId())
                .orderByDesc(Notice::getId)
                .last("LIMIT 1"));
        } finally {
            if (created != null) {
                noticeMapper.deleteById(created.getId());
            }
            userMapper.deleteById(admin.getId());
        }
    }

    @Test
    void listComments() throws Exception {
        TestCourseFixture fixture = createCourseFixture();
        try {
            mockMvc.perform(get("/api/courses/{courseId}/comments", fixture.courseId())
                    .with(auth(fixture.student())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items").isArray())
                .andExpect(jsonPath("$.data.total").isNumber());
        } finally {
            cleanup(fixture);
        }
    }

    @Test
    void addComment() throws Exception {
        TestCourseFixture fixture = createCourseFixture();
        String payload = "{\"content\":\"Great!\"}";
        try {
            mockMvc.perform(post("/api/courses/{courseId}/comments", fixture.courseId())
                    .with(auth(fixture.student()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.content").value("Great!"))
                .andExpect(jsonPath("$.data.likes").value(0))
                .andExpect(jsonPath("$.data.isLiked").value(false))
                .andExpect(jsonPath("$.data.username").isNotEmpty());
        } finally {
            cleanup(fixture);
        }
    }

    @Test
    void studentCanDeleteOwnComment() throws Exception {
        TestCourseFixture fixture = createCourseFixture();
        Long commentId = createComment(fixture.courseId(), fixture.student().getId(), "own comment");

        try {
            mockMvc.perform(delete("/api/courses/{courseId}/comments/{commentId}", fixture.courseId(), commentId)
                    .with(auth(fixture.student())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

            assertThat(commentMapper.selectById(commentId)).isNull();
        } finally {
            cleanup(fixture);
        }
    }

    @Test
    void teacherCanDeleteCommentOnOwnCourse() throws Exception {
        TestCourseFixture fixture = createCourseFixture();
        Long commentId = createComment(fixture.courseId(), fixture.student().getId(), "student comment");

        try {
            mockMvc.perform(delete("/api/courses/{courseId}/comments/{commentId}", fixture.courseId(), commentId)
                    .with(auth(fixture.teacher())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

            assertThat(commentMapper.selectById(commentId)).isNull();
        } finally {
            cleanup(fixture);
        }
    }

    @Test
    void studentCannotDeleteOthersComment() throws Exception {
        TestCourseFixture fixture = createCourseFixture();
        User otherStudent = createUser("STUDENT");
        Long commentId = createComment(fixture.courseId(), otherStudent.getId(), "other student comment");

        try {
            mockMvc.perform(delete("/api/courses/{courseId}/comments/{commentId}", fixture.courseId(), commentId)
                    .with(auth(fixture.student())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.msg").value("无权删除该评论"));

            assertThat(commentMapper.selectById(commentId)).isNotNull();
        } finally {
            commentMapper.deleteById(commentId);
            userMapper.deleteById(otherStudent.getId());
            cleanup(fixture);
        }
    }

    @Test
    void adminCanDeleteAnyComment() throws Exception {
        TestCourseFixture fixture = createCourseFixture();
        User admin = createUser("ADMIN");
        Long commentId = createComment(fixture.courseId(), fixture.student().getId(), "admin delete");

        try {
            mockMvc.perform(delete("/api/courses/{courseId}/comments/{commentId}", fixture.courseId(), commentId)
                    .with(auth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

            assertThat(commentMapper.selectById(commentId)).isNull();
        } finally {
            userMapper.deleteById(admin.getId());
            cleanup(fixture);
        }
    }

    @Test
    void listCommentsIncludesLikeState() throws Exception {
        TestCourseFixture fixture = createCourseFixture();
        User otherStudent = createUser("STUDENT");
        Long commentId = createComment(fixture.courseId(), otherStudent.getId(), "liked comment marker");
        CommentLike like = new CommentLike();
        like.setCommentId(commentId);
        like.setUserId(fixture.student().getId());
        like.setCreatedAt(LocalDateTime.now());
        commentLikeMapper.insert(like);

        try {
            mockMvc.perform(get("/api/courses/{courseId}/comments", fixture.courseId())
                    .with(auth(fixture.student()))
                    .param("keyword", "liked comment marker")
                    .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items[0].id").value(commentId))
                .andExpect(jsonPath("$.data.items[0].likes").value(1))
                .andExpect(jsonPath("$.data.items[0].isLiked").value(true))
                .andExpect(jsonPath("$.data.items[0].username").isNotEmpty());
        } finally {
            commentLikeMapper.delete(new LambdaQueryWrapper<CommentLike>().eq(CommentLike::getCommentId, commentId));
            commentMapper.deleteById(commentId);
            userMapper.deleteById(otherStudent.getId());
            cleanup(fixture);
        }
    }

    @Test
    void likeAndUnlikeCommentPersist() throws Exception {
        TestCourseFixture fixture = createCourseFixture();
        User otherStudent = createUser("STUDENT");
        Long commentId = createComment(fixture.courseId(), otherStudent.getId(), "persist like");

        try {
            mockMvc.perform(post("/api/comments/{commentId}/like", commentId)
                    .with(auth(fixture.student())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.commentId").value(commentId))
                .andExpect(jsonPath("$.data.likes").value(1))
                .andExpect(jsonPath("$.data.liked").value(true));

            Long likedCount = commentLikeMapper.selectCount(new LambdaQueryWrapper<CommentLike>()
                .eq(CommentLike::getCommentId, commentId)
                .eq(CommentLike::getUserId, fixture.student().getId()));
            assertThat(likedCount).isEqualTo(1L);

            mockMvc.perform(delete("/api/comments/{commentId}/like", commentId)
                    .with(auth(fixture.student())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.commentId").value(commentId))
                .andExpect(jsonPath("$.data.likes").value(0))
                .andExpect(jsonPath("$.data.liked").value(false));

            Long remaining = commentLikeMapper.selectCount(new LambdaQueryWrapper<CommentLike>()
                .eq(CommentLike::getCommentId, commentId)
                .eq(CommentLike::getUserId, fixture.student().getId()));
            assertThat(remaining).isZero();
        } finally {
            commentLikeMapper.delete(new LambdaQueryWrapper<CommentLike>().eq(CommentLike::getCommentId, commentId));
            commentMapper.deleteById(commentId);
            userMapper.deleteById(otherStudent.getId());
            cleanup(fixture);
        }
    }

    private TestCourseFixture createCourseFixture() {
        User teacher = createUser("TEACHER");
        User student = createUser("STUDENT");
        Course course = new Course();
        course.setTitle("CMS course " + System.nanoTime());
        course.setDescription("FK-safe CMS fixture");
        course.setTeacherId(teacher.getId());
        course.setStatus(1);
        course.setViewCount(0);
        course.setEnrollCount(0);
        course.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(course);
        return new TestCourseFixture(teacher, student, course.getId());
    }

    private User createUser(String role) {
        String stamp = String.valueOf(System.nanoTime());
        User user = new User();
        user.setEmail("cms-" + role.toLowerCase() + "-" + stamp + "@example.com");
        user.setUsername("cms_" + role.toLowerCase() + "_" + stamp);
        user.setRole(role);
        user.setNickname("CMS " + role + " " + stamp);
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    private Notice createNotice(Long createdBy, String title, String priority) {
        Notice notice = new Notice();
        notice.setTitle(title);
        notice.setContent("Fixture notice");
        notice.setPriority(priority);
        notice.setCreatedBy(createdBy);
        notice.setCreatedAt(LocalDateTime.now());
        noticeMapper.insert(notice);
        return notice;
    }

    private RequestPostProcessor auth(User user) {
        return user(String.valueOf(user.getId()))
            .authorities(new SimpleGrantedAuthority(user.getRole()));
    }

    private JsonNode findById(JsonNode items, Long id) {
        for (JsonNode item : items) {
            if (item.path("id").asLong() == id) {
                return item;
            }
        }
        return null;
    }

    private void cleanup(TestCourseFixture fixture) {
        if (fixture == null) {
            return;
        }
        commentLikeMapper.delete(new LambdaQueryWrapper<CommentLike>()
            .inSql(CommentLike::getCommentId, "select id from comment where course_id = " + fixture.courseId()));
        commentMapper.delete(new LambdaQueryWrapper<Comment>().eq(Comment::getCourseId, fixture.courseId()));
        courseMapper.deleteById(fixture.courseId());
        userMapper.deleteById(fixture.student().getId());
        userMapper.deleteById(fixture.teacher().getId());
    }

    private record TestCourseFixture(User teacher, User student, Long courseId) {
    }
}
