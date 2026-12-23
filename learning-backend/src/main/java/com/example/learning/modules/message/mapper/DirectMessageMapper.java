package com.example.learning.modules.message.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.message.entity.DirectMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DirectMessageMapper extends BaseMapper<DirectMessage> {

    @Select("""
        SELECT DISTINCT CASE
            WHEN sender_id = #{userId} THEN receiver_id
            ELSE sender_id
        END AS peer_id
        FROM direct_message
        WHERE sender_id = #{userId} OR receiver_id = #{userId}
        ORDER BY peer_id
        """)
    List<Long> listConversationPeerIds(@Param("userId") Long userId);

    @Select("""
        SELECT * FROM direct_message
        WHERE (sender_id = #{userId} AND receiver_id = #{peerId})
           OR (sender_id = #{peerId} AND receiver_id = #{userId})
        ORDER BY created_at ASC, id ASC
        LIMIT #{size} OFFSET #{offset}
        """)
    List<DirectMessage> listConversation(@Param("userId") Long userId,
                                         @Param("peerId") Long peerId,
                                         @Param("size") int size,
                                         @Param("offset") long offset);

    @Select("""
        SELECT * FROM direct_message
        WHERE (sender_id = #{userId} AND receiver_id = #{peerId})
           OR (sender_id = #{peerId} AND receiver_id = #{userId})
        ORDER BY created_at DESC, id DESC
        LIMIT #{size} OFFSET #{offset}
        """)
    List<DirectMessage> listConversationDescending(@Param("userId") Long userId,
                                                   @Param("peerId") Long peerId,
                                                   @Param("size") int size,
                                                   @Param("offset") long offset);
}
