package com.example.learning.ai;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AssistantSessionMapper extends BaseMapper<AssistantSession> {
    @Select("SELECT * FROM ai_assistant_session WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    AssistantSession lockOwned(@Param("id") Long id, @Param("userId") Long userId);

    @Select("SELECT * FROM ai_assistant_session WHERE id = #{id} AND user_id = #{userId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    AssistantSession lockOwnedAny(@Param("id") Long id, @Param("userId") Long userId);

    @Select("SELECT * FROM ai_assistant_session WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL FOR SHARE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    AssistantSession lockUsageAnchor(@Param("id") Long id, @Param("userId") Long userId);
}
