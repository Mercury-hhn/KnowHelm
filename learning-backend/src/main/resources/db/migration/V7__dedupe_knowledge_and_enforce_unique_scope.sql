WITH entity_ranked AS (
    SELECT id,
           MIN(id) OVER (
               PARTITION BY course_id, COALESCE(section_id, -1), COALESCE(resource_id, -1), LOWER(name)
           ) AS canonical_id
    FROM knowledge_entity
),
entity_dups AS (
    SELECT id, canonical_id
    FROM entity_ranked
    WHERE id <> canonical_id
)
UPDATE knowledge_relation kr
SET source_id = d.canonical_id
FROM entity_dups d
WHERE kr.source_id = d.id;

WITH entity_ranked AS (
    SELECT id,
           MIN(id) OVER (
               PARTITION BY course_id, COALESCE(section_id, -1), COALESCE(resource_id, -1), LOWER(name)
           ) AS canonical_id
    FROM knowledge_entity
),
entity_dups AS (
    SELECT id, canonical_id
    FROM entity_ranked
    WHERE id <> canonical_id
)
UPDATE knowledge_relation kr
SET target_id = d.canonical_id
FROM entity_dups d
WHERE kr.target_id = d.id;

WITH relation_ranked AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY source_id, target_id, COALESCE(relation_type, '')
               ORDER BY id
           ) AS rn
    FROM knowledge_relation
)
DELETE FROM knowledge_relation kr
USING relation_ranked rr
WHERE kr.id = rr.id
  AND rr.rn > 1;

WITH duplicate_entities AS (
    SELECT id
    FROM (
        SELECT id,
               ROW_NUMBER() OVER (
                   PARTITION BY course_id, COALESCE(section_id, -1), COALESCE(resource_id, -1), LOWER(name)
                   ORDER BY id
               ) AS rn
        FROM knowledge_entity
    ) ranked
    WHERE rn > 1
)
DELETE FROM knowledge_entity ke
USING duplicate_entities d
WHERE ke.id = d.id;

CREATE UNIQUE INDEX IF NOT EXISTS uq_knowledge_entity_scope_name
    ON knowledge_entity (course_id, COALESCE(section_id, -1), COALESCE(resource_id, -1), LOWER(name));

CREATE UNIQUE INDEX IF NOT EXISTS uq_knowledge_relation_pair
    ON knowledge_relation (source_id, target_id, COALESCE(relation_type, ''));
