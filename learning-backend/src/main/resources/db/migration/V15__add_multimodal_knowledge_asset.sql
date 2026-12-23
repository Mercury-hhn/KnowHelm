CREATE TABLE IF NOT EXISTS knowledge_asset (
    id BIGSERIAL PRIMARY KEY,
    owner_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    course_id BIGINT REFERENCES course(id) ON DELETE CASCADE,
    class_id BIGINT REFERENCES classroom(id) ON DELETE SET NULL,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    resource_id BIGINT REFERENCES resource(id) ON DELETE SET NULL,
    podcast_id BIGINT,
    asset_kind VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    content_type VARCHAR(64),
    source_url VARCHAR(1000),
    file_path VARCHAR(1000),
    text_content TEXT,
    visibility VARCHAR(20) NOT NULL DEFAULT 'course',
    status VARCHAR(20) NOT NULL DEFAULT 'PARSING',
    chunk_count INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_knowledge_asset_course_time
    ON knowledge_asset (course_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_knowledge_asset_resource
    ON knowledge_asset (resource_id, updated_at DESC);

CREATE INDEX IF NOT EXISTS idx_knowledge_asset_podcast
    ON knowledge_asset (podcast_id, updated_at DESC);

CREATE INDEX IF NOT EXISTS idx_knowledge_asset_kind
    ON knowledge_asset (asset_kind, updated_at DESC);
