-- Never infer acceptance for existing accounts.
ALTER TABLE tb_users ADD COLUMN IF NOT EXISTS legal_version varchar(32);
ALTER TABLE tb_users ADD COLUMN IF NOT EXISTS legal_accepted_at timestamptz;
