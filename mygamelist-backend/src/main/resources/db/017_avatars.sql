CREATE TABLE IF NOT EXISTS tb_avatars (
    user_id bigint PRIMARY KEY REFERENCES tb_users(id) ON DELETE CASCADE,
    revision uuid NOT NULL UNIQUE,
    jpeg bytea NOT NULL CHECK (octet_length(jpeg) BETWEEN 1 AND 131072)
);
