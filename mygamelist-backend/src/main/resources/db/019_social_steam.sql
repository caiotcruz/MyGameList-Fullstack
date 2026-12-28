ALTER TABLE tb_steam_link ADD COLUMN IF NOT EXISTS share_progress boolean NOT NULL DEFAULT false;
ALTER TABLE tb_steam_link ADD COLUMN IF NOT EXISTS reused integer NOT NULL DEFAULT 0;
ALTER TABLE tb_steam_link ADD COLUMN IF NOT EXISTS full_scan boolean NOT NULL DEFAULT false;
ALTER TABLE tb_activities ADD COLUMN IF NOT EXISTS custom_list_id bigint REFERENCES tb_custom_lists(id) ON DELETE SET NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_active_list_share ON tb_activities(custom_list_id)
 WHERE custom_list_id IS NOT NULL AND NOT is_private;
