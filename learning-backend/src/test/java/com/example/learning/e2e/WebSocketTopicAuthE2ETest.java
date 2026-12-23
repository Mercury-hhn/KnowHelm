package com.example.learning.e2e;

import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.notification.NotificationMessage;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.security.JwtUtil;
import com.example.learning.security.TokenType;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.springframework.web.socket.sockjs.client.SockJsClient;
import org.springframework.web.socket.sockjs.client.Transport;
import org.springframework.web.socket.sockjs.client.WebSocketTransport;

import java.lang.reflect.Type;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * WebSocket topic 订阅鉴权 E2E 测试。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisplayName("WebSocket topic 订阅鉴权 E2E 测试")
public class WebSocketTopicAuthE2ETest {

    @LocalServerPort
    private int port;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private EnrollMapper enrollMapper;

    @Autowired
    private ClassroomMapper classroomMapper;

    @Autowired
    private ClassMemberMapper classMemberMapper;

    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();

    private WebSocketStompClient newStompClient() {
        List<Transport> transports = List.of(new WebSocketTransport(new StandardWebSocketClient()));
        WebSocketStompClient stompClient = new WebSocketStompClient(new SockJsClient(transports));
        stompClient.setMessageConverter(new MappingJackson2MessageConverter());
        stompClient.setTaskScheduler(new org.springframework.scheduling.concurrent.ConcurrentTaskScheduler());
        stompClient.setDefaultHeartbeat(new long[]{0, 0});
        return stompClient;
    }

    private String wsUrl() {
        return "http://localhost:" + port + "/ws";
    }

    private StompHeaders connectHeaders(long userId, String role) {
        String token = jwtUtil.generateToken(
            String.valueOf(userId),
            Map.of(
                "role", role,
                "tokenType", TokenType.ACCESS.name()
            ),
            Duration.ofMinutes(10)
        );
        StompHeaders headers = new StompHeaders();
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    private static class ErrorCaptureSessionHandler extends StompSessionHandlerAdapter {
        private final CompletableFuture<String> errorFuture = new CompletableFuture<>();
        private final CompletableFuture<Throwable> transportErrorFuture = new CompletableFuture<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            byte[] bytes = payload instanceof byte[] b ? b : null;
            String body = bytes == null ? String.valueOf(payload) : new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            errorFuture.complete(body);
        }

        @Override
        public void handleTransportError(StompSession session, Throwable exception) {
            transportErrorFuture.complete(exception);
        }
    }

    private User insertUser(String username, String role) {
        User user = new User();
        user.setUsername(username);
        user.setRole(role);
        userMapper.insert(user);
        return user;
    }

    private Course insertCourse(long teacherId) {
        Course course = new Course();
        course.setTitle("WS Course");
        course.setTeacherId(teacherId);
        course.setStatus(1);
        courseMapper.insert(course);
        return course;
    }

    private Classroom insertClassroom(long teacherId) {
        Classroom classroom = new Classroom();
        classroom.setName("WS Class");
        classroom.setCode("WS" + UUID.randomUUID().toString().replace("-", "").substring(0, 10));
        classroom.setTeacherId(teacherId);
        classroomMapper.insert(classroom);
        return classroom;
    }

    @Test
    @DisplayName("班级成员订阅 /topic/class/{id} 成功")
    void testClassTopicAllowedForMember() throws Exception {
        User teacher = null;
        User student = null;
        Classroom classroom = null;
        ClassMember member = null;
        StompSession session = null;

        try {
            teacher = insertUser("ws-teacher-" + UUID.randomUUID(), "TEACHER");
            student = insertUser("ws-student-" + UUID.randomUUID(), "STUDENT");
            classroom = insertClassroom(teacher.getId());

            member = new ClassMember();
            member.setClassId(classroom.getId());
            member.setUserId(student.getId());
            member.setRole("STUDENT");
            classMemberMapper.insert(member);

            WebSocketStompClient client = newStompClient();
            ErrorCaptureSessionHandler sessionHandler = new ErrorCaptureSessionHandler();
            session = client.connectAsync(wsUrl(), new WebSocketHttpHeaders(), connectHeaders(student.getId(), "STUDENT"), sessionHandler)
                .get(5, TimeUnit.SECONDS);

            CompletableFuture<byte[]> messageFuture = new CompletableFuture<>();
            session.subscribe("/topic/class/" + classroom.getId(), new StompFrameHandler() {
                @Override
                public Type getPayloadType(StompHeaders headers) {
                    return byte[].class;
                }

                @Override
                public void handleFrame(StompHeaders headers, Object payload) {
                    messageFuture.complete((byte[]) payload);
                }
            });

            TimeUnit.MILLISECONDS.sleep(200);

            notificationService.pushToClass(classroom.getId(), NotificationMessage.notice(1L, "Test", "Hello", 1L));
            byte[] payload = messageFuture.get(5, TimeUnit.SECONDS);
            assertNotNull(payload);
            String type = objectMapper.readTree(payload).path("type").asText();
            assertEquals("NOTICE", type);
        } finally {
            safeDisconnect(session);
            if (member != null && member.getId() != null) {
                classMemberMapper.deleteById(member.getId());
            }
            if (classroom != null && classroom.getId() != null) {
                classroomMapper.deleteById(classroom.getId());
            }
            if (student != null && student.getId() != null) {
                userMapper.deleteById(student.getId());
            }
            if (teacher != null && teacher.getId() != null) {
                userMapper.deleteById(teacher.getId());
            }
        }
    }

