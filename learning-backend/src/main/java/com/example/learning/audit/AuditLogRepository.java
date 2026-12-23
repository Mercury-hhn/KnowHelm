package com.example.learning.audit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

/**
 * 审计日志Repository
 * 修复 SECURITY-09: 安全事件日志不足
 */
@Mapper
public interface AuditLogRepository extends BaseMapper<AuditLog> {

    /**
     * 统计用户在指定时间内的失败尝试次数
     */
    @Select("SELECT COUNT(*) FROM audit_logs WHERE user_id = #{userId} AND event_type = #{eventType} AND success = false AND timestamp >= #{since}")
    long countFailedAttemptsSince(@Param("userId") Long userId,
                                   @Param("eventType") String eventType,
                                   @Param("since") LocalDateTime since);

    /**
     * 统计IP在指定时间内的失败尝试次数
     */
    @Select("SELECT COUNT(*) FROM audit_logs WHERE ip_address = #{ipAddress} AND event_type = #{eventType} AND success = false AND timestamp >= #{since}")
    long countFailedAttemptsByIpSince(@Param("ipAddress") String ipAddress,
                                      @Param("eventType") String eventType,
                                      @Param("since") LocalDateTime since);
}
