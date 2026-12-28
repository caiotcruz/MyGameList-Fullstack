package com.caiotcruz.mygamelist.steam;

import com.caiotcruz.mygamelist.model.*;
import com.caiotcruz.mygamelist.service.*;
import com.caiotcruz.mygamelist.client.RawgClient;
import com.caiotcruz.mygamelist.infra.security.RateLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.core.io.ClassPathResource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SteamDatabaseTest {
    private void setup(SingleConnectionDataSource ds) throws Exception {
        var db=new JdbcTemplate(ds);
        db.execute("""
            ALTER TABLE tb_users ADD COLUMN enabled boolean DEFAULT true, ADD COLUMN show_explicit boolean DEFAULT false;
            CREATE TEMP TABLE tb_custom_lists(id bigint PRIMARY KEY);
            CREATE TEMP TABLE tb_activities(id bigint PRIMARY KEY,is_private boolean);
            CREATE TEMP TABLE tb_user_game_list(game_id bigint,user_id bigint,is_hidden boolean DEFAULT false);
            CREATE TEMP TABLE tb_games(id bigint,rawg_id bigint);
            CREATE TEMP TABLE tb_user_blocks(blocker_id bigint,blocked_id bigint);
            CREATE TEMP TABLE tb_content_ratings(rawg_id bigint,manual text,detected text);
            """);
        for(String name:List.of("018_steam","019_social_steam","019_social_steam"))
            db.execute(new String(new ClassPathResource("db/"+name+".sql").getContentAsByteArray(),
                    java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test @EnabledIfEnvironmentVariable(named="MGL_STEAM_TEST_JDBC", matches="jdbc:postgresql:.*")
    void privateSnapshotsAndUnlink() throws Exception {
        try(var ds=new SingleConnectionDataSource(System.getenv("MGL_STEAM_TEST_JDBC"),true)){
            var db=new JdbcTemplate(ds);
            db.execute("CREATE TEMP TABLE tb_users(id bigint PRIMARY KEY)");
            db.execute("SET search_path TO pg_temp");
            setup(ds);
            var migration=new String(new ClassPathResource("db/018_steam.sql").getContentAsByteArray(),java.nio.charset.StandardCharsets.UTF_8);
            db.execute(migration);db.execute(migration);
            db.update("INSERT INTO tb_users VALUES(1),(2)");
            var api=mock(SteamApi.class);
            var owner=new User();owner.setId(1L);
            var other=new User();other.setId(2L);
            var app=new SteamApi.Owned(42,"Lunar",600L);
            String steam="76561198000000001";
            UUID run=UUID.randomUUID();
            db.update("INSERT INTO tb_steam_link(user_id,steam_id,state,run_id) VALUES(1,?,'RUNNING',?)",steam,run);
            var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
            var lists=mock(UserGameListService.class);
            var sync=new SteamSync(db,tx,api,mock(RawgClient.class),mock(GameService.class),lists,
                mock(RateLimits.class),mock(UserLocks.class));
            var ctrl=new SteamController(db,api,sync);
            var game=new Game();game.setRawgId(70L);
            assertTrue(sync.save(1L,run,app,List.of(new SteamApi.Badge("Won",true)),game));
            verify(lists).importSteam(1L,game,true);
            assertTrue(sync.save(1L,run,new SteamApi.Owned(42,"Lunar",601L),List.of(),game));
            assertTrue(ctrl.details(other,70L,null,"",0).isEmpty());
            assertNull(ctrl.details(owner,null,null,"",0).get(0).minutes());
            assertEquals(1,ctrl.details(owner,null,null,"",0).size());
            assertEquals(601L,ctrl.details(owner,70L,null,"",0).get(0).minutes());
            assertEquals(steam,ctrl.status(owner).steamId());
            var games=mock(GameService.class);
            when(games.getGameContent(70L)).thenReturn(game);
            when(api.library(steam)).thenReturn(List.of(app));
            when(api.achievements(steam,42)).thenReturn(List.of(new SteamApi.Badge("Won",true)));
            var worker=new SteamSync(db,tx,api,mock(RawgClient.class),games,lists,
                mock(RateLimits.class),mock(UserLocks.class));
            worker.process(1L,steam,run);
            assertEquals("DONE",ctrl.status(owner).state());
            assertEquals(600L,ctrl.details(owner,null,42L,"",0).get(0).minutes());
            assertNotNull(ctrl.details(owner,null,42L,"",0).get(0).badges());
            db.update("INSERT INTO tb_games VALUES(10,70)");
            db.update("INSERT INTO tb_user_game_list VALUES(10,1,false)");
            assertTrue(ctrl.available(other,1).isEmpty());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->ctrl.progress(other,1,70));
            ctrl.visibility(owner,true);
            assertEquals(List.of(70L),ctrl.available(other,1));
            assertEquals(600L,ctrl.progress(other,1,70).minutes());
            db.update("UPDATE tb_user_game_list SET is_hidden=true");
            assertTrue(ctrl.available(other,1).isEmpty());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->ctrl.progress(other,1,70));
            db.update("UPDATE tb_user_game_list SET is_hidden=false");
            db.update("INSERT INTO tb_user_blocks VALUES(2,1)");
            assertTrue(ctrl.available(other,1).isEmpty());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->ctrl.progress(other,1,70));
            db.update("UPDATE tb_steam_link SET heartbeat=now()-interval '2 minutes'");
            var fast=UUID.randomUUID();
            worker.claim(1,fast,false);
            worker.process(1,steam,fast);
            assertEquals(1,ctrl.status(owner).reused());
            verify(api,times(1)).achievements(steam,42);
            db.update("UPDATE tb_steam_link SET heartbeat=now()-interval '2 minutes'");
            var full=UUID.randomUUID();
            worker.claim(1,full,true);
            worker.process(1,steam,full);
            verify(api,times(2)).achievements(steam,42);
            assertEquals(0,ctrl.status(owner).reused());
            ctrl.unlink(owner);
            assertFalse(sync.save(1L,run,app,null,game));
            assertTrue(ctrl.details(owner,null,null,"",0).isEmpty());
        }
    }

    @Test @EnabledIfEnvironmentVariable(named="MGL_STEAM_TEST_JDBC", matches="jdbc:postgresql:.*")
    void largeLibraryRecoversWithoutRefetchingCompletedTitles() throws Exception {
        try(var ds=new SingleConnectionDataSource(System.getenv("MGL_STEAM_TEST_JDBC"),true)){
            var db=new JdbcTemplate(ds);
            db.execute("CREATE TEMP TABLE tb_users(id bigint PRIMARY KEY)");
            db.execute("SET search_path TO pg_temp");
            setup(ds);
            db.execute(new String(new ClassPathResource("db/018_steam.sql").getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8));
            db.update("INSERT INTO tb_users VALUES(1)");
            String steam="76561198000000001";
            db.update("INSERT INTO tb_steam_link(user_id,steam_id) VALUES(1,?)",steam);
            var api=mock(SteamApi.class);
            var sync=new SteamSync(db,new TransactionTemplate(new DataSourceTransactionManager(ds)),api,
                mock(RawgClient.class),mock(GameService.class),mock(UserGameListService.class),
                mock(RateLimits.class),mock(UserLocks.class)){
                @Override void pause(long millis){}
            };
            var user=new User();user.setId(1L);
            var ctrl=new SteamController(db,api,sync);
            var library=java.util.stream.LongStream.rangeClosed(1,600)
                .mapToObj(i->new SteamApi.Owned(i,"Game "+i,i)).toList();
            when(api.library(steam)).thenReturn(library);
            when(api.achievements(steam,300)).thenThrow(new SteamApi.Failure(503)).thenReturn(List.of());
            var first=UUID.randomUUID();
            sync.claim(1,first,false);
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->sync.claim(1,UUID.randomUUID(),false));
            sync.process(1,steam,first);
            assertEquals("PARTIAL",ctrl.status(user).state());
            assertEquals(599,ctrl.status(user).processed());
            db.update("UPDATE tb_steam_link SET heartbeat=now()-interval '2 minutes'");
            var second=UUID.randomUUID();
            sync.claim(1,second,false);
            sync.process(1,steam,second);
            assertEquals("DONE",ctrl.status(user).state());
            assertEquals(600,ctrl.status(user).processed());
            assertEquals(600,db.queryForObject("SELECT count(*) FROM tb_steam_game",Integer.class));
            verify(api,times(601)).achievements(eq(steam),anyLong());
            verify(api,times(2)).achievements(steam,300);
            db.update("UPDATE tb_steam_link SET heartbeat=now()-interval '2 minutes'");
            var repeat=UUID.randomUUID();
            sync.claim(1,repeat,false);
            sync.process(1,steam,repeat);
            assertEquals("DONE",ctrl.status(user).state());
            assertEquals(600,ctrl.status(user).reused());
            verify(api,times(601)).achievements(eq(steam),anyLong());
            db.update("UPDATE tb_steam_link SET heartbeat=now()-interval '2 minutes'");
            var changed=new ArrayList<>(library);
            changed.set(0,new SteamApi.Owned(1,"Game 1",1234L));
            when(api.library(steam)).thenReturn(changed);
            when(api.achievements(steam,1)).thenThrow(new SteamApi.Failure(429));
            var third=UUID.randomUUID();
            sync.claim(1,third,false);
            sync.process(1,steam,third);
            assertEquals("LIMIT",ctrl.status(user).state());
            assertEquals(599,ctrl.status(user).reused());
            verify(api,times(602)).achievements(eq(steam),anyLong());
            assertEquals(600,db.queryForObject("SELECT count(*) FROM tb_steam_game",Integer.class));
        }
    }
}
