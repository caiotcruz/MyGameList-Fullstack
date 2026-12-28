package com.caiotcruz.mygamelist.infra;
import org.springframework.stereotype.Component;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
@Component
@org.springframework.core.annotation.Order(1)
public class CommunitySchema implements ApplicationRunner {
 private final JdbcTemplate db;private final boolean enabled;
 public CommunitySchema(JdbcTemplate db,@Value("${app.community.migrate:true}") boolean enabled){this.db=db;this.enabled=enabled;}
 public void run(ApplicationArguments args){
  if(!enabled)return;
  new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
      new org.springframework.core.io.ClassPathResource("db/010_custom_lists.sql"),
      new org.springframework.core.io.ClassPathResource("db/012_content.sql"),
      new org.springframework.core.io.ClassPathResource("db/013_admin.sql"),
      new org.springframework.core.io.ClassPathResource("db/014_sanctions.sql"),
      new org.springframework.core.io.ClassPathResource("db/015_account_deletion.sql"),
      new org.springframework.core.io.ClassPathResource("db/016_legal.sql"),
      new org.springframework.core.io.ClassPathResource("db/017_avatars.sql"),
      new org.springframework.core.io.ClassPathResource("db/018_steam.sql"),
      new org.springframework.core.io.ClassPathResource("db/019_social_steam.sql"))
      .execute(db.getDataSource());
  Long duplicates=db.queryForObject("SELECT COUNT(*) FROM (SELECT user_id FROM tb_user_game_list WHERE is_favorite=true GROUP BY user_id HAVING COUNT(*)>1) d",Long.class);
  if(duplicates!=null && duplicates>0)throw new IllegalStateException("Há usuários com mais de um favorito. Consulte MIGRATION.md antes de iniciar; nenhum registro foi removido.");
  db.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_one_favorite_per_user ON tb_user_game_list(user_id) WHERE is_favorite=true");
  db.execute("CREATE INDEX IF NOT EXISTS idx_blocks_reverse ON tb_user_blocks(blocked_id,blocker_id)");
  db.execute("CREATE INDEX IF NOT EXISTS idx_reports_created ON tb_content_reports(created_at DESC)");
 }
}
