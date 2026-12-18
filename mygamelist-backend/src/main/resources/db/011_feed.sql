-- Run in one transaction, as the schema owner. Keep the game required for automatic events.
ALTER TABLE tb_activities ALTER COLUMN game_id DROP NOT NULL;
DO $$
DECLARE old_check record;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='tb_activities'::regclass AND conname='ck_feed_type_v1') THEN
        -- Hibernate generates a single-column enum check with a version-dependent name.
        FOR old_check IN
            SELECT c.conname FROM pg_constraint c
            JOIN pg_attribute a ON a.attrelid=c.conrelid AND a.attname='type'
            WHERE c.conrelid='tb_activities'::regclass AND c.contype='c'
              AND c.conkey=ARRAY[a.attnum] AND pg_get_constraintdef(c.oid) LIKE '%ADDED_TO_LIST%'
        LOOP
            EXECUTE format('ALTER TABLE tb_activities DROP CONSTRAINT %I', old_check.conname);
        END LOOP;
        ALTER TABLE tb_activities ADD CONSTRAINT ck_feed_type_v1
            CHECK (type IN ('POST','ADDED_TO_LIST','REVIEWED','CHANGED_STATUS','RATED'));
        ALTER TABLE tb_activities ADD CONSTRAINT ck_feed_game_v1
            CHECK (game_id IS NOT NULL OR type IS NOT DISTINCT FROM 'POST');
    END IF;
END $$;
