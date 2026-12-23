package com.example.learning.e2e;

import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import org.junit.jupiter.api.*;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.converter.StringMessageConverter;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.springframework.web.socket.sockjs.client.*;
import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Real STOMP frames over SockJS/WebSocket; owned PostgreSQL identities and broker-only synthetic payloads. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
 properties = {"server.address=127.0.0.1", "logging.level.org.springframework.web.socket.messaging.StompSubProtocolHandler=OFF"})
@ActiveProfiles("test")
class WebSocketIsolationPostgresIntegrationTest {
 @MockBean ChatModel chatModel;
 @Autowired JdbcTemplate jdbc;
 @Autowired TokenService tokens;
 @Autowired com.example.learning.security.JwtUtil jwt;
 @Autowired com.example.learning.modules.admin.service.AdminUserStatusService accountStatus;
 @Autowired SimpMessagingTemplate broker;
 @Autowired SimpUserRegistry registry;
 @Autowired StringRedisTemplate redis;
 @LocalServerPort int port;
 private long teacher, foreignTeacher, owner, other, course, classroom;
 private final List<Connection> connections = new ArrayList<>();
 private final List<String> revokedTokens = new ArrayList<>();
 @BeforeEach void fixture() {
  String key="ws_scope_"+UUID.randomUUID();
  teacher=user(key+"teacher","TEACHER"); foreignTeacher=user(key+"foreignTeacher","TEACHER"); owner=user(key+"owner","STUDENT"); other=user(key+"other","STUDENT");
  course=jdbc.queryForObject("INSERT INTO course(title,teacher_id,status) VALUES (?,?,1) RETURNING id",Long.class,key,teacher);
  classroom=jdbc.queryForObject("INSERT INTO classroom(name,code,teacher_id) VALUES (?,?,?) RETURNING id",Long.class,key,"WS"+UUID.randomUUID().toString().substring(0,12),teacher);
  jdbc.update("INSERT INTO enroll(user_id,course_id) VALUES (?,?)",owner,course);
  jdbc.update("INSERT INTO class_member(class_id,user_id,role) VALUES (?,?,'STUDENT')",classroom,owner);
  jdbc.update("INSERT INTO class_member(class_id,user_id,role) VALUES (?,?,'TEACHER')",classroom,teacher);
 }
 @AfterEach void cleanup() {
  connections.forEach(Connection::close);
  revokedTokens.forEach(token -> redis.delete("jwt:blacklist:"+token));
  jdbc.update("DELETE FROM class_member WHERE class_id=?",classroom);
  jdbc.update("DELETE FROM classroom WHERE id=?",classroom);
  jdbc.update("DELETE FROM enroll WHERE course_id=?",course);
  jdbc.update("DELETE FROM course WHERE id=?",course);
  jdbc.update("DELETE FROM admin_user_status WHERE user_id IN (?,?,?,?)",owner,other,teacher,foreignTeacher);
  jdbc.update("DELETE FROM users WHERE id IN (?,?,?,?)",owner,other,teacher,foreignTeacher);
 }
 @Test void standardPersonalQueueDeliversOnlyToIntendedUser() throws Exception {
  Connection first=connect(access(owner,"STUDENT")), second=connect(access(other,"STUDENT"));
  var mine=first.subscribe("/user/queue/notifications");var theirs=second.subscribe("/user/queue/notifications");
  awaitSubscription(first); awaitSubscription(second);
  broker.convertAndSendToUser(String.valueOf(owner),"/queue/notifications","owned-synthetic-private");
  assertThat(mine.get(3,TimeUnit.SECONDS)).isEqualTo("owned-synthetic-private");
  assertThat(second.errors.isDone()).isFalse();
  org.assertj.core.api.Assertions.assertThatThrownBy(() -> theirs.get(300,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
  broker.convertAndSendToUser(String.valueOf(other),"/queue/notifications","other-synthetic-private");
  assertThat(theirs.get(3,TimeUnit.SECONDS)).isEqualTo("other-synthetic-private");
 }
 @Test void enrolledCourseAndMemberClassReceiveSyntheticMessages() throws Exception {
  Connection first=connect(access(owner,"STUDENT"));
  var courseMessage=first.subscribe("/topic/course/"+course);awaitSubscription(first);
  broker.convertAndSend("/topic/course/"+course,"owned-course");assertThat(courseMessage.get(3,TimeUnit.SECONDS)).isEqualTo("owned-course");
  var classMessage=first.subscribe("/topic/class/"+classroom);awaitSubscription(first);
  broker.convertAndSend("/topic/class/"+classroom,"owned-class");assertThat(classMessage.get(3,TimeUnit.SECONDS)).isEqualTo("owned-class");
 }
 @Test void ownerTeacherCourseAndClassMembershipRemainAllowed() throws Exception {
  Connection connection=connect(access(teacher,"TEACHER"));
  var courseMessage=connection.subscribe("/topic/course/"+course);awaitSubscription(connection);
  broker.convertAndSend("/topic/course/"+course,"owner-teacher-course");assertThat(courseMessage.get(3,TimeUnit.SECONDS)).isEqualTo("owner-teacher-course");
  var classMessage=connection.subscribe("/topic/class/"+classroom);awaitSubscription(connection);
  broker.convertAndSend("/topic/class/"+classroom,"member-teacher-class");assertThat(classMessage.get(3,TimeUnit.SECONDS)).isEqualTo("member-teacher-class");
  denied(access(foreignTeacher,"TEACHER"),"/topic/course/"+course);
 } @Test void otherUserCannotSubscribeToScopedTopics() throws Exception {
  denied(access(other,"STUDENT"),"/topic/course/"+course);
  denied(access(other,"STUDENT"),"/topic/class/"+classroom);
 }
 @Test void rawBrokerAliasesUnknownAndMalformedDestinationsAreDenied() throws Exception {
  for(String destination:List.of("/queue/notifications","/queue/notifications-userSynthetic", "/topic/unlisted", "/topic/course/"+course+"/extra", "/topic/class/"+classroom+"/extra", "/user/"+owner+"/queue/notifications", "/user/"+other+"/queue/notifications")) denied(access(owner,"STUDENT"),destination);
 }
 @Test void clientCannotPublishToBroker() throws Exception {
  Connection connection=connect(access(owner,"STUDENT"));
  connection.session.send("/topic/owned-synthetic-"+UUID.randomUUID(),"not-a-server-notification");
  assertThat(connection.errors.get(3,TimeUnit.SECONDS)).isNotBlank();
 }
 @Test void refreshAndRevokedAccessTokensCannotConnect() throws Exception {
  var pair=pair(owner,"STUDENT");assertConnectDenied(pair.refreshToken());
  revoke(pair.accessToken());assertConnectDenied(pair.accessToken());
 }
 @Test void revocationAfterConnectRejectsNextSubscription() throws Exception {
  String token=access(owner,"STUDENT");Connection connection=connect(token);revoke(token);
  connection.subscribe("/topic/global");assertThat(connection.errors.get(3,TimeUnit.SECONDS)).isNotBlank();
 }
 @Test void alreadySubscribedRevokedSessionReceivesNoMorePrivatePayload() throws Exception {
  String token=access(owner,"STUDENT");Connection connection=connect(token);
  var message=connection.subscribe("/user/queue/notifications");awaitSubscription(connection);revoke(token);
  broker.convertAndSendToUser(String.valueOf(owner),"/queue/notifications","must-not-reach-revoked-session");
  org.assertj.core.api.Assertions.assertThatThrownBy(() -> message.get(500,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
 }
 @Test void removedEnrollmentAndMembershipStopExistingTopicDelivery() throws Exception {
  Connection connection=connect(access(owner,"STUDENT"));
  var courseMessage=connection.subscribe("/topic/course/"+course);awaitSubscription(connection);
  var classMessage=connection.subscribe("/topic/class/"+classroom);awaitSubscription(connection);
  jdbc.update("DELETE FROM enroll WHERE user_id=? AND course_id=?",owner,course);
  jdbc.update("DELETE FROM class_member WHERE user_id=? AND class_id=?",owner,classroom);
  broker.convertAndSend("/topic/course/"+course,"must-not-reach-unenrolled-session");
  broker.convertAndSend("/topic/class/"+classroom,"must-not-reach-removed-member");
  org.assertj.core.api.Assertions.assertThatThrownBy(() -> courseMessage.get(500,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
  org.assertj.core.api.Assertions.assertThatThrownBy(() -> classMessage.get(500,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
 }
 @Test void accountDisableStopsExistingPersonalQueueDelivery() throws Exception {
  Connection connection=connect(access(owner,"STUDENT"));
  var message=connection.subscribe("/user/queue/notifications");awaitSubscription(connection);
  accountStatus.saveStatus(owner,false);
  broker.convertAndSendToUser(String.valueOf(owner),"/queue/notifications","must-not-reach-disabled-account");
  org.assertj.core.api.Assertions.assertThatThrownBy(() -> message.get(500,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
 } @Test void disabledAccountCannotConnect() throws Exception {
  String token=access(owner,"STUDENT");jdbc.update("INSERT INTO admin_user_status(user_id,enabled) VALUES (?,false)",owner);
  assertConnectDenied(token);
 }
 private void revoke(String token){tokens.blacklist(token);revokedTokens.add(token);}
 private TokenService.TokenPair pair(long id,String role){User user=new User();user.setId(id);user.setRole(role);return tokens.generateTokenPair(user);}
 private String access(long id,String role){return pair(id,role).accessToken();}
 private long user(String name,String role){return jdbc.queryForObject("INSERT INTO users(username,role) VALUES (?,?) RETURNING id",Long.class,name,role);}
 private Connection connect(String token)throws Exception {Connection connection=new Connection(token);connections.add(connection);connection.connected.get(5,TimeUnit.SECONDS);return connection;}
 private void denied(String token,String destination)throws Exception{Connection connection=connect(token);connection.subscribe(destination);assertThat(connection.errors.get(3,TimeUnit.SECONDS)).isNotBlank();connection.close();}
 private void assertConnectDenied(String token)throws Exception{Connection connection=new Connection(token);connections.add(connection);assertThat(connection.errors.get(3,TimeUnit.SECONDS)).isNotBlank();assertThat(connection.connected.isDone()).isFalse();}
 private void awaitSubscription(Connection connection)throws Exception{
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
  while(System.nanoTime()<deadline){
   if(connection.errors.isDone())throw new AssertionError("Expected allowed subscription was rejected");
   var registeredUser=registry.getUser(connection.userId);
   boolean ready=registeredUser!=null&&registeredUser.getSessions().stream()
    .anyMatch(session->session.getSubscriptions().size()>=connection.subscriptionCount);
   if(ready)return;
   TimeUnit.MILLISECONDS.sleep(10);
  }
  throw new AssertionError("Broker did not register allowed subscription");
 }
 private class Connection implements AutoCloseable {
  final CompletableFuture<StompSession> connected=new CompletableFuture<>();
  final CompletableFuture<String> errors=new CompletableFuture<>();
  final ThreadPoolTaskScheduler scheduler=new ThreadPoolTaskScheduler();
  final WebSocketStompClient client;final String userId;StompSession session;int subscriptionCount;
  Connection(String token){
   userId=jwt.parseToken(token).getSubject();
   scheduler.setPoolSize(1);scheduler.initialize();
   client=new WebSocketStompClient(new SockJsClient(List.of(new WebSocketTransport(new StandardWebSocketClient()))));
   client.setMessageConverter(new StringMessageConverter());client.setTaskScheduler(scheduler);client.setDefaultHeartbeat(new long[]{0,0});
   StompHeaders headers=new StompHeaders();headers.add("Authorization","Bearer "+token);
   client.connectAsync("http://127.0.0.1:"+port+"/ws",new WebSocketHttpHeaders(),headers,new StompSessionHandlerAdapter(){
    @Override public void afterConnected(StompSession value,StompHeaders headers){session=value;connected.complete(value);}
    @Override public Type getPayloadType(StompHeaders headers){return String.class;}
    @Override public void handleFrame(StompHeaders headers,Object payload){errors.complete(String.valueOf(payload));}
    @Override public void handleTransportError(StompSession value,Throwable exception){/* Only a real STOMP ERROR proves authentication rejection. */}
   });
  }
  CompletableFuture<String> subscribe(String destination){subscriptionCount++;CompletableFuture<String> received=new CompletableFuture<>();session.subscribe(destination,new StompFrameHandler(){public Type getPayloadType(StompHeaders headers){return String.class;}public void handleFrame(StompHeaders headers,Object payload){received.complete(String.valueOf(payload));}});return received;}
  @Override public void close(){try{if(session!=null&&session.isConnected())session.disconnect();}catch(Exception ignored){}client.stop();scheduler.shutdown();}
 }
}
