-- V8: 作业查重字段 + schema-all 未覆盖的增量更新
-- 给 submission 表添加查重相关列（若已存在则跳过）
ALTER TABLE submission ADD COLUMN IF NOT EXISTS plagiarism_score DOUBLE PRECISION;
ALTER TABLE submission ADD COLUMN IF NOT EXISTS plagiarism_flags JSONB;
ALTER TABLE submission ADD COLUMN IF NOT EXISTS plagiarism_checked_at TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_submission_plagiarism_score
    ON submission (assignment_id, plagiarism_score DESC NULLS LAST);

COMMENT ON COLUMN submission.plagiarism_score IS '查重相似度（0-1），越高越可疑';
COMMENT ON COLUMN submission.plagiarism_flags IS '标记列表：[{submissionId,userId,similarity,level}]';
COMMENT ON COLUMN submission.plagiarism_checked_at IS '上次查重时间';
