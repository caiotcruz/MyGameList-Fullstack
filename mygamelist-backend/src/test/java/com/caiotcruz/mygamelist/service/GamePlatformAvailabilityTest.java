package com.caiotcruz.mygamelist.service;
import com.caiotcruz.mygamelist.client.RawgClient;
import com.caiotcruz.mygamelist.dto.GameDetailsDTO;
import com.caiotcruz.mygamelist.model.enums.GamePlatform;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class GamePlatformAvailabilityTest {
 GameDetailsDTO read(String value){return JsonMapper.builder().build().readValue(value,GameDetailsDTO.class);}
 @Test void nintendoExclusive(){
  var options=GamePlatformAvailability.from(read("""
   {"platforms":[{"platform":{"slug":"nintendo-switch"}}],"parent_platforms":[{"platform":{"slug":"nintendo"}}],"stores":[{"store":{"slug":"steam"}}]}
   """));
  assertTrue(options.known());assertEquals(List.of(GamePlatform.NINTENDO),options.platforms());
 }
 @Test void pcOnlyOffersConfirmedStores(){
  var options=GamePlatformAvailability.from(read("""
   {"parent_platforms":[{"platform":{"slug":"pc"}},{"platform":{"slug":"playstation"}}],"stores":[{"store":{"slug":"steam"}}]}
   """));
  assertTrue(options.platforms().containsAll(List.of(GamePlatform.PC,GamePlatform.PLAYSTATION,GamePlatform.STEAM)));
  assertFalse(options.platforms().contains(GamePlatform.EPIC_GAMES));assertFalse(options.platforms().contains(GamePlatform.XBOX));
 }
 @Test void detailedPlatformsAreGrouped(){
  var options=GamePlatformAvailability.from(read("""
   {"platforms":[{"platform":{"slug":"xbox-one"}},{"platform":{"slug":"xbox-series-x"}},{"platform":{"slug":"android"}},{"platform":{"slug":"ios"}}]}
   """));
  assertEquals(2,options.platforms().size());assertTrue(options.platforms().containsAll(List.of(GamePlatform.XBOX,GamePlatform.MOBILE)));
 }
 @Test void missingMetadataAllowsAllButOtherFamilyDoesNot(){
  var missing=GamePlatformAvailability.from(read("{}"));assertFalse(missing.known());assertEquals(GamePlatform.values().length,missing.platforms().size());
  var other=GamePlatformAvailability.from(read("{\"parent_platforms\":[{\"platform\":{\"slug\":\"atari\"}}]}"));
  assertTrue(other.known());assertEquals(List.of(GamePlatform.OTHER),other.platforms());
 }
 @Test void serviceRejectsInvalidPlatformAndAllowsNull(){
  var rawg=mock(RawgClient.class);var service=new GameService(null,null,rawg,null,null,null,null,null,ContentFixture.open());
  when(rawg.getGameDetails(null,1L)).thenReturn(read("{\"parent_platforms\":[{\"platform\":{\"slug\":\"nintendo\"}}]}"));
  service.validatePlatform(1L,null);service.validatePlatform(1L,GamePlatform.NINTENDO);
  assertEquals(400,assertThrows(ResponseStatusException.class,()->service.validatePlatform(1L,GamePlatform.XBOX)).getStatusCode().value());
 }
 @Test void upstreamFailureDoesNotAllowAll(){
  var rawg=mock(RawgClient.class);var service=new GameService(null,null,rawg,null,null,null,null,null,ContentFixture.open());
  when(rawg.getGameDetails(null,1L)).thenThrow(new IllegalStateException());
  assertEquals(503,assertThrows(ResponseStatusException.class,()->service.getPlatformOptions(1L)).getStatusCode().value());
 }

 @Test void concretePlatformsTakePriorityOverConflictingParentsAndStores(){
  var options=GamePlatformAvailability.from(read("""
   {"name":"Fixture","platforms":[{"platform":{"name":"Nintendo Switch"}}],
    "parent_platforms":[{"platform":{"slug":"pc"}}],"stores":[{"store":{"slug":"steam"}}]}
   """));
  assertEquals(List.of(GamePlatform.NINTENDO),options.platforms());
 }
 @Test void knownTitlesSurviveIncompleteOrContradictoryData(){
  var zelda=GamePlatformAvailability.from(read("""
   {"name":"The Legend of Zelda: Breath of the Wild","platforms":[],"stores":[{"store":{"slug":"gog"}}]}
   """));
  assertEquals(List.of(GamePlatform.NINTENDO),zelda.platforms());
  var gta=GamePlatformAvailability.from(read("""
   {"name":"Grand Theft Auto VI","platforms":[{"platform":{"slug":"pc"}}]}
   """));
  assertEquals(List.of(GamePlatform.PLAYSTATION,GamePlatform.XBOX),gta.platforms());
  assertFalse(GamePlatformAvailability.from(read("""
   {"name":"Grand Theft Auto VI Fan Project"}
   """)).known());
 }
 @Test void idOnlyAndStoreOnlyDoNotUnlockEveryOption(){
  assertEquals(List.of(GamePlatform.NINTENDO),GamePlatformAvailability.from(read("""
   {"platforms":[{"platform":{"id":7}}]}
   """)).platforms());
  assertEquals(List.of(GamePlatform.PLAYSTATION),GamePlatformAvailability.from(read("""
   {"stores":[{"store":{"name":"PlayStation Store"}}]}
   """)).platforms());
 }
}
