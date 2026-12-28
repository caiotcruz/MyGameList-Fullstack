package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.AddGameDTO;
import com.caiotcruz.mygamelist.model.*;
import com.caiotcruz.mygamelist.model.enums.*;
import com.caiotcruz.mygamelist.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameEntryPrivacyTest {
    final UserGameListRepository lists=mock(UserGameListRepository.class);
    final GameService games=mock(GameService.class);
    final UserRepository users=mock(UserRepository.class);
    final ActivityRepository activities=mock(ActivityRepository.class);
    final LevelService levels=mock(LevelService.class);
    final UserGameListService service=new UserGameListService(lists,games,users,activities,levels,mock(ReviewVoteRepository.class),mock(UserLocks.class));
    User user; Game game; UserGameList entry;
    @BeforeEach void setup(){
        user=new User();user.setId(1L);user.setEmail("owner@example.test");
        game=new Game();game.setId(2L);game.setRawgId(22L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user,null,user.getAuthorities()));
        when(users.findByEmail(user.getEmail())).thenReturn(user);when(games.getGameContent(22L)).thenReturn(game);
        entry=new UserGameList();entry.setId(3L);entry.setUser(user);entry.setGame(game);entry.setStatus(GameStatus.COMPLETED);entry.setReview("Personal journal");entry.setPlatform(GamePlatform.STEAM);
        when(lists.findByUserAndGame(user,game)).thenReturn(Optional.of(entry));when(lists.save(any())).thenAnswer(call->call.getArgument(0));
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    @Test void hidingRetiresSnapshotsWithoutChangingExperience(){
        service.addGameToList(new AddGameDTO(22L,null,null,null,null,null,true,null,false));
        assertTrue(entry.isHidden());assertEquals(GamePlatform.STEAM,entry.getPlatform());assertEquals("Personal journal",entry.getReview());
        verify(activities).makePrivate(1L,2L);verify(activities,never()).save(any());verifyNoInteractions(levels);
    }
    @Test void favoriteOnlyPreservesHiddenPlatformAndReview(){
        entry.setHidden(true);
        service.addGameToList(new AddGameDTO(22L,null,null,null,true,null));
        assertTrue(entry.isHidden());assertTrue(entry.isFavorite());assertEquals(GamePlatform.STEAM,entry.getPlatform());assertEquals("Personal journal",entry.getReview());verifyNoInteractions(levels);
    }
    @Test void explicitNullClearsPlatform(){
        service.addGameToList(new AddGameDTO(22L,null,null,null,null,null,null,null,true));
        assertNull(entry.getPlatform());verify(activities,never()).save(any());
    }
    @Test void privateNewGameDoesNotPublishReviewOrActivity(){
        when(lists.findByUserAndGame(user,game)).thenReturn(Optional.empty());
        var saved=service.addGameToList(new AddGameDTO(22L,GameStatus.COMPLETED,9,"Private",false,false,true,GamePlatform.NINTENDO,true));
        assertTrue(saved.isHidden());assertEquals(GamePlatform.NINTENDO,saved.getPlatform());verify(activities,never()).save(any());
    }
    @Test void publicEventsCarrySelectedPlatform(){
        service.addGameToList(new AddGameDTO(22L,GameStatus.PLAYING,null,null,null,null,false,GamePlatform.XBOX,true));
        verify(activities).save(argThat(a->a.getPlatform()==GamePlatform.XBOX && !a.isPrivateEntry()));
    }
    @Test void makingPublicPublishesCurrentSnapshotOnceWithoutChangingExperience(){
        entry.setHidden(true);entry.setScore(9);entry.setSpoiler(true);
        service.addGameToList(new AddGameDTO(22L,null,null,null,null,null,false,null,false));
        var captor=org.mockito.ArgumentCaptor.forClass(Activity.class);
        verify(activities,times(4)).save(captor.capture());
        var events=captor.getAllValues();
        assertEquals(1,events.stream().map(Activity::getGroupId).distinct().count());
        assertTrue(events.stream().allMatch(a->!a.isPrivateEntry() && a.isSpoiler() && a.getPlatform()==GamePlatform.STEAM));
        assertTrue(events.stream().anyMatch(a->a.getType()==ActivityType.REVIEWED && "Personal journal".equals(a.getDetail())));
        assertFalse(entry.isHidden());verifyNoInteractions(levels);
        clearInvocations(activities);
        service.addGameToList(new AddGameDTO(22L,null,null,null,null,null,false,null,false));
        verifyNoInteractions(activities);verifyNoInteractions(levels);
    }
    @Test void revealUsesEditedValuesAndDoesNotPublishDeletedReview(){
        entry.setHidden(true);entry.setScore(9);
        service.addGameToList(new AddGameDTO(22L,GameStatus.PLAYING,0,"",null,false,false,GamePlatform.XBOX,true));
        var captor=org.mockito.ArgumentCaptor.forClass(Activity.class);
        verify(activities,times(2)).save(captor.capture());
        assertTrue(captor.getAllValues().stream().allMatch(a->a.getPlatform()==GamePlatform.XBOX && !a.isSpoiler()));
        assertTrue(captor.getAllValues().stream().anyMatch(a->a.getType()==ActivityType.CHANGED_STATUS && "PLAYING".equals(a.getDetail())));
    }
    @Test void steamPlanRevealedWithoutRatingStillPublishesASingleGroup(){
        entry.setHidden(true);entry.setStatus(GameStatus.PLAN_TO_PLAY);entry.setReview(null);
        var reveal=new AddGameDTO(22L,null,null,null,null,null,false,null,false);
        service.addGameToList(reveal);
        service.addGameToList(reveal);
        var events=org.mockito.ArgumentCaptor.forClass(Activity.class);
        var ordered=inOrder(activities);
        ordered.verify(activities).makePrivate(1L,2L);
        ordered.verify(activities,times(2)).save(events.capture());
        ordered.verify(activities).flush();
        ordered.verifyNoMoreInteractions();
        assertEquals(1,events.getAllValues().stream().map(Activity::getGroupId).distinct().count());
        assertTrue(events.getAllValues().stream().anyMatch(e->e.getType()==ActivityType.ADDED_TO_LIST));
        verifyNoInteractions(levels);
    }
    @Test void invalidNewPlatformDoesNotSaveOrPublish(){
        doThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"Unavailable"))
            .when(games).validatePlatform(22L,GamePlatform.XBOX);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.addGameToList(
            new AddGameDTO(22L,null,null,null,null,null,null,GamePlatform.XBOX,true)));
        verify(lists,never()).save(any());verifyNoInteractions(activities,levels);
    }
    @Test void unchangedLegacyPlatformDoesNotRequireCatalogLookup(){
        service.addGameToList(new AddGameDTO(22L,null,null,null,null,null,null,GamePlatform.STEAM,true));
        verify(games,never()).validatePlatform(any(),any());assertEquals(GamePlatform.STEAM,entry.getPlatform());
    }
}
