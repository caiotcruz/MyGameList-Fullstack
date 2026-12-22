
CREATE TABLE IF NOT EXISTS mail_outbox (
 id varchar(36) PRIMARY KEY,
 recipient text NOT NULL,
 subject text NOT NULL,
 body text NOT NULL,
 state varchar(16) NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','SENT','FAILED','EXPIRED')),
 attempts integer NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
 expires_at timestamptz NOT NULL,
 next_attempt_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_mail_outbox_due ON mail_outbox(next_attempt_at) WHERE state='PENDING';
CREATE INDEX IF NOT EXISTS idx_mail_outbox_created ON mail_outbox(created_at);


ALTER TABLE mail_outbox ADD COLUMN IF NOT EXISTS account_id bigint;
CREATE INDEX IF NOT EXISTS idx_outbox_account ON mail_outbox(account_id);
CREATE TABLE IF NOT EXISTS tb_account_deletion (
 user_id bigint PRIMARY KEY REFERENCES tb_users(id) ON DELETE CASCADE,
 token_version integer NOT NULL,
 code_hash varchar(64) NOT NULL,
 requested_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 expires_at timestamptz NOT NULL,
 attempts integer NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5)
);
ALTER TABLE tb_content_reports ALTER COLUMN reporter_id DROP NOT NULL;
ALTER TABLE tb_conversations ALTER COLUMN user_a_id DROP NOT NULL;
ALTER TABLE tb_conversations ALTER COLUMN user_b_id DROP NOT NULL;
