-- ============================================================================
-- Upgrade Script
-- Date: 2026-03-02
-- Purpose: Add knowledge_entity bindings to section/resource
-- ============================================================================

ALTER TABLE knowledge_entity
    ADD COLUMN IF NOT EXISTS section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS resource_id BIGINT REFERENCES resource(id) ON DELETE SET NULL;

COMMENT ON COLUMN knowledge_entity.section_id IS '绑定章节ID(可空)';
COMMENT ON COLUMN knowledge_entity.resource_id IS '绑定资源ID(可空)';

CREATE INDEX IF NOT EXISTS idx_knowledge_entity_section ON knowledge_entity(section_id);
CREATE INDEX IF NOT EXISTS idx_knowledge_entity_resource ON knowledge_entity(resource_id);
