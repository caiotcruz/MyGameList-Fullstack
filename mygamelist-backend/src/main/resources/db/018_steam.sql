CREATE TABLE IF NOT EXISTS tb_steam_link (
 user_id bigint PRIMARY KEY REFERENCES tb_users(id) ON DELETE CASCADE,
 steam_id varchar(17) UNIQUE,
 challenge uuid, expires_at timestamptz,
 run_id uuid, heartbeat timestamptz, started_at timestamptz, finished_at timestamptz,
 state varchar(24) NOT NULL DEFAULT 'IDLE',
 total int NOT NULL DEFAULT 0, processed int NOT NULL DEFAULT 0,
 added int NOT NULL DEFAULT 0, unmatched int NOT NULL DEFAULT 0,
 unavailable int NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS tb_steam_game (
 user_id bigint REFERENCES tb_steam_link(user_id) ON DELETE CASCADE,
 app_id bigint NOT NULL, title text NOT NULL, rawg_id bigint,
 minutes bigint, achievements text, synced_at timestamptz NOT NULL DEFAULT now(),
 seen uuid NOT NULL, PRIMARY KEY(user_id,app_id)
);
CREATE INDEX IF NOT EXISTS ix_steam_catalog ON tb_steam_game(user_id,rawg_id);
