BEGIN;
ALTER TABLE tb_user_game_list ADD COLUMN IF NOT EXISTS is_hidden boolean NOT NULL DEFAULT false;
ALTER TABLE tb_user_game_list ADD COLUMN IF NOT EXISTS platform varchar(32);
ALTER TABLE tb_activities ADD COLUMN IF NOT EXISTS is_private boolean NOT NULL DEFAULT false;
ALTER TABLE tb_activities ADD COLUMN IF NOT EXISTS platform varchar(32);
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_list_platform') THEN
    ALTER TABLE tb_user_game_list ADD CONSTRAINT ck_list_platform CHECK (platform IS NULL OR platform IN ('STEAM','NINTENDO','XBOX','PLAYSTATION','EPIC_GAMES','BATTLE_NET','GOG','PC','MOBILE','OTHER'));
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_activity_platform') THEN
    ALTER TABLE tb_activities ADD CONSTRAINT ck_activity_platform CHECK (platform IS NULL OR platform IN ('STEAM','NINTENDO','XBOX','PLAYSTATION','EPIC_GAMES','BATTLE_NET','GOG','PC','MOBILE','OTHER'));
  END IF;
END $$;
CREATE INDEX IF NOT EXISTS ix_activities_user_game ON tb_activities(user_id, game_id);
COMMIT;
