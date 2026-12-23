CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS idx_qa_chunk_scope
    ON qa_chunk(source, visibility, owner_id, course_id, class_id);

CREATE INDEX IF NOT EXISTS idx_qa_chunk_content_trgm
    ON qa_chunk USING gin (content gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_knowledge_entity_scope_name
    ON knowledge_entity(course_id, section_id, resource_id, name);

CREATE INDEX IF NOT EXISTS idx_knowledge_entity_name_trgm
    ON knowledge_entity USING gin (name gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_knowledge_entity_description_trgm
    ON knowledge_entity USING gin (COALESCE(description, '') gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_knowledge_relation_pair
    ON knowledge_relation(source_id, target_id, relation_type);