    @Test
    @DisplayName("学生已选课订阅 /topic/course/{id} 成功")
    void testCourseTopicAllowedForEnrolledStudent() throws Exception {
        User teacher = null;
        User student = null;
        Course course = null;
        Enroll enroll = null;
        StompSession session = null;

        try {
            teacher = insertUser("ws-teacher-" + UUID.randomUUID(), "TEACHER");
            student = insertUser("ws-student-" + UUID.randomUUID(), "STUDENT");
            course = insertCourse(teacher.getId());

            enroll = new Enroll();
            enroll.setUserId(student.getId());
            enroll.setCourseId(course.getId());
            enrollMapper.insert(enroll);

            WebSocketStompClient client = newStompClient();
            ErrorCaptureSessionHandler sessionHandler = new ErrorCaptureSessionHandler();
            session = client.connectAsync(wsUrl(), new WebSocketHttpHeaders(), connectHeaders(student.getId(), "STUDENT"), sessionHandler)
                .get(5, TimeUnit.SECONDS);

            CompletableFuture<byte[]> messageFuture = new CompletableFuture<>();
            session.subscribe("/topic/course/" + course.getId(), new StompFrameHandler() {
                @Override
                public Type getPayloadType(StompHeaders headers) {
                    return byte[].class;
                }

                @Override
                public void handleFrame(StompHeaders headers, Object payload) {
                    messageFuture.complete((byte[]) payload);
                }
            });

            TimeUnit.MILLISECONDS.sleep(200);

            notificationService.pushToCourse(course.getId(), NotificationMessage.notice(1L, "Test", "Hello", 1L));
            byte[] payload = messageFuture.get(5, TimeUnit.SECONDS);
            assertNotNull(payload);
            String type = objectMapper.readTree(payload).path("type").asText();
            assertEquals("NOTICE", type);
        } finally {
            safeDisconnect(session);
            if (enroll != null && enroll.getId() != null) {
                enrollMapper.deleteById(enroll.getId());
            }
            if (course != null && course.getId() != null) {
                courseMapper.deleteById(course.getId());
            }
            if (student != null && student.getId() != null) {
                userMapper.deleteById(student.getId());
            }
            if (teacher != null && teacher.getId() != null) {
                userMapper.deleteById(teacher.getId());
            }
        }
    }

    @Test
    @DisplayName("教师订阅非本人课程 /topic/course/{id} 被拒绝")
    void testCourseTopicDeniedForTeacherNotOwner() throws Exception {
        User ownerTeacher = null;
        User otherTeacher = null;
        Course course = null;
        StompSession session = null;

        try {
            ownerTeacher = insertUser("ws-teacher-owner-" + UUID.randomUUID(), "TEACHER");
            otherTeacher = insertUser("ws-teacher-other-" + UUID.randomUUID(), "TEACHER");
            course = insertCourse(ownerTeacher.getId());

            WebSocketStompClient client = newStompClient();
            ErrorCaptureSessionHandler sessionHandler = new ErrorCaptureSessionHandler();
            session = client.connectAsync(wsUrl(), new WebSocketHttpHeaders(), connectHeaders(otherTeacher.getId(), "TEACHER"), sessionHandler)
                .get(5, TimeUnit.SECONDS);

            CompletableFuture<byte[]> messageFuture = new CompletableFuture<>();
            try {
                session.subscribe("/topic/course/" + course.getId(), new StompFrameHandler() {
                    @Override
                    public Type getPayloadType(StompHeaders headers) {
                        return byte[].class;
                    }

                    @Override
                    public void handleFrame(StompHeaders headers, Object payload) {
                        messageFuture.complete((byte[]) payload);
                    }
                });
            } catch (Exception ignore) {
                // 订阅可能会被直接拒绝并触发断连
            }

            TimeUnit.MILLISECONDS.sleep(200);

            notificationService.pushToCourse(course.getId(), NotificationMessage.notice(1L, "Test", "Hello", 1L));
            assertThrows(Exception.class, () -> messageFuture.get(2, TimeUnit.SECONDS));

            // 尽量捕获到 ERROR 或断连（实现方式由服务端决定）
            boolean errorSeen = sessionHandler.errorFuture.isDone() || sessionHandler.transportErrorFuture.isDone() || !session.isConnected();
            assertTrue(errorSeen);
        } finally {
            safeDisconnect(session);
            if (course != null && course.getId() != null) {
                courseMapper.deleteById(course.getId());
            }
            if (otherTeacher != null && otherTeacher.getId() != null) {
                userMapper.deleteById(otherTeacher.getId());
            }
            if (ownerTeacher != null && ownerTeacher.getId() != null) {
                userMapper.deleteById(ownerTeacher.getId());
            }
        }
    }

