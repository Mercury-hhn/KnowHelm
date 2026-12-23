package com.example.learning.e2e;

import com.example.learning.modules.notification.NotificationMessage;
import com.example.learning.modules.notification.NotificationService;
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
import org.springframework.messaging.simp.user.SimpUserRegistry;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * WebSocket 通知推送 E2E 测试
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisplayName("WebSocket 通知推送 E2E 测试")
public class WebSocketNotificationE2ETest {

    @LocalServerPort
    private int port;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private SimpUserRegistry userRegistry;

    private StompHeaders connectHeaders() {
        String token = jwtUtil.generateToken(
            "2",
            Map.of(
                "role", "STUDENT",
                "tokenType", TokenType.ACCESS.name()
            ),
            Duration.ofMinutes(10)
        );
        StompHeaders headers = new StompHeaders();
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    @Test
    @DisplayName("WebSocket 连接成功")
    void testWebSocketConnection() throws Exception {
        List<Transport> transports = List.of(new WebSocketTransport(new StandardWebSocketClient()));
        WebSocketStompClient stompClient = new WebSocketStompClient(new SockJsClient(transports));
        stompClient.setMessageConverter(new MappingJackson2MessageConverter());
         
        String wsUrl = "http://localhost:" + port + "/ws";
         
        CompletableFuture<StompSession> sessionFuture = new CompletableFuture<>();

        stompClient.connectAsync(wsUrl, new WebSocketHttpHeaders(), connectHeaders(), new StompSessionHandlerAdapter() {
            @Override
            public void afterConnected(StompSession session, StompHeaders connectedHeaders) {
                sessionFuture.complete(session);
            }
            
            @Override
            public void handleTransportError(StompSession session, Throwable exception) {
                sessionFuture.completeExceptionally(exception);
            }
        });

        StompSession session = sessionFuture.get(5, TimeUnit.SECONDS);
        assertNotNull(session);
        assertTrue(session.isConnected());
        session.disconnect();
    }

    @Test
    @DisplayName("订阅全局通知频道")
    void testSubscribeGlobalChannel() throws Exception {
        List<Transport> transports = List.of(new WebSocketTransport(new StandardWebSocketClient()));
        WebSocketStompClient stompClient = new WebSocketStompClient(new SockJsClient(transports));
        stompClient.setMessageConverter(new MappingJackson2MessageConverter());
         
        String wsUrl = "http://localhost:" + port + "/ws";
        CompletableFuture<Object> messageFuture = new CompletableFuture<>();

        StompSession session = stompClient.connectAsync(wsUrl, new WebSocketHttpHeaders(), connectHeaders(), new StompSessionHandlerAdapter() {})
            .get(5, TimeUnit.SECONDS);

        session.subscribe("/topic/global", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Object.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                messageFuture.complete(payload);
            }
        });

        // The SUBSCRIBE frame is asynchronous. Wait for broker registration
        // before broadcasting so this legacy E2E test cannot race the broker.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (userRegistry.getUser("2") != null
                && userRegistry.getUser("2").getSessions().stream()
                    .anyMatch(s -> s.getSubscriptions().stream()
                        .anyMatch(sub -> "/topic/global".equals(sub.getDestination())))) {
                break;
            }
            Thread.sleep(10);
        }

        // 触发一条广播消息，验证订阅链路可用
        notificationService.broadcast(NotificationMessage.notice(1L, "Test", "Hello", 1L));
        Object payload = messageFuture.get(5, TimeUnit.SECONDS);
        assertNotNull(payload);

        assertTrue(session.isConnected());
        session.disconnect();
    }
}
