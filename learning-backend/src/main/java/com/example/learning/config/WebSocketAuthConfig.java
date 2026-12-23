package com.example.learning.config;

import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.security.TokenService;
import com.example.learning.security.TokenType;
import com.example.learning.modules.admin.service.AdminUserStatusService;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.jsonwebtoken.Claims;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * WebSocket 认证拦截器：从 STOMP 连接头中提取 JWT 进行认证，
 * 并对 SUBSCRIBE 命令执行频道级别的授权校验。
 */
@Slf4j
@Configuration
@Order(Ordered.HIGHEST_PRECEDENCE + 99)
@RequiredArgsConstructor
public class WebSocketAuthConfig implements WebSocketMessageBrokerConfigurer {

    private final TokenService tokenService;
    private final AdminUserStatusService adminUserStatusService;
    private final Map<String, Authentication> sessions = new ConcurrentHashMap<>();
    private final EnrollMapper enrollMapper;
    private final CourseMapper courseMapper;
    private final ClassMemberMapper classMemberMapper;

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null) {
                    return message;
                }

                StompCommand command = accessor.getCommand();

                if (StompCommand.CONNECT.equals(command)) {
                    handleConnect(accessor);
                } else if (StompCommand.SUBSCRIBE.equals(command)) {
                    validateSession(accessor.getUser());
                    handleSubscribe(accessor);
                } else if (StompCommand.SEND.equals(command)) {
                    throw new MessageDeliveryException("客户端不能发布通知，请使用授权的 HTTP 业务接口");
                }

                return message;
            }
        });
    }

    /**
     * CONNECT 阶段：提取并验证 JWT，失败则拒绝连接。
     */
    private void handleConnect(StompHeaderAccessor accessor) {
        String authHeader = accessor.getFirstNativeHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            log.warn("[WS] 连接被拒绝：缺少 Authorization 头");
            throw new MessageDeliveryException("WebSocket 连接需要有效的 JWT 令牌");
        }

        String token = authHeader.substring(7);
        try {
            Claims claims = tokenService.parseAndValidate(token, TokenType.ACCESS);
            Long id = parseUserId(claims.getSubject());
            if (id == null || !adminUserStatusService.isEnabled(id)) {
                throw new MessageDeliveryException("账号不可用");
            }
            String role = claims.get("role", String.class);
            Authentication principal = new UsernamePasswordAuthenticationToken(
                claims.getSubject(), token,
                role == null ? List.of() : List.of(new SimpleGrantedAuthority(role))
            );
            accessor.setUser(principal);
            sessions.put(accessor.getSessionId(), principal);
            log.info("[WS] 用户 {} 已通过 WebSocket 连接", claims.getSubject());
        } catch (Exception e) {
            log.warn("[WS] JWT 验证失败，连接被拒绝: {}", e.getMessage());
            throw new MessageDeliveryException("JWT 令牌无效或已过期");
        }
    }

    /**
     * SUBSCRIBE 阶段：校验用户只能订阅自己有权限访问的频道。
     * <ul>
     *   <li>/topic/global -- 所有已认证用户可订阅</li>
     *   <li>/user/queue/notifications -- 仅限当前用户自身队列（由 Spring 自动映射）</li>
     *   <li>/topic/class/{classId} -- 需要是班级成员（含教师/助教/学生）</li>
     *   <li>/topic/course/{courseId} -- 教师需为课程归属教师，学生需已选课</li>
     * </ul>
     */
    private void handleSubscribe(StompHeaderAccessor accessor) {
        Principal user = accessor.getUser();
        if (user == null) {
            log.warn("[WS] 未认证用户尝试订阅，拒绝");
            throw new MessageDeliveryException("订阅需要认证");
        }

        String destination = accessor.getDestination();
        Authentication authentication = user instanceof Authentication auth ? auth : null;
        if ("/user/queue/notifications".equals(destination) || "/topic/global".equals(destination)) {
            return;
        }
        if (destination != null && destination.matches("/topic/course/[1-9][0-9]*")) {
            authorizeCourseSubscribe(authentication, user.getName(), parseTopicId(destination, "/topic/course/"));
            return;
        }
        if (destination != null && destination.matches("/topic/class/[1-9][0-9]*")) {
            authorizeClassSubscribe(authentication, user.getName(), parseTopicId(destination, "/topic/class/"));
            return;
        }
        // Raw /queue aliases and /user/{id}/... bypass Spring's client user-destination contract.
        throw new MessageDeliveryException("订阅目标不受支持");
    }

    private Long parseTopicId(String destination, String prefix) {
        try {
            return Long.parseLong(destination.substring(prefix.length()));
        } catch (NumberFormatException ex) {
            throw new MessageDeliveryException("订阅目标无效");
        }
    }

    private void validateSession(Principal principal) {
        if (!(principal instanceof Authentication authentication)
            || !(authentication.getCredentials() instanceof String token)) {
            throw new MessageDeliveryException("订阅需要有效认证");
        }
        Claims claims = tokenService.parseAndValidate(token, TokenType.ACCESS);
        Long userId = parseUserId(claims.getSubject());
        if (userId == null || !principal.getName().equals(claims.getSubject())
            || !adminUserStatusService.isEnabled(userId)) {
            throw new MessageDeliveryException("账号不可用");
        }
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                if (SimpMessageType.MESSAGE.equals(message.getHeaders().get("simpMessageType"))) {
                    String sessionId = (String) message.getHeaders().get("simpSessionId");
                    try {
                        Authentication authentication = sessionId == null ? null : sessions.get(sessionId);
                        validateSession(authentication);
                        String destination = (String) message.getHeaders().get("simpDestination");
                        if (destination != null && destination.matches("/topic/course/[1-9][0-9]*")) {
                            authorizeCourseSubscribe(authentication, authentication.getName(), parseTopicId(destination, "/topic/course/"));
                        } else if (destination != null && destination.matches("/topic/class/[1-9][0-9]*")) {
                            authorizeClassSubscribe(authentication, authentication.getName(), parseTopicId(destination, "/topic/class/"));
                        }
                    } catch (Exception rejected) {
                        // Fail closed for expired/revoked tokens and unavailable revocation storage.
                        return null;
                    }
                }
                return message;
            }
        });
    }

    @EventListener
    public void disconnected(SessionDisconnectEvent event) {
        sessions.remove(event.getSessionId());
    }
    private void authorizeCourseSubscribe(Authentication authentication, String userIdRaw, Long courseId) {
        Long userId = parseUserId(userIdRaw);
        if (userId == null) {
            throw new MessageDeliveryException("订阅需要有效用户");
        }

        if (hasAuthority(authentication, "ADMIN")) {
            return;
        }

        if (hasAuthority(authentication, "TEACHER")) {
            Course course = courseMapper.selectById(courseId);
            if (course == null) {
                throw new MessageDeliveryException("课程不存在");
            }
            if (!userId.equals(course.getTeacherId())) {
                throw new MessageDeliveryException("无权订阅该课程频道");
            }
            return;
        }

        Long enrolled = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, userId)
            .eq(Enroll::getCourseId, courseId));
        if (enrolled == null || enrolled == 0) {
            throw new MessageDeliveryException("无权订阅该课程频道");
        }
    }

    private void authorizeClassSubscribe(Authentication authentication, String userIdRaw, Long classId) {
        Long userId = parseUserId(userIdRaw);
        if (userId == null) {
            throw new MessageDeliveryException("订阅需要有效用户");
        }
        if (hasAuthority(authentication, "ADMIN")) {
            return;
        }
        Long memberCount = classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
            .eq(ClassMember::getClassId, classId)
            .eq(ClassMember::getUserId, userId));
        if (memberCount == null || memberCount == 0) {
            throw new MessageDeliveryException("无权订阅该班级频道");
        }
    }

    private Long parseUserId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw);
        } catch (Exception ex) {
            return null;
        }
    }

    private boolean hasAuthority(Authentication authentication, String authority) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return false;
        }
        return authentication.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }
}
