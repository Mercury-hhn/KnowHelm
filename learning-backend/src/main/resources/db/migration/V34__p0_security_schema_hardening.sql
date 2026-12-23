-- P0-02: Isolate per-class member remark name from global users.nickname
ALTER TABLE class_member
    ADD COLUMN IF NOT EXISTS remark_name VARCHAR(64);

-- P0-04: Teacher self-registration invite code managed by admin settings
ALTER TABLE admin_settings
    ADD COLUMN IF NOT EXISTS teacher_invite_code VARCHAR(64);
