package com.example.learning.modules.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.user.entity.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * UserMapper：提供 user 表的 CRUD 操作。
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {

    @Select("SELECT * FROM users WHERE id = #{id} FOR UPDATE")
    User selectForUpdate(@Param("id") Long id);

    @Update("UPDATE users SET avatar = #{avatar} WHERE id = #{id}")
    int updateAvatar(@Param("id") Long id, @Param("avatar") String avatar);

    @Insert("""
        INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
        VALUES (#{email}, NULL, #{username}, #{passwordHash}, #{role}, #{nickname}, #{avatar}, #{createdAt})
        ON CONFLICT (email) DO NOTHING
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertOtpEmailIfAbsent(User user);

    @Insert("""
        INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
        VALUES (NULL, #{phone}, #{username}, #{passwordHash}, #{role}, #{nickname}, #{avatar}, #{createdAt})
        ON CONFLICT (phone) DO NOTHING
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertOtpPhoneIfAbsent(User user);
}
