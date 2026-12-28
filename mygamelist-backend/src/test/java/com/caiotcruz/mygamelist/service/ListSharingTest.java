package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.model.Activity;
import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.repository.ActivityRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ListSharingTest {
    @Test @EnabledIfEnvironmentVariable(named="MGL_STEAM_TEST_JDBC",matches="jdbc:postgresql:.*")
    void authorCanOnlySharePublicListsAndPrivacyRetiresShares(){
        try(var ds=new SingleConnectionDataSource(System.getenv("MGL_STEAM_TEST_JDBC"),true)){
            var db=new JdbcTemplate(ds);
            db.execute("""
              CREATE TEMP TABLE tb_users(id bigint,name text,enabled boolean);
              SET search_path TO pg_temp;
              CREATE TEMP TABLE tb_custom_lists(id bigint,owner_id bigint,title text,description text,
                  revision bigint,published boolean,updated_at timestamptz);
              CREATE TEMP TABLE tb_activities(custom_list_id bigint,detail text,is_private boolean);
              INSERT INTO tb_users VALUES (1,'A',true),(2,'B',true);
              INSERT INTO tb_custom_lists VALUES (7,1,'Favoritos','',0,true,now());
              """);
            var safety=mock(CommunitySafety.class);
            var user=new User();user.setId(2L);
            when(safety.me()).thenReturn(user);
            var repo=mock(ActivityRepository.class);
            when(repo.save(any(Activity.class))).thenAnswer(inv->{
                Activity post=inv.getArgument(0);
                assertTrue(post.isSpoiler());
                db.update("INSERT INTO tb_activities VALUES(?,?,false)",post.getCustomListId(),post.getDetail());
                post.setId(90L);
                return post;
            });
            var service=new CustomLists(db,safety,mock(UserLocks.class),mock(GameService.class),repo);
            var share=new CustomLists.Share(0L,"",true,false);
            assertThrows(ResponseStatusException.class,()->service.share(7,share));
            user.setId(1L);
            assertEquals(90L,service.share(7,share));
            assertEquals("Favoritos",db.queryForObject("SELECT detail FROM tb_activities",String.class));
            assertThrows(ResponseStatusException.class,()->service.share(7,share));
            service.edit(7,new CustomLists.Form("Favoritos","",false,0L));
            assertTrue(db.queryForObject("SELECT is_private AND detail IS NULL FROM tb_activities",Boolean.class));
            assertThrows(ResponseStatusException.class,()->service.share(7,new CustomLists.Share(1L,"",false,false)));
            verify(repo,times(1)).save(any());
        }
    }
}
