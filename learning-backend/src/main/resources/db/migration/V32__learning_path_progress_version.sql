-- Align the existing LearningPathProgress @Version property with persisted rows.
-- This schema repair does not enable a MyBatis-Plus optimistic-lock interceptor.
ALTER TABLE learning_path_progress
    ADD COLUMN version INTEGER NOT NULL DEFAULT 0;
