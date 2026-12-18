package com.caiotcruz.mygamelist.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.caiotcruz.mygamelist.client.RawgClient;
import com.caiotcruz.mygamelist.dto.RawgSearchResponse;
import com.caiotcruz.mygamelist.dto.GameSearchFilters;
import java.util.List;
class GameSearchTest {
 @Test void filtersWorkWithoutTitleAndAreForwardedOnEveryPage() {
  var rawg=mock(RawgClient.class);
  var service=new GameService(null,null,rawg,null,null,null,null,null,ContentFixture.open());
  when(rawg.filteredSearchGames(null,null,16,2,"puzzle","80,100","-metacritic"))
   .thenReturn(new RawgSearchResponse(0,List.of()));
  assertTrue(service.searchGames(" ",2,"puzzle",80,"-metacritic").isEmpty());
  verify(rawg).filteredSearchGames(null,null,16,2,"puzzle","80,100","-metacritic");
 }
 @Test void invalidFiltersNeverReachUpstream() {
  var rawg=mock(RawgClient.class);var service=new GameService(null,null,rawg,null,null,null,null,null,ContentFixture.open());
  assertThrows(IllegalArgumentException.class,()->service.searchGames("test",1,"unknown",null,null));
  assertThrows(IllegalArgumentException.class,()->service.searchGames("test",1,null,101,null));
  assertThrows(IllegalArgumentException.class,()->service.searchGames("test",1,null,-1,null));
  assertThrows(IllegalArgumentException.class,()->service.searchGames("test",1,null,null,"arbitrary"));
  assertThrows(IllegalArgumentException.class,()->service.searchGames("test",101,null,null,null));
  assertThrows(IllegalArgumentException.class,()->service.searchGames("x".repeat(201),1,null,null,null));
  verifyNoInteractions(rawg);
 }
 @Test void unfilteredSearchRemainsCompatible() {
  var rawg=mock(RawgClient.class);var service=new GameService(null,null,rawg,null,null,null,null,null,ContentFixture.open());
  when(rawg.searchGames(null,"zelda",16,1)).thenReturn(new RawgSearchResponse(0,List.of()));
  service.searchGames("zelda",1);verify(rawg).searchGames(null,"zelda",16,1);
  assertNull(new GameSearchFilters(null,null,null).metacriticRange());
  assertEquals("0,100",new GameSearchFilters(null,0,null).metacriticRange());
 }
 @Test void consoleResolvesUpstreamIdsAndCombinesWithOtherFilters(){
  var rawg=mock(RawgClient.class);var service=new GameService(null,null,rawg,null,null,null,null,null,ContentFixture.open());
  when(rawg.parentPlatforms(null,100)).thenReturn(new com.caiotcruz.mygamelist.dto.RawgParentPlatforms(List.of(
    new com.caiotcruz.mygamelist.dto.RawgParentPlatforms.Parent(27,"nintendo"),
    new com.caiotcruz.mygamelist.dto.RawgParentPlatforms.Parent(42,"playstation"))));
  when(rawg.searchByConsole(null,null,16,3,"puzzle","80,100","-metacritic","27")).thenReturn(new RawgSearchResponse(0,List.of()));
  assertTrue(service.searchGames("",3,"puzzle",80,"-metacritic","NINTENDO").isEmpty());
  verify(rawg).searchByConsole(null,null,16,3,"puzzle","80,100","-metacritic","27");
 }
 @Test void badOrUnavailableConsoleDoesNotSilentlyRunUnfilteredSearch(){
  var rawg=mock(RawgClient.class);var service=new GameService(null,null,rawg,null,null,null,null,null,ContentFixture.open());
  assertThrows(IllegalArgumentException.class,()->service.searchGames("",1,null,null,null,"NOT_A_CONSOLE"));
  verifyNoInteractions(rawg);
  when(rawg.parentPlatforms(null,100)).thenReturn(new com.caiotcruz.mygamelist.dto.RawgParentPlatforms(List.of()));
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.searchGames("",1,null,null,null,"XBOX"));
  verify(rawg,never()).searchByConsole(any(),any(),anyInt(),anyInt(),any(),any(),any(),any());
 }

}
