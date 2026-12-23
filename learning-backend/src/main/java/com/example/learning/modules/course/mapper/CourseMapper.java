package com.example.learning.modules.course.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.course.entity.Course;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;

/**
 * 课程 Mapper，提供基础 CRUD。
 */
@Mapper
public interface CourseMapper extends BaseMapper<Course> {
    String COURSE_FIELDS = "c.id,c.title,c.description,c.cover,c.tags,c.teacher_id,c.status,c.view_count,c.created_at, "
        + "(SELECT COUNT(*) FROM enroll ec WHERE ec.course_id=c.id) AS enroll_count, "
        + "COALESCE(NULLIF(TRIM(t.nickname), ''), NULLIF(TRIM(t.username), '')) AS teacher_name ";
    String CATALOG_FILTER = " FROM course c LEFT JOIN users t ON t.id=c.teacher_id WHERE c.status=1 "
        + "<if test='kw != null and !kw.isBlank()'> AND (strpos(lower(c.title),lower(#{kw})) > 0 "
        + "OR strpos(lower(c.description),lower(#{kw})) > 0 "
        + "OR strpos(lower(COALESCE(NULLIF(TRIM(t.nickname), ''), NULLIF(TRIM(t.username), ''))),lower(#{kw})) > 0) </if>"
        + "<if test='tag != null and !tag.isBlank()'> AND c.tags LIKE CONCAT('%',#{tag},'%') </if>";

    @Select("<script>SELECT COUNT(*) " + CATALOG_FILTER + "</script>")
    long countPublishedCatalog(@Param("kw") String kw, @Param("tag") String tag);

    @Select("<script>SELECT " + COURSE_FIELDS + CATALOG_FILTER
        + "<choose><when test='hot'> ORDER BY enroll_count DESC,c.view_count DESC,c.id DESC </when>"
        + "<otherwise> ORDER BY c.created_at DESC,c.id DESC </otherwise></choose>"
        + " LIMIT #{size} OFFSET #{offset}</script>")
    java.util.List<Course> selectPublishedCatalog(@Param("kw") String kw, @Param("tag") String tag,
        @Param("hot") boolean hot, @Param("size") long size, @Param("offset") long offset);

    @Select("SELECT * FROM course WHERE id = #{id} FOR UPDATE")
    Course selectForUpdate(@Param("id") Long id);

    /**
     * 查询用户已选的课程列表
     */
    @Select("SELECT " + COURSE_FIELDS + " FROM course c LEFT JOIN users t ON t.id=c.teacher_id " +
            "INNER JOIN enroll e ON c.id = e.course_id " +
            "WHERE e.user_id = #{userId} " +
            "ORDER BY e.created_at DESC,c.id DESC")
    java.util.List<Course> selectEnrolledCoursesByUserId(@Param("userId") Long userId);

    /**
     * 查询用户最近访问的课程
     */
    @Select("SELECT c.id, c.title, c.cover, c.created_at, (SELECT COUNT(*) FROM enroll ec WHERE ec.course_id = c.id) AS enroll_count, COALESCE(NULLIF(TRIM(t.nickname), ''), NULLIF(TRIM(t.username), '')) AS teacher_name FROM course c " +
            "INNER JOIN enroll e ON c.id = e.course_id " +
            "LEFT JOIN users t ON t.id = c.teacher_id " +
            "WHERE e.user_id = #{userId} " +
            "ORDER BY COALESCE((SELECT MAX(p.last_learn_at) " +
            "                  FROM progress p " +
            "                 WHERE p.user_id = e.user_id AND p.course_id = e.course_id), " +
            "                 e.created_at) DESC, e.created_at DESC, c.id DESC " +
            "LIMIT #{limit}")
    java.util.List<Course> selectRecentlyAccessedByUserId(@Param("userId") Long userId, @Param("limit") int limit);
}
