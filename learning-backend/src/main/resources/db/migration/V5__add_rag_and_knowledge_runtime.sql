CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS document (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    class_id BIGINT REFERENCES classroom(id) ON DELETE SET NULL,
    visibility VARCHAR(20) NOT NULL DEFAULT 'course',
    file_name VARCHAR(255) NOT NULL,
    file_type VARCHAR(64) NOT NULL,
    file_url VARCHAR(500) NOT NULL,
    file_path VARCHAR(500) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PARSING',
    chunk_count INTEGER NOT NULL DEFAULT 0,
    upload_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_document_user_time ON document(user_id, upload_time DESC);
CREATE INDEX IF NOT EXISTS idx_document_course_time ON document(course_id, upload_time DESC);
CREATE INDEX IF NOT EXISTS idx_document_class_time ON document(class_id, upload_time DESC);
CREATE INDEX IF NOT EXISTS idx_document_status ON document(status);

CREATE TABLE IF NOT EXISTS qa_chunk (
    id BIGSERIAL PRIMARY KEY,
    source VARCHAR(128) NOT NULL,
    owner_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    course_id BIGINT REFERENCES course(id) ON DELETE CASCADE,
    class_id BIGINT REFERENCES classroom(id) ON DELETE CASCADE,
    visibility VARCHAR(20) NOT NULL DEFAULT 'course',
    content TEXT NOT NULL,
    embedding VECTOR(1536) NOT NULL,
    meta JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'qa_chunk'
          AND column_name = 'embedding'
          AND udt_name = 'text'
    ) THEN
        ALTER TABLE qa_chunk
            ALTER COLUMN embedding TYPE VECTOR(1536)
            USING embedding::vector;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_qa_chunk_source ON qa_chunk(source);
CREATE INDEX IF NOT EXISTS idx_qa_chunk_course ON qa_chunk(course_id);
CREATE INDEX IF NOT EXISTS idx_qa_chunk_class ON qa_chunk(class_id);
CREATE INDEX IF NOT EXISTS idx_qa_chunk_owner ON qa_chunk(owner_id);
CREATE INDEX IF NOT EXISTS idx_qa_chunk_visibility ON qa_chunk(visibility);
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'qa_chunk'
          AND column_name = 'embedding'
          AND udt_name = 'vector'
    ) THEN
        CREATE INDEX IF NOT EXISTS idx_qa_chunk_embedding_l2
            ON qa_chunk USING ivfflat (embedding vector_l2_ops) WITH (lists = 100);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS knowledge_point (
    id BIGSERIAL PRIMARY KEY,
    section_id BIGINT REFERENCES section(id) ON DELETE CASCADE,
    course_id BIGINT REFERENCES course(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    difficulty INTEGER DEFAULT 3,
    prerequisites BIGINT[],
    estimated_minutes INTEGER DEFAULT 0,
    tags VARCHAR(500),
    sort INTEGER DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_knowledge_point_section ON knowledge_point(section_id, sort);
CREATE INDEX IF NOT EXISTS idx_knowledge_point_course ON knowledge_point(course_id, sort);

CREATE TABLE IF NOT EXISTS knowledge_entity (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    resource_id BIGINT REFERENCES resource(id) ON DELETE SET NULL,
    name VARCHAR(255) NOT NULL,
    type VARCHAR(64),
    description TEXT,
    importance INTEGER DEFAULT 3,
    embedding TEXT,
    embedding_vector VECTOR(1536),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE knowledge_entity ADD COLUMN IF NOT EXISTS section_id BIGINT;
ALTER TABLE knowledge_entity ADD COLUMN IF NOT EXISTS resource_id BIGINT;
ALTER TABLE knowledge_entity ADD COLUMN IF NOT EXISTS embedding TEXT;
ALTER TABLE knowledge_entity ADD COLUMN IF NOT EXISTS embedding_vector VECTOR(1536);

CREATE INDEX IF NOT EXISTS idx_knowledge_entity_course ON knowledge_entity(course_id);
CREATE INDEX IF NOT EXISTS idx_knowledge_entity_type ON knowledge_entity(course_id, type);
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'knowledge_entity'
          AND column_name = 'embedding_vector'
          AND udt_name = 'vector'
    ) THEN
        CREATE INDEX IF NOT EXISTS idx_knowledge_entity_embedding_l2
            ON knowledge_entity USING ivfflat (embedding_vector vector_l2_ops) WITH (lists = 50);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS knowledge_relation (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT NOT NULL REFERENCES knowledge_entity(id) ON DELETE CASCADE,
    target_id BIGINT NOT NULL REFERENCES knowledge_entity(id) ON DELETE CASCADE,
    relation_type VARCHAR(64) NOT NULL,
    strength DOUBLE PRECISION DEFAULT 0.5,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_knowledge_relation_source ON knowledge_relation(source_id);
CREATE INDEX IF NOT EXISTS idx_knowledge_relation_target ON knowledge_relation(target_id);
