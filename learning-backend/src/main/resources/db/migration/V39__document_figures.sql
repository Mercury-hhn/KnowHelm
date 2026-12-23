-- Milestone 4: 讲义 PDF 源配图抽取与按权限追溯 (#7)

CREATE TABLE IF NOT EXISTS document_figure (
    id BIGSERIAL PRIMARY KEY,
    document_id BIGINT NOT NULL,
    course_id BIGINT,
    page_number INT NOT NULL,
    figure_index INT NOT NULL,
    caption TEXT,
    image_path VARCHAR(500) NOT NULL,
    image_hash VARCHAR(64) NOT NULL,
    width INT NOT NULL DEFAULT 0,
    height INT NOT NULL DEFAULT 0,
    nearby_chunk_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_document_figure_doc_page
    ON document_figure(document_id, page_number, figure_index);

CREATE INDEX IF NOT EXISTS idx_document_figure_course
    ON document_figure(course_id);
