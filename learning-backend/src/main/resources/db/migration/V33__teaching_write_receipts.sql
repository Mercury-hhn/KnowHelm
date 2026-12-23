-- A completed receipt and its business result commit together. Result IDs deliberately
-- have no business-object FK: deleting a result must never make the same key reusable.
CREATE TABLE teaching_write_receipt (
    actor_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    request_key UUID NOT NULL,
    operation VARCHAR(40) NOT NULL CHECK (operation IN (
        'COURSE_CREATE', 'COURSE_CREATE_WITH_COVER', 'CLASS_CREATE',
        'SECTION_CREATE', 'COURSE_CLONE', 'RESOURCE_UPLOAD'
    )),
    request_hash CHAR(64) NOT NULL,
    result_kind VARCHAR(20) NOT NULL CHECK (result_kind IN ('COURSE', 'CLASSROOM', 'SECTION', 'RESOURCE')),
    result_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (actor_id, request_key)
);
