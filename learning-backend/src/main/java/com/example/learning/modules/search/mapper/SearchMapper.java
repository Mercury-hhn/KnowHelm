package com.example.learning.modules.search.mapper;

import com.example.learning.modules.search.model.SearchResult;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SearchMapper {
    @Select("""
        SELECT c.id, 'course' AS type, c.title,
               LEFT(COALESCE(c.description, ''), 160) AS description, c.id AS course_id
          FROM course c
         WHERE (c.status = 1 OR #{admin} OR (#{teacher} AND c.teacher_id = #{userId}))
           AND (c.title ILIKE #{pattern} ESCAPE '!' OR c.description ILIKE #{pattern} ESCAPE '!')
         ORDER BY c.created_at DESC, c.id DESC
         LIMIT #{limit}
        """)
    List<SearchResult> courses(@Param("userId") Long userId, @Param("admin") boolean admin,
                               @Param("teacher") boolean teacher, @Param("pattern") String pattern,
                               @Param("limit") int limit);

    @Select("""
        SELECT a.id, 'assignment' AS type, a.title,
               LEFT(COALESCE(a.description, ''), 160) AS description, a.course_id
          FROM assignment a
          JOIN course c ON c.id = a.course_id
         WHERE (#{admin} OR (#{teacher} AND c.teacher_id = #{userId})
                OR (#{student} AND (
                    (a.class_id IS NOT NULL AND EXISTS (
                        SELECT 1 FROM class_member m WHERE m.class_id = a.class_id AND m.user_id = #{userId}))
                    OR (a.class_id IS NULL AND EXISTS (
                        SELECT 1 FROM enroll e WHERE e.course_id = a.course_id AND e.user_id = #{userId})))))
           AND (a.title ILIKE #{pattern} ESCAPE '!' OR a.description ILIKE #{pattern} ESCAPE '!')
         ORDER BY a.created_at DESC, a.id DESC
         LIMIT #{limit}
        """)
    List<SearchResult> assignments(@Param("userId") Long userId, @Param("admin") boolean admin,
                                   @Param("teacher") boolean teacher, @Param("student") boolean student,
                                   @Param("pattern") String pattern, @Param("limit") int limit);

    @Select("""
        SELECT m.id, 'discussion' AS type, c.title,
               LEFT(m.content, 160) AS description, m.course_id
          FROM comment m
          JOIN course c ON c.id = m.course_id
         WHERE (c.status = 1 OR #{admin} OR (#{teacher} AND c.teacher_id = #{userId}))
           AND m.content ILIKE #{pattern} ESCAPE '!'
         ORDER BY m.created_at DESC, m.id DESC
         LIMIT #{limit}
        """)
    List<SearchResult> discussions(@Param("userId") Long userId, @Param("admin") boolean admin,
                                   @Param("teacher") boolean teacher, @Param("pattern") String pattern,
                                   @Param("limit") int limit);

    @Select("""
        SELECT s.id, 'assistant_session' AS type, s.title,
               COALESCE(
                   (SELECT LEFT(msg.content, 160)
                      FROM ai_assistant_message msg
                     WHERE msg.session_id = s.id
                     ORDER BY msg.created_at DESC, msg.id DESC
                     LIMIT 1),
                   '学习助手对话'
               ) AS description,
               s.course_id
          FROM ai_assistant_session s
         WHERE s.user_id = #{userId}
           AND s.deleted_at IS NULL
           AND (
               s.title ILIKE #{pattern} ESCAPE '!'
               OR EXISTS (
                   SELECT 1 FROM ai_assistant_message msg
                    WHERE msg.session_id = s.id
                      AND msg.content ILIKE #{pattern} ESCAPE '!'
               )
           )
         ORDER BY s.updated_at DESC, s.id DESC
         LIMIT #{limit}
        """)
    List<SearchResult> assistantSessions(@Param("userId") Long userId,
                                         @Param("pattern") String pattern,
                                         @Param("limit") int limit);

    @Select("""
        SELECT a.id, 'saved_asset' AS type, a.title,
               LEFT(COALESCE(a.selected_text, a.kind, ''), 160) AS description,
               a.course_id
          FROM ai_assistant_saved_asset a
         WHERE a.user_id = #{userId}
           AND a.deleted_at IS NULL
           AND (
               a.title ILIKE #{pattern} ESCAPE '!'
               OR COALESCE(a.selected_text, '') ILIKE #{pattern} ESCAPE '!'
           )
         ORDER BY a.updated_at DESC, a.id DESC
         LIMIT #{limit}
        """)
    List<SearchResult> savedAssets(@Param("userId") Long userId,
                                   @Param("pattern") String pattern,
                                   @Param("limit") int limit);
}
