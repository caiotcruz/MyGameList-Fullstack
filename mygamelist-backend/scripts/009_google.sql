BEGIN;
ALTER TABLE tb_users ADD COLUMN IF NOT EXISTS google_subject varchar(255);
CREATE UNIQUE INDEX IF NOT EXISTS ux_users_google_subject ON tb_users (google_subject);
COMMIT;
