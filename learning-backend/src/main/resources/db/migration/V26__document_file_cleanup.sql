-- Keep cleanup intent in the same transaction as document deletion.
CREATE TABLE IF NOT EXISTS document_file_cleanup (
    id VARCHAR(36) PRIMARY KEY,
    file_path VARCHAR(1000) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_error VARCHAR(1000),
    next_attempt_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_document_file_cleanup_due
    ON document_file_cleanup(next_attempt_at, id);
