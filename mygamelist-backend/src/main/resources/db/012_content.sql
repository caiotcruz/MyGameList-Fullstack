ALTER TABLE tb_users ADD COLUMN IF NOT EXISTS show_explicit boolean NOT NULL DEFAULT false;
ALTER TABLE tb_activities ADD COLUMN IF NOT EXISTS sensitive boolean NOT NULL DEFAULT false;
CREATE TABLE IF NOT EXISTS tb_content_ratings (
    rawg_id bigint PRIMARY KEY,
    detected varchar(12) NOT NULL CHECK (detected IN ('UNKNOWN','STANDARD','MATURE','EXPLICIT')),
    manual varchar(12) CHECK (manual IN ('STANDARD','MATURE','EXPLICIT')),
    reviewed_by bigint REFERENCES tb_users(id) ON DELETE SET NULL,
    reviewed_at timestamptz
);
