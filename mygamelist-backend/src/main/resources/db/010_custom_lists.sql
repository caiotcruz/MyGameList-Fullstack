CREATE TABLE IF NOT EXISTS tb_custom_lists (
    id bigserial PRIMARY KEY,
    owner_id bigint NOT NULL REFERENCES tb_users(id) ON DELETE CASCADE,
    title varchar(100) NOT NULL,
    description varchar(1500) NOT NULL DEFAULT '',
    published boolean NOT NULL DEFAULT false,
    revision bigint NOT NULL DEFAULT 0,
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_custom_owner ON tb_custom_lists(owner_id, updated_at DESC);
CREATE TABLE IF NOT EXISTS tb_custom_entries (
    list_id bigint NOT NULL REFERENCES tb_custom_lists(id) ON DELETE CASCADE,
    game_id bigint NOT NULL REFERENCES tb_games(id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    withheld boolean NOT NULL DEFAULT false,
    PRIMARY KEY(list_id,game_id),
    UNIQUE(list_id,position) DEFERRABLE INITIALLY DEFERRED
);
CREATE TABLE IF NOT EXISTS tb_custom_likes (
    list_id bigint NOT NULL REFERENCES tb_custom_lists(id) ON DELETE CASCADE,
    user_id bigint NOT NULL REFERENCES tb_users(id) ON DELETE CASCADE,
    PRIMARY KEY(list_id,user_id)
);
CREATE TABLE IF NOT EXISTS tb_custom_comments (
    id bigserial PRIMARY KEY,
    list_id bigint NOT NULL REFERENCES tb_custom_lists(id) ON DELETE CASCADE,
    user_id bigint NOT NULL REFERENCES tb_users(id) ON DELETE CASCADE,
    body varchar(2000) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_list_comments ON tb_custom_comments(list_id,id DESC);
