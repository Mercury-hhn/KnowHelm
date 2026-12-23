package com.example.learning.modules.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.admin.entity.AdminSettings;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AdminSettingsMapper extends BaseMapper<AdminSettings> {
    @Select("SELECT * FROM admin_settings WHERE id = #{id}")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    AdminSettings selectCurrentById(@Param("id") Long id);

    @Insert("""
        INSERT INTO admin_settings (
            id, platform_name, description, contact_email,
            allow_registration, enable_ai, maintenance_mode, updated_at, updated_by
        ) VALUES (
            #{id}, #{platformName}, #{description}, #{contactEmail},
            #{allowRegistration}, #{enableAi}, #{maintenanceMode}, #{updatedAt}, #{updatedBy}
        )
        ON CONFLICT (id) DO NOTHING
        """)
    @Options(useGeneratedKeys = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insertIfAbsent(AdminSettings settings);

    @Update("""
        <script>
        UPDATE admin_settings
        <set>
            <if test="platformName != null">platform_name = #{platformName},</if>
            <if test="description != null">description = #{description},</if>
            <if test="contactEmail != null">contact_email = #{contactEmail},</if>
            <if test="allowRegistration != null">allow_registration = #{allowRegistration},</if>
            <if test="enableAi != null">enable_ai = #{enableAi},</if>
            <if test="maintenanceMode != null">maintenance_mode = #{maintenanceMode},</if>
            updated_at = #{updatedAt},
            updated_by = #{updatedBy}
        </set>
        WHERE id = #{id}
        </script>
        """)
    int updateFields(@Param("id") Long id,
                     @Param("platformName") String platformName,
                     @Param("description") String description,
                     @Param("contactEmail") String contactEmail,
                     @Param("allowRegistration") Boolean allowRegistration,
                     @Param("enableAi") Boolean enableAi,
                     @Param("maintenanceMode") Boolean maintenanceMode,
                     @Param("updatedAt") java.time.LocalDateTime updatedAt,
                     @Param("updatedBy") Long updatedBy);

    @Update("""
        UPDATE admin_settings
        SET teacher_invite_code = #{teacherInviteCode},
            updated_at = #{updatedAt},
            updated_by = #{updatedBy}
        WHERE id = #{id}
        """)
    int updateTeacherInviteCode(@Param("id") Long id,
                                @Param("teacherInviteCode") String teacherInviteCode,
                                @Param("updatedAt") java.time.LocalDateTime updatedAt,
                                @Param("updatedBy") Long updatedBy);
}
