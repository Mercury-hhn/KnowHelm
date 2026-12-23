-- Resubmissions update the same record; other writers must honor this contract.
-- Review historic duplicates before applying this migration. No records are merged or deleted.
ALTER TABLE submission
    ADD CONSTRAINT uq_submission_assignment_user UNIQUE (assignment_id, user_id);
