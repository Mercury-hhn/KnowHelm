package com.example.learning.modules.cms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.cms.entity.CommentLike;
import org.apache.ibatis.annotations.Mapper;

/**
 * 评论点赞 Mapper。
 */
@Mapper
public interface CommentLikeMapper extends BaseMapper<CommentLike> {
}
