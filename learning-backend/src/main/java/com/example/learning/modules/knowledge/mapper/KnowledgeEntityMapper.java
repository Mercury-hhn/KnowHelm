package com.example.learning.modules.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.knowledge.entity.KnowledgeEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface KnowledgeEntityMapper extends BaseMapper<KnowledgeEntity> {

    /** Use the database's V7 LOWER(name) identity and a fixed order before taking any entity row locks. */
    @Select("""
        <script>
        SELECT ordinal FROM (VALUES
          <foreach collection="names" item="name" index="ordinal" separator=",">
            (CAST(#{ordinal} AS INTEGER), LOWER(CAST(#{name} AS TEXT)))
          </foreach>
        ) AS submitted(ordinal, identity_name)
        ORDER BY identity_name COLLATE "C", ordinal
        </script>
        """)
    List<Integer> orderSaveIndices(@Param("names") List<String> names);


    /**
     * The graph save path updates existing scoped entities. A concurrent insert must
     * use the same V7 identity and return that entity's ID rather than abort its transaction.
     * Keep the existing name, scope, creation time and graph references on conflict.
     */
    @Insert("""
        INSERT INTO knowledge_entity (
            course_id, section_id, resource_id, name, type, description, importance, created_at, updated_at
        ) VALUES (
            #{courseId}, #{sectionId}, #{resourceId}, #{name}, #{type}, #{description}, #{importance}, #{createdAt}, #{updatedAt}
        )
        ON CONFLICT (course_id, (COALESCE(section_id, -1)), (COALESCE(resource_id, -1)), (LOWER(name)))
        DO UPDATE SET type = EXCLUDED.type,
                      description = EXCLUDED.description,
                      importance = EXCLUDED.importance,
                      updated_at = EXCLUDED.updated_at
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int upsertScopedEntity(KnowledgeEntity entity);

    @Select("SELECT * FROM knowledge_entity WHERE course_id = #{courseId} ORDER BY importance DESC")
    List<KnowledgeEntity> findByCourseId(@Param("courseId") Long courseId);

    @Select("SELECT course_id FROM knowledge_entity WHERE id = #{entityId} LIMIT 1")
    Long findCourseIdById(@Param("entityId") Long entityId);

    @Select("SELECT * FROM knowledge_entity WHERE course_id = #{courseId} AND type = #{type}")
    List<KnowledgeEntity> findByCourseIdAndType(@Param("courseId") Long courseId, @Param("type") String type);

    @Select("""
        SELECT * FROM knowledge_entity
        WHERE course_id = #{courseId}
          AND LOWER(name) = LOWER(#{name})
          AND COALESCE(section_id, -1) = COALESCE(#{sectionId}, -1)
          AND COALESCE(resource_id, -1) = COALESCE(#{resourceId}, -1)
        LIMIT 1
        """)
    KnowledgeEntity findByScopeAndName(@Param("courseId") Long courseId,
                                       @Param("sectionId") Long sectionId,
                                       @Param("resourceId") Long resourceId,
                                       @Param("name") String name);

    @Select("""
        SELECT * FROM knowledge_entity
        WHERE course_id = #{courseId}
          AND (
            name ILIKE CONCAT('%', #{keyword}, '%')
            OR COALESCE(description, '') ILIKE CONCAT('%', #{keyword}, '%')
            OR COALESCE(type, '') ILIKE CONCAT('%', #{keyword}, '%')
          )
        ORDER BY importance DESC, updated_at DESC, id DESC
        """)
    List<KnowledgeEntity> searchByKeyword(@Param("courseId") Long courseId, @Param("keyword") String keyword);

    @Select("""
        SELECT * FROM knowledge_entity
        WHERE course_id = #{courseId}
          AND embedding_vector IS NOT NULL
        ORDER BY embedding_vector <-> CAST(#{queryVector} AS vector)
        LIMIT #{limit}
        """)
    List<KnowledgeEntity> searchByEmbedding(@Param("courseId") Long courseId,
                                            @Param("queryVector") String queryVector,
                                            @Param("limit") int limit);

    @Update("""
        UPDATE knowledge_entity
        SET embedding = #{embedding},
            embedding_vector = CAST(#{embeddingVector} AS vector),
            updated_at = NOW()
        WHERE id = #{id}
        """)
    int updateEmbedding(@Param("id") Long id,
                        @Param("embedding") String embedding,
                        @Param("embeddingVector") String embeddingVector);

    @Update("""
        UPDATE knowledge_entity
        SET embedding = #{embedding},
            updated_at = NOW()
        WHERE id = #{id}
        """)
    int updateEmbeddingText(@Param("id") Long id,
                            @Param("embedding") String embedding);

    @Update("""
        UPDATE knowledge_entity
        SET type = #{type},
            description = #{description},
            importance = #{importance},
            updated_at = NOW()
        WHERE id = #{id}
        """)
    int updateCoreFields(@Param("id") Long id,
                         @Param("type") String type,
                         @Param("description") String description,
                         @Param("importance") Integer importance);
}
