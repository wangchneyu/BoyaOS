-- V3: 新增每日英语背诵/学习主动有效时长字段（秒）
ALTER TABLE daily_habit_log
    ADD COLUMN IF NOT EXISTS english_study_seconds INT NOT NULL DEFAULT 0;
