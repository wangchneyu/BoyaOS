-- V1: 筑塔 · BoyaOS 核心数据库表结构 (12 张核心表)
-- 遵循凌晨 04:00 学习日界线、防伪勤奋质检、FSRS DSR 模型、未来 408 知识图谱及原生 BoyaAgent

CREATE TABLE app_setting (
    id BIGINT PRIMARY KEY,
    target_school VARCHAR(128) NOT NULL DEFAULT '北京大学计算机学院（081200 · 11408）',
    exam_date DATE NOT NULL DEFAULT '2027-12-18',
    buffer_mode BOOLEAN NOT NULL DEFAULT FALSE,
    daily_new_limit INT NOT NULL DEFAULT 15,
    buffer_review_cap INT NOT NULL DEFAULT 25,
    heatmap_theme VARCHAR(24) NOT NULL DEFAULT 'JADE',
    llm_base_url VARCHAR(255) NOT NULL DEFAULT 'https://api.deepseek.com/v1',
    llm_model VARCHAR(128) NOT NULL DEFAULT 'deepseek-v4.1-flash',
    llm_proxy_host VARCHAR(64) NOT NULL DEFAULT '',
    llm_proxy_port INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE study_phase_config (
    id BIGSERIAL PRIMARY KEY,
    phase_code VARCHAR(32) NOT NULL UNIQUE,
    phase_name VARCHAR(64) NOT NULL,
    sort_order INT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    target_retention DOUBLE PRECISION NOT NULL DEFAULT 0.90,
    focus_minutes INT NOT NULL DEFAULT 75,
    break_minutes INT NOT NULL DEFAULT 15,
    description TEXT NOT NULL DEFAULT '',
    schedule_template JSONB NOT NULL,
    enabled_modules JSONB NOT NULL,
    default_checklist JSONB NOT NULL,
    is_manual_active BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE focus_session_log (
    id BIGSERIAL PRIMARY KEY,
    study_date DATE NOT NULL,
    phase_code VARCHAR(32) NOT NULL,
    subject VARCHAR(24) NOT NULL, -- MATH / CS408 / ENGLISH / POLITICS / PREHEAT
    duration_minutes INT NOT NULL DEFAULT 75,
    quality_mode VARCHAR(24), -- DEEP_OUTPUT / PASSIVE_WATCH
    rest_completed BOOLEAN NOT NULL DEFAULT FALSE,
    is_backfill BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(24) NOT NULL DEFAULT 'RUNNING', -- RUNNING / COMPLETED / ABANDONED
    started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ
);

CREATE INDEX idx_focus_date_subject ON focus_session_log(study_date, subject);
CREATE INDEX idx_focus_status ON focus_session_log(status);

CREATE TABLE daily_habit_log (
    id BIGSERIAL PRIMARY KEY,
    study_date DATE NOT NULL UNIQUE,
    phase_code VARCHAR(32) NOT NULL,
    checklist_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    neural_replay_count INT NOT NULL DEFAULT 0,
    brain_dump_done BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE daily_journal (
    id BIGSERIAL PRIMARY KEY,
    entry_date DATE NOT NULL UNIQUE,
    title VARCHAR(128) NOT NULL DEFAULT '',
    content TEXT NOT NULL DEFAULT '',
    mood_score SMALLINT,
    energy_score SMALLINT,
    study_snapshot JSONB NOT NULL DEFAULT '{}'::jsonb,
    diet_payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE root_family (
    id BIGSERIAL PRIMARY KEY,
    root_text VARCHAR(64) NOT NULL UNIQUE,
    core_meaning VARCHAR(128) NOT NULL,
    logic_note TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE fsrs_card (
    id BIGSERIAL PRIMARY KEY,
    domain VARCHAR(32) NOT NULL, -- EN_VOCAB / EN_SENTENCE / CS408_CONCEPT
    subject_tag VARCHAR(64) NOT NULL,
    root_family_id BIGINT REFERENCES root_family(id) ON DELETE SET NULL,
    priority SMALLINT NOT NULL DEFAULT 0,
    suspended BOOLEAN NOT NULL DEFAULT FALSE,
    front_payload JSONB NOT NULL,
    back_payload JSONB NOT NULL,
    difficulty DOUBLE PRECISION NOT NULL DEFAULT 5.0,
    stability DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    reps INT NOT NULL DEFAULT 0,
    lapses INT NOT NULL DEFAULT 0,
    state VARCHAR(24) NOT NULL DEFAULT 'NEW', -- NEW / LEARNING / REVIEW / RELEARNING
    due_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_review_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_fsrs_card_domain_due ON fsrs_card(domain, suspended, due_at);
CREATE INDEX idx_fsrs_card_root ON fsrs_card(root_family_id);
CREATE INDEX idx_fsrs_card_priority ON fsrs_card(priority DESC, id ASC);

CREATE TABLE fsrs_review_log (
    id BIGSERIAL PRIMARY KEY,
    card_id BIGINT NOT NULL REFERENCES fsrs_card(id) ON DELETE CASCADE,
    rating SMALLINT NOT NULL,
    elapsed_days DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    scheduled_days DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    state_before VARCHAR(24) NOT NULL,
    state_after VARCHAR(24) NOT NULL,
    session_mode VARCHAR(24) NOT NULL DEFAULT 'NORMAL',
    reviewed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_fsrs_review_log_card ON fsrs_review_log(card_id, reviewed_at DESC);
CREATE INDEX idx_fsrs_review_log_time ON fsrs_review_log(reviewed_at);

-- V2 408 Obsidian 知识图谱预留表
CREATE TABLE knowledge_node (
    id BIGSERIAL PRIMARY KEY,
    subject VARCHAR(16) NOT NULL,
    node_code VARCHAR(64) NOT NULL UNIQUE,
    title VARCHAR(128) NOT NULL,
    mastery_status VARCHAR(24) NOT NULL DEFAULT 'NOT_STARTED',
    summary_tags JSONB NOT NULL DEFAULT '[]'::jsonb,
    pos_x DOUBLE PRECISION NOT NULL DEFAULT 0,
    pos_y DOUBLE PRECISION NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE knowledge_edge (
    id BIGSERIAL PRIMARY KEY,
    source_node_id BIGINT NOT NULL REFERENCES knowledge_node(id) ON DELETE CASCADE,
    target_node_id BIGINT NOT NULL REFERENCES knowledge_node(id) ON DELETE CASCADE,
    relation_type VARCHAR(32) NOT NULL,
    description VARCHAR(255) NOT NULL DEFAULT '',
    UNIQUE (source_node_id, target_node_id, relation_type)
);

-- 原生 BoyaAgent 会话与结构化建议落盘表
CREATE TABLE agent_session (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(128) NOT NULL DEFAULT '新对话',
    context_domain VARCHAR(32) NOT NULL DEFAULT 'GENERAL',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE agent_message (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES agent_session(id) ON DELETE CASCADE,
    role VARCHAR(24) NOT NULL, -- user / assistant
    content TEXT NOT NULL,
    action_payload JSONB, -- 经校验待用户确认写入的词汇/长难句建议
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_agent_msg_session ON agent_message(session_id, id ASC);
