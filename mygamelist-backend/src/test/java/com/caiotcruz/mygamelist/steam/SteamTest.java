package com.caiotcruz.mygamelist.steam;

import com.caiotcruz.mygamelist.model.*;
import com.caiotcruz.mygamelist.model.enums.*;
import com.caiotcruz.mygamelist.repository.*;
import com.caiotcruz.mygamelist.service.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import tools.jackson.databind.json.JsonMapper;

class SteamTest {
    @Test void validatesIdentityReturnAndSignedFieldsBeforeRemoteVerification() {
        var now=Instant.parse("2026-12-25T02:00:00Z");
        var m=new HashMap<String,String>();
        String id="https://steamcommunity.com/openid/id/76561198000000001";
        m.put("openid.ns",SteamApi.NS);
        m.put("openid.mode","id_res");
        m.put("openid.claimed_id",id);
        m.put("openid.identity",id);
        m.put("openid.op_endpoint",SteamApi.ENDPOINT);
        m.put("openid.return_to","callback");
        m.put("openid.response_nonce",now+"example");
        m.put("openid.signed","op_endpoint,claimed_id,identity,return_to,response_nonce,assoc_handle");
        assertTrue(SteamApi.valid(m,"callback",now));
        assertFalse(SteamApi.valid(m,"other",now));
        assertFalse(SteamApi.valid(m,"callback",now.plusSeconds(610)));
        m.put("openid.signed","op_endpoint,identity,return_to,response_nonce,assoc_handle");
        assertFalse(SteamApi.valid(m,"callback",now));
    }

    @Test void onlyExactAppIdConfirmsMatch() {
        assertTrue(SteamSync.matches("https://store.steampowered.com/app/42/Name/?lang=en",42));
        assertFalse(SteamSync.matches("https://store.steampowered.com/app/420/",42));
        assertFalse(SteamSync.matches("https://example.org/app/42",42));
    }

    @Test void privateIsNotEmptyAndTimeCanBeUnknown() {
        var mapper=JsonMapper.builder().build();
        assertThrows(SteamApi.Failure.class,()->SteamApi.parseGames(mapper.readTree("{}")));
        assertTrue(SteamApi.parseGames(mapper.readTree("{\"game_count\":0}")).isEmpty());
        assertNull(SteamApi.parseGames(mapper.readTree("""
            {"game_count":1,"games":[{"appid":42,"name":"Lunar"}]}
            """)).get(0).minutes());
    }

    @Test void platinumRequiresEveryAchievementAndAtLeastOne(){
        var won=new SteamApi.Badge("Won",true);
        assertTrue(SteamApi.perfect(List.of(won)));
        assertFalse(SteamApi.perfect(List.of(won,new SteamApi.Badge("Next",false))));
        assertFalse(SteamApi.perfect(List.of()));
        assertFalse(SteamApi.perfect(null));
    }

    @Test void preservesManualEntryAndNeverPublishesOrDuplicatesXp(){
        var users=mock(UserRepository.class);
        var user=new User();user.setId(1L);
        when(users.findById(1L)).thenReturn(Optional.of(user));
        var repo=mock(UserGameListRepository.class);
        var activities=mock(ActivityRepository.class);
        var xp=mock(LevelService.class);
        var service=new UserGameListService(repo,mock(GameService.class),users,activities,xp,
            mock(ReviewVoteRepository.class),mock(UserLocks.class));
        var game=new Game();
        var manual=new UserGameList();
        manual.setStatus(GameStatus.PLAYING);manual.setReview("Minha opinião");manual.setHidden(true);
        manual.setPlatform(GamePlatform.XBOX);manual.setFavorite(true);
        when(repo.findByUserAndGame(user,game)).thenReturn(Optional.of(manual));
        assertFalse(service.importSteam(1L,game,true));
        assertTrue(manual.isHidden() && manual.isFavorite());
        assertEquals(GameStatus.PLAYING,manual.getStatus());
        assertEquals("Minha opinião",manual.getReview());
        assertEquals(GamePlatform.XBOX,manual.getPlatform());
        verifyNoInteractions(xp);
        verify(repo,never()).save(any());
        when(repo.findByUserAndGame(user,game)).thenReturn(Optional.empty());
        assertTrue(service.importSteam(1L,game,false));
        verify(repo).save(argThat(x->x.getStatus()==GameStatus.PLAN_TO_PLAY && x.getPlatform()==GamePlatform.STEAM));
        verify(xp).applyDelta(eq(user),anyInt());
        verifyNoInteractions(activities);
    }
}
