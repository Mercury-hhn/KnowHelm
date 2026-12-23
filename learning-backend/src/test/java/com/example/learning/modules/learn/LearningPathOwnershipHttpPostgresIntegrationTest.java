package com.example.learning.modules.learn;

import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"server.address=127.0.0.1","spring.main.allow-bean-definition-overriding=false"})
@ActiveProfiles("test")
class LearningPathOwnershipHttpPostgresIntegrationTest {
 @MockBean ChatModel chatModel;
 @Autowired JdbcTemplate jdbc; @Autowired TokenService tokens; @Autowired ObjectMapper json; @LocalServerPort int port;
 private final HttpClient client=HttpClient.newHttpClient();
 private long owner,other,course,foreignCourse,section,foreignSection,path;
 @BeforeEach void fixture(){String prefix="path_scope_"+UUID.randomUUID();owner=user(prefix+"owner");other=user(prefix+"other");course=course(prefix+"own");foreignCourse=course(prefix+"foreign");section=section(course);foreignSection=section(foreignCourse);
 jdbc.update("INSERT INTO enroll(user_id,course_id) VALUES (?,?)",owner,course);
 path=jdbc.queryForObject("INSERT INTO learning_path(user_id,course_id,path_type,path_data,total_points,completed_points,status) VALUES (?,?,'CUSTOM',?::jsonb,1,0,'ACTIVE') RETURNING id",Long.class,owner,course,"[{\"sectionId\":"+section+",\"title\":\"Synthetic private node\",\"type\":\"section\"}]");
 jdbc.update("INSERT INTO learning_path_progress(path_id,section_id,status,version) VALUES (?,?,'PENDING',0)",path,section);}
 @AfterEach void cleanup(){jdbc.update("DELETE FROM knowledge_entity WHERE course_id IN (?,?)",course,foreignCourse);jdbc.update("DELETE FROM learning_path WHERE user_id IN (?,?)",owner,other);jdbc.update("DELETE FROM enroll WHERE course_id IN (?,?)",course,foreignCourse);jdbc.update("DELETE FROM section WHERE course_id IN (?,?)",course,foreignCourse);jdbc.update("DELETE FROM course WHERE id IN (?,?)",course,foreignCourse);jdbc.update("DELETE FROM user_profile WHERE user_id IN (?,?)",owner,other);jdbc.update("DELETE FROM users WHERE id IN (?,?)",owner,other);}
 @Test void anotherUserCannotReadOrModifyPrivatePath()throws Exception{
  for(int i=0;i<2;i++){assertThat(request(other,"GET","/api/learning-paths/"+path,null).statusCode()).isEqualTo(403);assertThat(request(other,"PUT","/api/learning-paths/"+path+"/progress","{\"sectionId\":"+section+",\"status\":\"COMPLETED\",\"score\":99}").statusCode()).isEqualTo(403);}
  assertThat(jdbc.queryForObject("SELECT status FROM learning_path_progress WHERE path_id=?",String.class,path)).isEqualTo("PENDING");assertThat(jdbc.queryForObject("SELECT completed_points FROM learning_path WHERE id=?",Integer.class,path)).isZero();}
 @Test void ownerReadAndProgressContractStillWorks()throws Exception{
  assertThat(body(request(owner,"GET","/api/learning-paths/"+path,null)).path("data").path("path").path("userId").asLong()).isEqualTo(owner);
  assertThat(body(request(owner,"PUT","/api/learning-paths/"+path+"/progress","{\"sectionId\":"+section+",\"status\":\"COMPLETED\",\"score\":93}")).path("code").asInt()).isZero();
  assertThat(jdbc.queryForObject("SELECT status FROM learning_path_progress WHERE path_id=?",String.class,path)).isEqualTo("COMPLETED");}
 @Test void unEnrolledCourseReadDoesNotCreatePathOrProfile()throws Exception{
  assertThat(request(other,"GET","/api/learning-paths/course/"+foreignCourse,null).statusCode()).isEqualTo(403);
  assertThat(jdbc.queryForObject("SELECT count(*) FROM learning_path WHERE user_id=?",Long.class,other)).isZero();assertThat(jdbc.queryForObject("SELECT count(*) FROM user_profile WHERE user_id=?",Long.class,other)).isZero();}
 @Test void ownerCannotAttachAnotherCoursesSection()throws Exception{
  String before=jdbc.queryForObject("SELECT path_data::text FROM learning_path WHERE id=?",String.class,path);
  JsonNode result=body(request(owner,"PATCH","/api/learning-paths/"+path+"/nodes","{\"nodes\":[{\"sectionId\":"+foreignSection+",\"title\":\"Foreign synthetic\"}]}"));
  assertThat(result.path("code").asInt()).isEqualTo(400);assertThat(jdbc.queryForObject("SELECT path_data::text FROM learning_path WHERE id=?",String.class,path)).isEqualTo(before);}
 @Test void graphReturnsOneLinkForOneStoredRelation()throws Exception{
  long first=jdbc.queryForObject("INSERT INTO knowledge_entity(course_id,name,type) VALUES (?,'Synthetic first','CONCEPT') RETURNING id",Long.class,course);
  long second=jdbc.queryForObject("INSERT INTO knowledge_entity(course_id,name,type) VALUES (?,'Synthetic second','SKILL') RETURNING id",Long.class,course);
  jdbc.update("INSERT INTO knowledge_relation(source_id,target_id,relation_type) VALUES (?,?,'REQUIRES')",first,second);
  for(int i=0;i<2;i++){JsonNode graph=body(request(owner,"GET","/api/knowledge-graph/data?courseId="+course,null)).path("data");assertThat(graph.path("nodes").size()).isEqualTo(2);assertThat(graph.path("links").size()).isEqualTo(1);}
 }
 private JsonNode body(HttpResponse<String> response)throws Exception{assertThat(response.statusCode()).isEqualTo(200);return json.readTree(response.body());}
 private HttpResponse<String> request(long actor,String method,String endpoint,String body)throws Exception{User user=new User();user.setId(actor);user.setRole("STUDENT");return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+endpoint)).timeout(Duration.ofSeconds(15)).header("Authorization","Bearer "+tokens.generateTokenPair(user).accessToken()).header("Content-Type","application/json").method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());}
 private long user(String name){return jdbc.queryForObject("INSERT INTO users(username,role) VALUES (?,'STUDENT') RETURNING id",Long.class,name);}
 private long course(String name){return jdbc.queryForObject("INSERT INTO course(title,status) VALUES (?,1) RETURNING id",Long.class,name);}
 private long section(long courseId){return jdbc.queryForObject("INSERT INTO section(course_id,title,sort) VALUES (?,'Synthetic scope section',1) RETURNING id",Long.class,courseId);}
}
