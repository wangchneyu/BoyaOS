-- V5: 408 知识节点专属复盘笔记 + 全科（数一/408/英一/政治）错题攻坚与间隔重刷表

ALTER TABLE knowledge_node
    ADD COLUMN IF NOT EXISTS note_md TEXT NOT NULL DEFAULT '';

CREATE TABLE IF NOT EXISTS mistake_record (
    id BIGSERIAL PRIMARY KEY,
    subject VARCHAR(16) NOT NULL, -- MATH / CS408 / ENGLISH / POLITICS
    knowledge_node_id BIGINT REFERENCES knowledge_node(id) ON DELETE SET NULL,
    title VARCHAR(160) NOT NULL,
    question_text TEXT NOT NULL DEFAULT '',
    mistake_reason VARCHAR(32) NOT NULL DEFAULT 'CONCEPT_GAP', -- CONCEPT_GAP / CALC_ERROR / METHOD_STUCK / TRAP
    solution_note TEXT NOT NULL DEFAULT '',
    source_book VARCHAR(64) NOT NULL DEFAULT '',
    mastery_level SMALLINT NOT NULL DEFAULT 0, -- 0=待重刷, 1=一刷订正, 2=已拿下
    review_count INT NOT NULL DEFAULT 0,
    next_review_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_mistake_subject_mastery ON mistake_record(subject, mastery_level, next_review_at);
CREATE INDEX IF NOT EXISTS idx_mistake_node ON mistake_record(knowledge_node_id);
