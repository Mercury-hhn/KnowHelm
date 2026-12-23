-- One task per assignment matches the existing setup/report service contract.
-- Duplicate historic tasks must be reviewed before this migration is applied.
-- No records are deleted or merged automatically.
ALTER TABLE peer_review_task
    ADD CONSTRAINT uq_peer_review_task_assignment UNIQUE (assignment_id);
