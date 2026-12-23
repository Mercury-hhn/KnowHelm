-- V37: DeepTutor M3 #5 - RAG resumable checkpoints & embedding model versioning

ALTER TABLE document
    ADD COLUMN IF NOT EXISTS embedding_model VARCHAR(128),
    ADD COLUMN IF NOT EXISTS embedding_dim INT,
    ADD COLUMN IF NOT EXISTS index_version INT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS last_indexed_chunk_index INT NOT NULL DEFAULT -1,
    ADD COLUMN IF NOT EXISTS index_status VARCHAR(24),
    ADD COLUMN IF NOT EXISTS index_error TEXT;

UPDATE document
   SET index_status = COALESCE(status, 'PENDING'),
       last_indexed_chunk_index = CASE
           WHEN status = 'READY' AND chunk_count > 0 THEN chunk_count - 1
           ELSE -1
       END
 WHERE index_status IS NULL;

CREATE TABLE IF NOT EXISTS rag_index_job (
    id BIGSERIAL PRIMARY KEY,
    document_id BIGINT NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    trigger_user_id BIGINT,
    job_type VARCHAR(24) NOT NULL,
    status VARCHAR(24) NOT NULL,
    total_chunks INT NOT NULL DEFAULT 0,
    succeeded_chunks INT NOT NULL DEFAULT 0,
    failed_chunks INT NOT NULL DEFAULT 0,
    start_chunk_index INT NOT NULL DEFAULT 0,
    last_chunk_index INT NOT NULL DEFAULT -1,
    error_message TEXT,
    duration_ms BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_rag_index_job_doc ON rag_index_job (document_id, created_at DESC);
