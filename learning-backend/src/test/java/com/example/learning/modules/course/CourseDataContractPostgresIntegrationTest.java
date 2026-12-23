package com.example.learning.modules.course;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.config.RedisCacheConfig;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real PostgreSQL/MockMvc contracts, no socket or process-restart claims. */
class CourseDataContractPostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired CourseService courses;
    @Autowired CacheManager caches;
    String key,teacherName;
    long teacher,one,two,a,b,c,draft,s1,s2;

    @BeforeEach void fixture() {
        key="course_contract_"+UUID.randomUUID();teacherName="Instructor "+UUID.randomUUID();
        teacher=user(key+"_teacher","TEACHER",teacherName);
        one=user(key+"_one","STUDENT","One");two=user(key+"_two","STUDENT","Two");
        a=course("Title "+key,"Other",1,9999,9);
        b=course("Description match",key+" narrative",1,8888,8);
        c=course("Third","Other",1,7777,7);
        draft=course("Draft "+key,key,0,99999,999);
        s1=section(a);s2=section(a);
    }

    @AfterEach void cleanup() {
        jdbc.update("DELETE FROM course WHERE teacher_id=?",teacher);
        jdbc.update("DELETE FROM users WHERE id IN (?,?,?)",teacher,one,two);
        caches.getCache(RedisCacheConfig.CACHE_COURSES).clear();
    }

    @Test void actualEnrollmentsDriveCountsHotSortDuplicateAndWithdrawalWithoutStaleCache() throws Exception {
        // Stored counters intentionally lie. Actual enroll rows must win everywhere.
        action(one,post("/api/enroll/{id}",b));action(two,post("/api/enroll/{id}",b));
        action(one,post("/api/enroll/{id}",b));action(one,post("/api/enroll/{id}",a));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM enroll WHERE course_id=?",Long.class,b)).isEqualTo(2);
        JsonNode hot=catalog(null,"hot",1,1);
        assertThat(hot.path("total").asLong()).isEqualTo(3);
        assertThat(hot.path("records").get(0).path("id").asLong()).isEqualTo(b);
        assertThat(hot.path("records").get(0).path("enrollCount").asInt()).isEqualTo(2);
        assertThat(catalog(null,"hot",2,1).path("records").get(0).path("id").asLong()).isEqualTo(a);
        Course sentinel=new Course();sentinel.setId(-999L);sentinel.setEnrollCount(-1);
        Page<Course> stale=new Page<>(1,100,1);stale.setRecords(List.of(sentinel));
        caches.getCache(RedisCacheConfig.CACHE_COURSES).put("list:hot:p1:s100",stale);
        assertThat(courses.queryCourses(null,null,"hot",1,100).getRecords()).noneMatch(row->row.getId()==-999L);
        action(two,delete("/api/enroll/{id}",b));action(two,delete("/api/enroll/{id}",b));
        JsonNode after=catalog(null,"hot",1,3);
        assertThat(after.path("records").get(0).path("id").asLong()).isEqualTo(a); // tied count1, view9 > 8
        assertThat(find(after.path("records"),b).path("enrollCount").asInt()).isEqualTo(1);
        assertThat(find(enrollments(two),b).isMissingNode()).isTrue();
        var current=courses.queryCourses(null,null,"hot",1,100).getRecords().stream().filter(row->row.getId()==b).findFirst().orElseThrow();
        assertThat(current.getEnrollCount()).isEqualTo(1);
        JsonNode stats=read(one,"/api/stats/course/"+b);
        assertThat(stats.path("enrollCount").asInt()).isEqualTo(1);
    }

    @Test void enrollmentProgressUsesOnlyPrincipalAcrossAllCurrentSectionsAndNoSectionsIsNull() throws Exception {
        for(long id:List.of(one,two)) {action(id,post("/api/enroll/{id}",a));action(id,post("/api/enroll/{id}",b));}
        progress(one,s1,100);progress(two,s1,20);progress(two,s2,40);
        // Arbitrary query userId must not substitute the authenticated principal.
        JsonNode first=read(one,"/api/enrollments?userId="+two);
        assertThat(find(first,a).path("progress").asDouble()).isEqualTo(50);
        assertThat(find(enrollments(two),a).path("progress").asDouble()).isEqualTo(30);
        assertThat(find(first,b).path("progress").isNull()).isTrue();
        assertThat(find(first,c).isMissingNode()).isTrue();
        JsonNode card=find(first,a);
        assertThat(card.path("title").asText()).isEqualTo("Title "+key);
        assertThat(card.path("teacherName").asText()).isEqualTo(teacherName);
        assertThat(card.path("teacherId").asLong()).isEqualTo(teacher);
        assertThat(card.path("enrollCount").asInt()).isEqualTo(2);
        progress(one,s2,100);
        assertThat(find(enrollments(one),a).path("progress").asDouble()).isEqualTo(100);
        action(one,delete("/api/enroll/{id}",a));
        assertThat(find(enrollments(one),a).isMissingNode()).isTrue(); // leftover progress cannot expose enrollment
        assertThat(find(enrollments(two),a).path("progress").asDouble()).isEqualTo(30);
        // An explicit unknown/corrupt value is not an invented zero.
        jdbc.update("UPDATE progress SET progress=NULL WHERE user_id=? AND section_id=?",two,s1);
        assertThat(find(enrollments(two),a).path("progress").isNull()).isTrue();
    }

    @Test void boundKeywordMatchesActualTitleDescriptionAndTeacherWithIdenticalPagedTotals() throws Exception {
        JsonNode keyword=catalog(key,null,1,1);
        assertThat(keyword.path("total").asLong()).isEqualTo(2);
        assertThat(keyword.path("records").get(0).path("id").asLong()).isEqualTo(b);
        assertThat(catalog(key,null,2,1).path("records").get(0).path("id").asLong()).isEqualTo(a);
        JsonNode teacherMatches=catalog(teacherName,null,1,2);
        assertThat(teacherMatches.path("total").asLong()).isEqualTo(3);
        assertThat(teacherMatches.path("records").size()).isEqualTo(2);
        assertThat(catalog(teacherName,null,2,2).path("records").get(0).path("id").asLong()).isEqualTo(a);
        for(JsonNode row:teacherMatches.path("records"))assertThat(row.path("teacherName").asText()).isEqualTo(teacherName);
        assertThat(catalog(key+"' OR 1=1 --",null,1,2).path("total").asLong()).isZero();
        jdbc.update("UPDATE users SET nickname=' ' WHERE id=?",teacher);
        JsonNode fallback=catalog(key+"_teacher",null,1,3);
        assertThat(fallback.path("total").asLong()).isEqualTo(3);
        assertThat(fallback.path("records").get(0).path("teacherName").asText()).isEqualTo(key+"_teacher");
    }

    @Test void keywordIsCaseInsensitiveForTitleDescriptionAndTeacher() throws Exception {
        jdbc.update("UPDATE course SET title='Title MiXeD Needle' WHERE id=?",a);
        jdbc.update("UPDATE course SET description='Description mIxEd NeEdLe' WHERE id=?",b);
        assertKeywordPages("mixed NEEDLE",List.of(b,a));
        jdbc.update("UPDATE users SET nickname='Teacher MIXed nEEdle' WHERE id=?",teacher);
        assertKeywordPages("miXED needLE",List.of(c,b,a));
    }

    @Test void percentAndUnderscoreAreLiteralSubstringsForEveryKeywordField() throws Exception {
        for(String symbol:List.of("%","_")) {
            jdbc.update("UPDATE users SET nickname='Plain Teacher' WHERE id=?",teacher);
            jdbc.update("UPDATE course SET title=?,description='Plain description' WHERE id=?","Title "+symbol+" literal",a);
            jdbc.update("UPDATE course SET title='Plain title',description=? WHERE id=?","Description "+symbol+" literal",b);
            assertKeywordPages(symbol,List.of(b,a));
            jdbc.update("UPDATE users SET nickname=? WHERE id=?","Teacher "+symbol+" literal",teacher);
            assertKeywordPages(symbol,List.of(c,b,a));
        }
    }

    private void assertKeywordPages(String keyword,List<Long> expected) throws Exception {
        for(int index=0;index<expected.size();index++) {
            JsonNode page=catalog(keyword,null,index+1,1);
            assertThat(page.path("total").asLong()).isEqualTo(expected.size());
            assertThat(page.path("records").size()).isEqualTo(1);
            assertThat(page.path("records").get(0).path("id").asLong()).isEqualTo(expected.get(index));
        }
        JsonNode beyond=catalog(keyword,null,expected.size()+1,1);
        assertThat(beyond.path("total").asLong()).isEqualTo(expected.size());
        assertThat(beyond.path("records").isEmpty()).isTrue();
    }

    private JsonNode catalog(String kw,String sort,int page,int size) throws Exception {
        var req=get("/api/courses").param("tag",key).param("page",""+page).param("size",""+size);
        if(kw!=null)req.param("kw",kw);if(sort!=null)req.param("sort",sort);
        return request(one,req);
    }
    private JsonNode enrollments(long id)throws Exception{return read(id,"/api/enrollments");}
    private JsonNode read(long id,String path)throws Exception{return request(id,get(path));}
    private void action(long id,org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req)throws Exception{request(id,req);}
    private JsonNode request(long id,org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req)throws Exception{
        User user=new User();user.setId(id);user.setRole("STUDENT");
        var result=mockMvc.perform(req.header("Authorization","Bearer "+tokens.generateTokenPair(user).accessToken()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0)).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }
    private void progress(long id,long section,int amount)throws Exception{
        action(id,put("/api/progress").contentType("application/json").content("{\"courseId\":"+a+",\"sectionId\":"+section+",\"progress\":"+amount+"}"));
    }
    private JsonNode find(JsonNode rows,long id){for(JsonNode row:rows)if(row.path("id").asLong()==id)return row;return com.fasterxml.jackson.databind.node.MissingNode.getInstance();}
    private long user(String name,String role,String nickname){return jdbc.queryForObject("INSERT INTO users(username,email,role,nickname) VALUES(?,?,?,?) RETURNING id",Long.class,name,name+"@example.invalid",role,nickname);}
    private long course(String title,String description,int status,int counter,int views){return jdbc.queryForObject("INSERT INTO course(title,description,tags,status,teacher_id,enroll_count,view_count,created_at) VALUES(?,?,?,?,?,?,?,'2026-01-02 03:04:05') RETURNING id",Long.class,title,description,key,status,teacher,counter,views);}
    private long section(long course){return jdbc.queryForObject("INSERT INTO section(course_id,title,sort) VALUES(?,'Contract section',1) RETURNING id",Long.class,course);}
}