    @Test
    @DisplayName("教师订阅本人课程 /topic/course/{id} 成功")
    void testCourseTopicAllowedForOwnerTeacher() throws Exception {
        User ownerTeacher = null;
        Course course = null;
        StompSession session = null;

        try {
            ownerTeacher = insertUser("ws-teacher-owner-" + UUID.randomUUID(), "TEACHER");
            course = insertCourse(ownerTeacher.getId());

            WebSocketStompClient client = newStompClient();
            ErrorCaptureSessionHandler sessionHandler = new ErrorCaptureSessionHandler();
            session = client.connectAsync(wsUrl(), new WebSocketHttpHeaders(), connectHeaders(ownerTeacher.getId(), "TEACHER"), sessionHandler)
                .get(5, TimeUnit.SECONDS);

            CompletableFuture<byte[]> messageFuture = new CompletableFuture<>();
            session.subscribe("/topic/course/" + course.getId(), new StompFrameHandler() {
                @Override
                public Type getPayloadType(StompHeaders headers) {
                    return byte[].class;
                }

                @Override
                public void handleFrame(StompHeaders headers, Object payload) {
                    messageFuture.complete((byte[]) payload);
                }
            });

            TimeUnit.MILLISECONDS.sleep(200);
            notificationService.pushToCourse(course.getId(), NotificationMessage.notice(1L, "Test", "Hello", 1L));

            byte[] payload = messageFuture.get(5, TimeUnit.SECONDS);
            assertNotNull(payload);
            String type = objectMapper.readTree(payload).path("type").asText();
            assertEquals("NOTICE", type);
        } finally {
            safeDisconnect(session);
            if (course != null && course.getId() != null) {
                courseMapper.deleteById(course.getId());
            }
            if (ownerTeacher != null && ownerTeacher.getId() != null) {
                userMapper.deleteById(ownerTeacher.getId());
            }
        }
    }

    @Test
    @DisplayName("非班级成员订阅 /topic/class/{id} 被拒绝")
    void testClassTopicDeniedForNonMember() throws Exception {
        User teacher = null;
        User student = null;
        Classroom classroom = null;
        StompSession session = null;

        try {
            teacher = insertUser("ws-teacher-" + UUID.randomUUID(), "TEACHER");
            student = insertUser("ws-student-" + UUID.randomUUID(), "STUDENT");
            classroom = insertClassroom(teacher.getId());

            WebSocketStompClient client = newStompClient();
            ErrorCaptureSessionHandler sessionHandler = new ErrorCaptureSessionHandler();
            session = client.connectAsync(wsUrl(), new WebSocketHttpHeaders(), connectHeaders(student.getId(), "STUDENT"), sessionHandler)
                .get(5, TimeUnit.SECONDS);

            CompletableFuture<byte[]> messageFuture = new CompletableFuture<>();
            try {
                session.subscribe("/topic/class/" + classroom.getId(), new StompFrameHandler() {
                    @Override
                    public Type getPayloadType(StompHeaders headers) {
                        return byte[].class;
                    }

                    @Override
                    public void handleFrame(StompHeaders headers, Object payload) {
                        messageFuture.complete((byte[]) payload);
                    }
                });
            } catch (Exception ignore) {
                // 订阅可能会被直接拒绝并触发断连
            }

            TimeUnit.MILLISECONDS.sleep(200);

            notificationService.pushToClass(classroom.getId(), NotificationMessage.notice(1L, "Test", "Hello", 1L));
            assertThrows(Exception.class, () -> messageFuture.get(2, TimeUnit.SECONDS));

            boolean errorSeen = sessionHandler.errorFuture.isDone() || sessionHandler.transportErrorFuture.isDone() || !session.isConnected();
            assertTrue(errorSeen);
        } finally {
            safeDisconnect(session);
            if (classroom != null && classroom.getId() != null) {
                classroomMapper.deleteById(classroom.getId());
            }
            if (student != null && student.getId() != null) {
                userMapper.deleteById(student.getId());
            }
            if (teacher != null && teacher.getId() != null) {
                userMapper.deleteById(teacher.getId());
            }
        }
    }

    private void safeDisconnect(StompSession session) {
        if (session == null) {
            return;
        }
        try {
            if (session.isConnected()) {
                session.disconnect();
            }
        } catch (Exception ignore) {
            // 连接已被服务端关闭时，避免影响用例清理。
        }
    }
}
