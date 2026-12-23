-- 创建审计日志表
-- 修复 SECURITY-09: 安全事件日志不足

CREATE TABLE IF NOT EXISTS audit_logs (
    id BIGSERIAL PRIMARY KEY,
    event_type VARCHAR(50) NOT NULL,
    user_id BIGINT,
    username VARCHAR(100),
    ip_address VARCHAR(45),
    user_agent VARCHAR(500),
    details VARCHAR(1000),
    resource VARCHAR(100),
    action VARCHAR(20),
    success BOOLEAN NOT NULL,
    failure_reason VARCHAR(500),
    timestamp TIMESTAMP NOT NULL,
    CONSTRAINT fk_audit_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL
);

-- 创建索引以优化查询性能
CREATE INDEX IF NOT EXISTS idx_audit_user_id ON audit_logs(user_id);
CREATE INDEX IF NOT EXISTS idx_audit_event_type ON audit_logs(event_type);
CREATE INDEX IF NOT EXISTS idx_audit_timestamp ON audit_logs(timestamp);
CREATE INDEX IF NOT EXISTS idx_audit_ip ON audit_logs(ip_address);
CREATE INDEX IF NOT EXISTS idx_audit_success ON audit_logs(success);

-- 添加注释
COMMENT ON TABLE audit_logs IS '安全审计日志表，记录所有敏感操作';
COMMENT ON COLUMN audit_logs.event_type IS '事件类型：LOGIN_SUCCESS, PASSWORD_RESET_COMPLETED, ROLE_CHANGED等';
COMMENT ON COLUMN audit_logs.user_id IS '执行操作的用户ID';
COMMENT ON COLUMN audit_logs.username IS '执行操作的用户名';
COMMENT ON COLUMN audit_logs.ip_address IS '客户端IP地址';
COMMENT ON COLUMN audit_logs.user_agent IS '客户端User-Agent';
COMMENT ON COLUMN audit_logs.details IS '操作详细信息';
COMMENT ON COLUMN audit_logs.resource IS '操作的资源（如课程ID、用户ID等）';
COMMENT ON COLUMN audit_logs.action IS '操作类型（CREATE、UPDATE、DELETE、ACCESS等）';
COMMENT ON COLUMN audit_logs.success IS '操作是否成功';
COMMENT ON COLUMN audit_logs.failure_reason IS '失败原因';
COMMENT ON COLUMN audit_logs.timestamp IS '事件发生时间';
