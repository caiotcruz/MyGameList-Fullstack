package com.caiotcruz.mygamelist;

import com.caiotcruz.mygamelist.model.*;
import com.caiotcruz.mygamelist.model.enums.*;
import com.caiotcruz.mygamelist.repository.*;
import com.caiotcruz.mygamelist.infra.security.TokenService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

// Explicit opt-in; never targets DATABASE_URL or an existing production database.
@EnabledIfEnvironmentVariable(named="RUN_CRITICAL_TESTS",matches="true")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
 "spring.datasource.url=jdbc:postgresql://localhost:5433/mygamelist_critical_tests",
 "spring.datasource.username=postgres", "spring.datasource.password=${DATABASE_PASSWORD}",
 "app.security.require-runtime-role=false", "app.community.migrate=true",
 "spring.jpa.hibernate.ddl-auto=create-drop", "app.mail.worker-enabled=false",
 "spring.rabbitmq.listener.simple.auto-startup=false", "spring.rabbitmq.dynamic=false",
 "management.server.port=0", "api.security.token.secret=local-integration-test-key-with-more-than-32-bytes",
 "app.outbox-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
 "api.rawg.key=unused-test-key", "spring.mail.username=test@example.test", "spring.mail.password=unused",
 "app.recommendations.metadata-enabled=false",
 "RECAP_PREVIEW_EMAIL=recap-test@example.test", "app.moderator-ids=", "app.owner-id=900000001"
})
class CriticalFlowsTest {
 @org.springframework.test.context.bean.override.mockito.MockitoBean
 com.caiotcruz.mygamelist.infra.security.RateLimits isolatedRateLimits;
 @org.springframework.test.context.bean.override.mockito.MockitoBean
 com.caiotcruz.mygamelist.client.RawgClient platformCatalog;
 @Autowired UserRepository users; @Autowired GameRepository games;
 @Autowired UserGameListRepository lists; @Autowired NotificationRepository notifications;
 @Autowired JdbcTemplate db; @Autowired TokenService tokens; @Autowired JsonMapper json; @Autowired Environment env;
 private final HttpClient http=HttpClient.newHttpClient();
 private User alice,bob,charlie; private Game game1,game2;
 @BeforeAll static void isolateJdbcFixtures(@Autowired JdbcTemplate testDb){
  // Hibernate recreates entity tables, but not the JDBC-only moderation history.
  assertEquals("mygamelist_critical_tests",testDb.queryForObject("SELECT current_database()",String.class));
  testDb.execute("TRUNCATE tb_avatars,tb_account_deletion,mail_outbox,tb_sanctions,tb_report_history,tb_staff_log,tb_staff,tb_content_ratings");
 }
 @BeforeEach void fixtures(){
  org.mockito.Mockito.when(platformCatalog.getGameDetails(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyLong()))
   .thenAnswer(call->new com.caiotcruz.mygamelist.dto.GameDetailsDTO(call.getArgument(1),"Fixture",null,null,null,null));
alice=user();bob=user();charlie=user();game1=game();game2=game();}
 User user(){String uid=UUID.randomUUID().toString();User u=new User();u.setName("u"+uid);u.setEmail(uid+"@example.test");u.setPassword("unused-password");u.setEnabled(true);return users.saveAndFlush(u);}
 Game game(){Game g=new Game();g.setRawgId(Math.abs(UUID.randomUUID().getMostSignificantBits()));g.setTitle("Integration fixture");return games.saveAndFlush(g);}
 record Result(int status,String body){}
 Result call(User user,String method,String path,Object body)throws Exception{
  var builder=HttpRequest.newBuilder(URI.create("http://localhost:"+env.getProperty("local.server.port")+path)).timeout(java.time.Duration.ofSeconds(20)).header("Authorization","Bearer "+tokens.generateToken(user));
  if(body==null)builder.method(method,HttpRequest.BodyPublishers.noBody());else builder.header("Content-Type","application/json").method(method,HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
  var response=http.send(builder.build(),HttpResponse.BodyHandlers.ofString());return new Result(response.statusCode(),response.body());
 }
 Result add(User u,Game g,boolean favorite)throws Exception{return call(u,"POST","/my-games",Map.of("rawgId",g.getRawgId(),"status","COMPLETED","isFavorite",favorite,"review","Uma review de teste"));}
 void ok(Result r){assertTrue(r.status>=200&&r.status<300,()->r.status+" "+r.body);}
 long xp(User user){User fresh=users.findById(user.getId()).orElseThrow();return (fresh.getLevel()-1L)*1000+fresh.getExperience();}
 List<Result> parallel(List<Callable<Result>> tasks)throws Exception{
  ExecutorService pool=Executors.newFixedThreadPool(8);CountDownLatch start=new CountDownLatch(1);
  try{var futures=new ArrayList<Future<Result>>();for(var task:tasks)futures.add(pool.submit(()->{start.await();return task.call();}));start.countDown();var results=new ArrayList<Result>();for(var future:futures)results.add(future.get(30,TimeUnit.SECONDS));return results;}finally{pool.shutdownNow();}
 }
 @Test void concurrentSameGameAwardsXpOnce()throws Exception{
  var tasks=new ArrayList<Callable<Result>>();for(int i=0;i<12;i++)tasks.add(()->add(alice,game1,false));
  parallel(tasks).forEach(this::ok);
  assertEquals(1,lists.findByUserId(alice.getId()).size());assertEquals(300,xp(alice));
 }
 @Test void concurrentDifferentGamesDoNotLoseXp()throws Exception{
  var tasks=new ArrayList<Callable<Result>>();for(int i=0;i<8;i++){Game game=game();tasks.add(()->add(alice,game,false));}
  parallel(tasks).forEach(this::ok);assertEquals(2400,xp(alice));
 }
 @Test void concurrentFavoritesLeaveExactlyOneAndDbRejectsTwo()throws Exception{
  ok(add(alice,game1,false));ok(add(alice,game2,false));
  var tasks=new ArrayList<Callable<Result>>();for(int i=0;i<12;i++){Game g=i%2==0?game1:game2;tasks.add(()->call(alice,"POST","/my-games",Map.of("rawgId",g.getRawgId(),"isFavorite",true)));}
  parallel(tasks).forEach(this::ok);
  assertEquals(1,lists.findByUserId(alice.getId()).stream().filter(UserGameList::isFavorite).count());assertEquals(600,xp(alice));
  assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->db.update("UPDATE tb_user_game_list SET is_favorite=true WHERE user_id=?",alice.getId()));
 }
 @Test void anotherUserCannotDeleteEntryOrReadPrivateConversation()throws Exception{
  ok(add(alice,game1,false));long id=lists.findByUserId(alice.getId()).get(0).getId();
  assertEquals(403,call(bob,"DELETE","/my-games/"+id,null).status);assertTrue(lists.existsById(id));assertEquals(0,xp(bob));
  ok(call(bob,"PUT","/safety/preferences",Map.of("messagePolicy","EVERYONE")));
  ok(call(alice,"POST","/messages/conversations/"+bob.getId(),Map.of("content","Private fixture")));
  var result=call(charlie,"GET","/messages/conversations/"+bob.getId(),null);ok(result);assertFalse(result.body.contains("Private fixture"));
 }
 @Test void notificationOwnershipIsEnforced()throws Exception{
  Notification n=new Notification(alice,bob,NotificationType.FOLLOW,null);notifications.saveAndFlush(n);
  ok(call(bob,"PUT","/notifications/"+n.getId()+"/read",null));assertFalse(notifications.findById(n.getId()).orElseThrow().isRead());
  ok(call(alice,"PUT","/notifications/"+n.getId()+"/read",null));assertTrue(notifications.findById(n.getId()).orElseThrow().isRead());
 }
 @Test void preferencesRequireRecipientsConsentAndKeepHistory()throws Exception{
  assertEquals(403,call(alice,"POST","/messages/conversations/"+bob.getId(),Map.of("content","hello")).status);
  ok(call(bob,"PUT","/safety/preferences",Map.of("messagePolicy","EVERYONE")));
  ok(call(alice,"POST","/messages/conversations/"+bob.getId(),Map.of("content","Consented history")));
  ok(call(bob,"PUT","/safety/preferences",Map.of("messagePolicy","NOBODY")));
  assertEquals(403,call(alice,"POST","/messages/conversations/"+bob.getId(),Map.of("content","denied")).status);
  var history=call(alice,"GET","/messages/conversations/"+bob.getId(),null);ok(history);assertTrue(history.body.contains("Consented history"));assertTrue(history.body.contains("\"canSend\":false"));
 }
 Map<String,Object> form(boolean published,int revision){
  return Map.of("title","Top RPG","description","Favoritos","published",published,"revision",revision);
 }
 @Test void customListOwnershipPrivacyAndInteractions()throws Exception{
  game1.setCoverUrl("https://example.org/cover.jpg");games.saveAndFlush(game1);
  var created=call(alice,"POST","/lists?game="+game1.getRawgId(),form(false,0));ok(created);
  String path="/lists/"+created.body;
  String cards="/lists?profile="+alice.getId();
  assertEquals(404,call(bob,"GET",path,null).status);
  assertEquals("[]",call(bob,"GET",cards,null).body);
  assertEquals(404,call(bob,"POST",path+"/comments",Map.of("body","No")).status);
  ok(call(alice,"PUT",path,form(true,1)));
  assertEquals(404,call(bob,"PUT",path,form(false,2)).status);
  assertEquals(404,call(bob,"DELETE",path+"?revision=2",null).status);
  var publicCards=call(bob,"GET",cards,null);ok(publicCards);
  assertTrue(publicCards.body.contains("cover.jpg"));
  assertTrue(lists.findByUser(alice).isEmpty());assertEquals(0,xp(alice));
  ok(call(bob,"PUT",path+"/like?liked=true",Map.of()));
  ok(call(bob,"POST",path+"/comments",Map.of("body","Nice!")));
  var detail=json.readTree(call(alice,"GET",path,null).body);
  assertEquals(1,detail.get("likes").asInt());
  var comment=detail.get("comments").get(0).get("id").asLong();
  assertEquals(404,call(charlie,"DELETE",path+"/comments/"+comment,null).status);
  ok(call(alice,"DELETE",path+"/comments/"+comment,null));
  ok(call(alice,"PUT","/safety/blocks/"+bob.getId(),null));
  assertEquals(403,call(bob,"GET",path,null).status);
  assertEquals(0,json.readTree(call(alice,"GET",path,null).body).get("likes").asInt());
  ok(call(alice,"DELETE",path+"?revision=2",null));
  assertEquals(404,call(alice,"GET",path,null).status);
 }
 @Test void customListsDoNotDiscloseHiddenGamesEvenAfterLibraryRemoval()throws Exception{
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"status","COMPLETED","isHidden",true)));
  var created=call(alice,"POST","/lists?game="+game1.getRawgId(),form(true,0));ok(created);
  String path="/lists/"+created.body;
  assertEquals(1,json.readTree(call(alice,"GET",path,null).body).get("items").size());
  assertEquals(0,json.readTree(call(bob,"GET",path,null).body).get("items").size());
  assertEquals(0,json.readTree(call(bob,"GET","/lists?profile="+alice.getId(),null).body).get(0).get("total").asInt());
  ok(call(alice,"DELETE","/my-games/"+lists.findByUser(alice).get(0).getId(),null));
  assertEquals(0,json.readTree(call(bob,"GET",path,null).body).get("items").size());
 }
 @Test void customListOrderValidatesDuplicatesAndStaleChanges()throws Exception{
  var created=call(alice,"POST","/lists",form(true,0));ok(created);
  String path="/lists/"+created.body;
  long a=game1.getRawgId(),b=game2.getRawgId();
  for(long game:List.of(a,b))ok(call(alice,"PUT",path+"/games/"+game,Map.of()));
  assertEquals(409,call(alice,"PUT",path+"/games/"+a,Map.of()).status);
  assertEquals(400,call(alice,"PUT",path+"/order",Map.of("revision",2,"ids",List.of(a,a))).status);
  ok(call(alice,"PUT",path+"/order",Map.of("revision",2,"ids",List.of(b,a))));
  assertEquals(409,call(alice,"PUT",path+"/order",Map.of("revision",2,"ids",List.of(a,b))).status);
  assertEquals(b,json.readTree(call(bob,"GET",path,null).body).get("items").get(0).get("rawgId").asLong());
  ok(call(alice,"DELETE",path+"/games/"+a,null));
 }
 void followForGame(User from,User to){
  db.update("INSERT INTO tb_follows(follower_id,followed_id,followed_at) VALUES(?,?,now())",from.getId(),to.getId());
 }
 UserGameList playedBy(User owner, Game game, GameStatus status, Integer score){
  var record=new UserGameList();
  record.setUser(owner);record.setGame(game);record.setStatus(status);record.setScore(score);
  record.setPlatform(GamePlatform.STEAM);
  return lists.saveAndFlush(record);
 }
 @Test void gameFriendsUseSessionAndNeverCountHiddenOrPlannedGames()throws Exception{
  String url="/games/"+game1.getRawgId()+"/friends";
  followForGame(alice,bob);followForGame(bob,alice);followForGame(alice,charlie);
  playedBy(alice,game1,GameStatus.COMPLETED,1);
  playedBy(user(),game1,GameStatus.COMPLETED,1);
  var entry=playedBy(bob,game1,GameStatus.PLATINUM,9);
  playedBy(charlie,game1,GameStatus.PLAYING,8);
  playedBy(bob,game2,GameStatus.PLAN_TO_PLAY,10);
  var first=call(alice,"GET",url,null);ok(first);
  var data=json.readTree(first.body);
  assertEquals("FRIENDS",data.get("scope").asString());
  assertEquals(1,data.get("friends").get("total").asInt());
  assertEquals(9,data.get("friends").get("average").asInt());
  assertEquals(8.5,data.get("following").get("average").asDouble());
  assertEquals("STEAM",data.get("players").get(0).get("platform").asString());
  assertFalse(first.body.contains(bob.getEmail()));
  var all=json.readTree(call(alice,"GET",url+"?scope=FOLLOWING",null).body);
  assertEquals(charlie.getId(),all.get("players").get(0).get("id").asLong());
  assertEquals(0,json.readTree(call(charlie,"GET",url,null).body).get("players").size());
  assertEquals(0,json.readTree(call(alice,"GET","/games/"+game2.getRawgId()+"/friends",null).body).get("following").get("total").asInt());
  entry.setHidden(true);lists.saveAndFlush(entry);
  var hidden=json.readTree(call(alice,"GET",url,null).body);
  assertEquals("FOLLOWING",hidden.get("scope").asString());
  assertTrue(hidden.get("friends").get("average").isNull());
  assertEquals(8,hidden.get("following").get("average").asInt());
  assertEquals(400,call(alice,"GET",url+"?page=-1",null).status);
 }
 @Test void gameFriendsApplyBothBlockDirectionsEvenWithStaleFollows()throws Exception{
  followForGame(alice,bob);followForGame(bob,alice);followForGame(alice,charlie);
  db.update("INSERT INTO tb_user_blocks(blocker_id,blocked_id,created_at) VALUES(?,?,now()),(?,?,now())",
       bob.getId(),alice.getId(),alice.getId(),charlie.getId());
  playedBy(bob,game1,GameStatus.COMPLETED,9);
  playedBy(charlie,game1,GameStatus.DROPPED,4);
  var result=call(alice,"GET","/games/"+game1.getRawgId()+"/friends",null);ok(result);
  assertEquals(0,json.readTree(result.body).get("following").get("total").asInt());
 }
 @Test void gameFriendsPageKeepsTheFullAverageAndUnratedPlayers()throws Exception{
  String url="/games/"+game1.getRawgId()+"/friends";
  for(int i=0;i<8;i++){
   var other=user();followForGame(alice,other);
   playedBy(other,game1,GameStatus.ON_HOLD,i==0?null:i-1);
  }
  var first=json.readTree(call(alice,"GET",url,null).body);
  var second=json.readTree(call(alice,"GET",url+"?page=1",null).body);
  assertEquals(6,first.get("players").size());
  assertEquals(2,second.get("players").size());
  assertEquals(6,second.get("following").get("rated").asInt());
  assertEquals(3.5,first.get("following").get("average").asDouble());
  assertEquals(first.get("following"),second.get("following"));
 }
 @Test void comparisonRespectsVisibilityAndSession()throws Exception{
  String path="/users/"+bob.getId()+"/comparison";
  assertEquals(400,call(bob,"GET",path,null).status);
  for(User owner:List.of(alice,bob)){
   for(Game game:List.of(game1,game2)){
    var entry=new UserGameList();
    entry.setUser(owner);entry.setGame(game);entry.setScore(9);
    entry.setStatus(game==game2 && owner==bob ? GameStatus.PLAN_TO_PLAY : GameStatus.COMPLETED);
    entry.setHidden(game==game1 && owner==bob);
    lists.saveAndFlush(entry);
   }
  }
  var hidden=call(alice,"GET",path,null);ok(hidden);
  var data=json.readTree(hidden.body);
  assertEquals(2,data.get("myTotal").asInt());
  assertEquals(0,data.get("theirTotal").asInt());
  assertEquals(0,data.get("common").size());
  var entry=lists.findByUserAndGame(bob,game1).orElseThrow();
  entry.setHidden(false);lists.saveAndFlush(entry);
  var visible=call(alice,"GET",path,null);ok(visible);
  assertEquals(1,json.readTree(visible.body).get("paired").asInt());
  ok(call(bob,"PUT","/safety/blocks/"+alice.getId(),null));
  assertEquals(403,call(alice,"GET",path,null).status);
  assertEquals(403,call(bob,"GET","/users/"+alice.getId()+"/comparison",null).status);
 }
 @Test void blockingIsBidirectionalAndPreventsInteractions()throws Exception{
  ok(add(bob,game1,false));long activity=db.queryForObject("SELECT MAX(id) FROM tb_activities WHERE user_id=?",Long.class,bob.getId());
  ok(call(alice,"PUT","/safety/blocks/"+bob.getId(),null));
  assertEquals(403,call(alice,"GET","/users/"+bob.getId(),null).status);
  assertEquals(403,call(bob,"GET","/community/users/"+alice.getId()+"/list",null).status);
  assertEquals(403,call(alice,"POST","/community/activities/"+activity+"/like",null).status);
  assertEquals(403,call(alice,"POST","/community/activities/"+activity+"/comments",Map.of("text","denied")).status);
  assertEquals(403,call(bob,"POST","/messages/conversations/"+alice.getId(),Map.of("content","denied")).status);
  ok(call(alice,"DELETE","/safety/blocks/"+bob.getId(),null));ok(call(alice,"GET","/users/"+bob.getId(),null));
 }
 @Test void reportsDoNotExposeThirdPartyMessagesOrModeratorQueue()throws Exception{
  ok(call(bob,"PUT","/safety/preferences",Map.of("messagePolicy","EVERYONE")));
  ok(call(alice,"POST","/messages/conversations/"+bob.getId(),Map.of("content","Private evidence")));
  long message=db.queryForObject("SELECT MAX(id) FROM tb_messages WHERE sender_id=?",Long.class,alice.getId());
  var body=Map.of("targetType","MESSAGE","targetId",message,"reason","SPAM","details","");
  assertEquals(404,call(charlie,"POST","/safety/reports",body).status);
  ok(call(bob,"POST","/safety/reports",body));ok(call(bob,"POST","/safety/reports",body));
  assertEquals(1L,db.queryForObject("SELECT COUNT(*) FROM tb_content_reports WHERE reporter_id=?",Long.class,bob.getId()).longValue());
  assertEquals(403,call(bob,"GET","/safety/moderation/reports",null).status);
  assertEquals(400,call(bob,"PUT","/safety/preferences",Map.of("messagePolicy","ADMIN")).status);
 }

 @Test void longReviewAndThemePersistAndOverflowIsRejected()throws Exception{
  String review="r".repeat(50000);
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"status","DROPPED","review",review)));
  assertEquals(review,lists.findByUserId(alice.getId()).get(0).getReview());
  assertEquals(400,call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"review",review+"x")).status);
  assertEquals(review,lists.findByUserId(alice.getId()).get(0).getReview());
  ok(call(alice,"PUT","/users/me",Map.of("bio","b".repeat(5000),"theme","TEAL")));
  User saved=users.findById(alice.getId()).orElseThrow();
  assertEquals(5000,saved.getBio().length());assertEquals(ThemePreference.TEAL,saved.getTheme());
  assertEquals(400,call(alice,"PUT","/users/me",Map.of("theme","ARBITRARY")).status);
  assertEquals(ThemePreference.TEAL,users.findById(bob.getId()).orElseThrow().getTheme());
 }
 @Test void hiddenEntriesArePrivateAcrossPublicSurfacesAndKeepOwnerAccess()throws Exception{
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"status","COMPLETED","score",9,"review","Private journal fixture","isHidden",true,"platform","STEAM","updatePlatform",true,"isFavorite",true)));
  long entry=lists.findByUserId(alice.getId()).get(0).getId();
  var own=call(alice,"GET","/community/users/"+alice.getId()+"/list",null);ok(own);assertTrue(own.body.contains("Private journal fixture"));assertTrue(own.body.contains("STEAM"));
  var publicList=call(bob,"GET","/community/users/"+alice.getId()+"/list",null);ok(publicList);assertEquals(0,json.readTree(publicList.body).size());
  var hub=call(bob,"GET","/games/"+game1.getRawgId()+"/hub",null);ok(hub);
  assertFalse(hub.body.contains("Private journal fixture"));assertEquals(0,json.readTree(hub.body).path("totalPlayers").asInt());assertEquals(0,json.readTree(hub.body).path("latestReviews").size());
  var mine=call(alice,"GET","/games/"+game1.getRawgId()+"/hub",null);ok(mine);assertTrue(json.readTree(mine.body).path("myHidden").asBoolean());assertEquals("STEAM",json.readTree(mine.body).path("myPlatform").asText());
  var achievements=call(bob,"GET","/community/users/"+alice.getId()+"/achievements",null);ok(achievements);assertEquals(0,json.readTree(achievements.body).size());
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM tb_activities WHERE user_id=?",Integer.class,alice.getId()));
  assertEquals(404,call(bob,"POST","/reviews/"+entry+"/vote",Map.of("type","LIKE")).status);
  assertEquals(404,call(bob,"POST","/safety/reports",Map.of("targetType","REVIEW","targetId",entry,"reason","SPAM","details","")).status);
  assertEquals(300,xp(alice));
 }
 @Test void hidingExistingEntryRevokesFeedInteractionsAndNotificationsWithoutResurrectingOldPosts()throws Exception{
  ok(add(alice,game1,false));long entry=lists.findByUserId(alice.getId()).get(0).getId();
  long activity=db.queryForObject("SELECT MAX(id) FROM tb_activities WHERE user_id=?",Long.class,alice.getId());
  ok(call(bob,"POST","/community/activities/"+activity+"/like",null));
  ok(call(bob,"POST","/community/activities/"+activity+"/comments",Map.of("text","Public comment fixture")));
  long comment=db.queryForObject("SELECT MAX(id) FROM tb_comments WHERE activity_id=?",Long.class,activity);
  long experience=xp(alice);
  var before=call(alice,"GET","/community/activities",null);ok(before);assertTrue(before.body.contains("Uma review de teste"));
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"isHidden",true)));
  assertEquals(experience,xp(alice));
  var feed=call(alice,"GET","/community/activities",null);ok(feed);assertFalse(feed.body.contains("Uma review de teste"));
  assertEquals(404,call(bob,"POST","/community/activities/"+activity+"/like",null).status);
  assertEquals(404,call(bob,"POST","/community/activities/"+activity+"/comments",Map.of("text","denied")).status);
  assertEquals(404,call(bob,"POST","/reviews/"+entry+"/vote",Map.of("type","LIKE")).status);
  assertEquals(404,call(charlie,"POST","/safety/reports",Map.of("targetType","COMMENT","targetId",comment,"reason","SPAM","details","")).status);
  assertEquals(404,call(charlie,"POST","/safety/reports",Map.of("targetType","ACTIVITY","targetId",activity,"reason","SPAM","details","")).status);
  var inbox=call(alice,"GET","/notifications",null);ok(inbox);assertEquals(0,json.readTree(inbox.body).size());
  assertTrue(notifications.findByUserOrderByCreatedAtDesc(alice).size()>0);
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"isHidden",false)));
  var restoredList=call(bob,"GET","/community/users/"+alice.getId()+"/list",null);ok(restoredList);assertTrue(restoredList.body.contains("Uma review de teste"));
  var after=call(alice,"GET","/community/activities",null);ok(after);assertTrue(after.body.contains("Uma review de teste"));
  assertEquals(experience,xp(alice));
  assertTrue(db.queryForObject("SELECT is_private FROM tb_activities WHERE id=?",Boolean.class,activity));
  assertEquals(1,db.queryForObject("SELECT COUNT(DISTINCT group_id) FROM tb_activities WHERE user_id=? AND is_private=false",Integer.class,alice.getId()));
  var revealTasks=new ArrayList<Callable<Result>>();
  for(int i=0;i<5;i++)revealTasks.add(()->call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"isHidden",false)));
  for(var result:parallel(revealTasks))ok(result);
  assertEquals(1,db.queryForObject("SELECT COUNT(DISTINCT group_id) FROM tb_activities WHERE user_id=? AND is_private=false",Integer.class,alice.getId()));
  assertEquals(experience,xp(alice));
  assertEquals(404,call(bob,"POST","/community/activities/"+activity+"/like",null).status);
 }
 @Test void platformCanBeNullClearedAndPreservedByFavoriteOnlyUpdates()throws Exception{
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"status","PLAYING","platform","BATTLE_NET")));
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"isFavorite",true)));
  assertEquals(GamePlatform.BATTLE_NET,lists.findByUserId(alice.getId()).get(0).getPlatform());
  var feed=call(alice,"GET","/community/activities",null);ok(feed);assertTrue(feed.body.contains("BATTLE_NET"));
  Map<String,Object> body=new HashMap<>();body.put("rawgId",game1.getRawgId());body.put("platform",null);body.put("updatePlatform",true);
  ok(call(alice,"POST","/my-games",body));assertNull(lists.findByUserId(alice.getId()).get(0).getPlatform());
  assertEquals(400,call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"platform","INVALID")).status);
  assertNull(lists.findByUserId(alice.getId()).get(0).getPlatform());
  ok(add(alice,game2,false));assertNull(lists.findByUserAndGame(alice,game2).orElseThrow().getPlatform());
 }
 @Test void concurrentHidingAndLikesCannotLeavePublicActivity()throws Exception{
  ok(add(alice,game1,false));long activity=db.queryForObject("SELECT MAX(id) FROM tb_activities WHERE user_id=?",Long.class,alice.getId());
  var tasks=new ArrayList<Callable<Result>>();
  tasks.add(()->call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"isHidden",true)));
  for(int i=0;i<6;i++)tasks.add(()->call(bob,"POST","/community/activities/"+activity+"/like",null));
  for(var result:parallel(tasks))assertTrue(result.status==200 || result.status==404,result.body);
  assertEquals(404,call(bob,"POST","/community/activities/"+activity+"/like",null).status);
  var feed=call(alice,"GET","/community/activities",null);ok(feed);assertEquals(0,json.readTree(feed.body).path("items").size());
 }

 @Test void publicPlatformCountsExcludeHiddenAndUnspecifiedEntries()throws Exception{
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"status","PLAN_TO_PLAY","platform","STEAM")));
  ok(call(bob,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"status","COMPLETED","platform","STEAM","isHidden",true)));
  ok(add(charlie,game1,false));
  var response=call(charlie,"GET","/games/"+game1.getRawgId()+"/hub",null);ok(response);
  var counts=json.readTree(response.body).path("platformCounts");assertEquals(1,counts.size());
  assertEquals("STEAM",counts.get(0).path("platform").asText());assertEquals(1,counts.get(0).path("users").asInt());
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"isHidden",true)));
  var hidden=call(charlie,"GET","/games/"+game1.getRawgId()+"/hub",null);ok(hidden);assertEquals(0,json.readTree(hidden.body).path("platformCounts").size());
 }
 @Test void profilePlatformSelectionIsExplicitPersistsAndCanBeCleared()throws Exception{
  ok(call(alice,"PUT","/users/me",Map.of("displayedPlatforms",List.of("STEAM","NINTENDO"))));
  var viewed=call(bob,"GET","/users/"+alice.getId(),null);ok(viewed);assertEquals(2,json.readTree(viewed.body).path("displayedPlatforms").size());
  ok(call(alice,"PUT","/users/me",Map.of("bio","A profile")));
  assertEquals(2,users.findById(alice.getId()).orElseThrow().getDisplayedPlatforms().size());
  assertTrue(users.findById(bob.getId()).orElseThrow().getDisplayedPlatforms().isEmpty());
  assertEquals(400,call(alice,"PUT","/users/me",Map.of("displayedPlatforms",List.of("INVALID"))).status);
  assertEquals(2,users.findById(alice.getId()).orElseThrow().getDisplayedPlatforms().size());
  ok(call(alice,"PUT","/users/me",Map.of("displayedPlatforms",List.of())));
  assertTrue(users.findById(alice.getId()).orElseThrow().getDisplayedPlatforms().isEmpty());
 }


 private static final String FEED="/community/activities";
 @Test void standalonePostOwnershipInteractionsAndDeletion() throws Exception {
  followForGame(bob,alice);
  var created=call(alice,"POST",FEED+"/posts",Map.of("text","Uma pergunta","spoiler",true));ok(created);
  String url=FEED+"/posts/"+created.body;
  var visible=call(bob,"GET",FEED+"?kind=POST&scope=FOLLOWING",null);ok(visible);
  assertTrue(visible.body.contains("Uma pergunta"));
  for(String suffix:List.of("?scope=MINE","?scope=FRIENDS","?hideSpoilers=true","?kind=REVIEWED"))
   assertFalse(call(bob,"GET",FEED+suffix,null).body.contains("Uma pergunta"));
  assertFalse(call(charlie,"GET",FEED,null).body.contains("Uma pergunta"));
  assertEquals(404,call(bob,"DELETE",url,null).status);
  assertEquals(404,call(bob,"PUT",url,Map.of("text","inválido")).status);
  ok(call(bob,"POST",FEED+"/"+created.body+"/like",null));
  ok(call(bob,"POST",FEED+"/"+created.body+"/comments",Map.of("text","Resposta")));
  assertTrue(call(alice,"GET","/notifications",null).body.contains("COMMENT"));
  ok(call(alice,"PUT",url,Map.of("text","Nova pergunta")));
  followForGame(alice,bob);
  var friends=call(bob,"GET",FEED+"?scope=FRIENDS&hideSpoilers=true",null);ok(friends);
  assertTrue(friends.body.contains("Nova pergunta") && friends.body.contains("Resposta"));
  ok(call(alice,"DELETE",url,null));
  assertFalse(call(bob,"GET",FEED,null).body.contains("Nova pergunta"));
  assertEquals(404,call(bob,"POST",FEED+"/"+created.body+"/like",null).status);
 }
 @Test void linkedPostUsesPublicLibraryAndFiltersKeepWholeGroups() throws Exception {
  var draft=Map.of("gameId",game1.getId(),"text","Dica de jogo");
  assertEquals(404,call(alice,"POST",FEED+"/posts",draft).status);
  ok(add(alice,game1,false));
  var review=call(alice,"GET",FEED+"?kind=REVIEWED",null);ok(review);
  assertTrue(review.body.contains("ADDED_TO_LIST") && review.body.contains("REVIEWED"));
  var anchor=json.readTree(review.body).get("items").get(0).get("id").asLong();
  assertEquals(404,call(alice,"DELETE",FEED+"/posts/"+anchor,null).status);
  ok(call(alice,"POST",FEED+"/posts",draft));
  followForGame(bob,alice);
  assertTrue(call(bob,"GET",FEED,null).body.contains("Dica de jogo"));
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"isHidden",true)));
  assertFalse(call(bob,"GET",FEED,null).body.contains("Dica de jogo"));
  assertEquals(404,call(alice,"POST",FEED+"/posts",draft).status);
 }
 @Test void postLimitsAndCursor() throws Exception {
  for(String text:List.of("   ","x".repeat(5001)))
   assertEquals(400,call(alice,"POST",FEED+"/posts",Map.of("text",text)).status);
  for(int i=0;i<21;i++)ok(call(alice,"POST",FEED+"/posts",Map.of("text","Mensagem "+i)));
  var page=json.readTree(call(alice,"GET",FEED+"?kind=POST",null).body);
  assertEquals(20,page.get("items").size());
  var last=json.readTree(call(alice,"GET",FEED+"?kind=POST&before="+page.get("nextCursor").asLong(),null).body);
  assertEquals(1,last.get("items").size());
  assertEquals("Mensagem 0",last.get("items").get(0).get("reviewText").asString());
 }

 private static final String DISCOVER="/community/discover";
 @Test void discoveryRanksAndExplainsPublicMatches() throws Exception {
  playedBy(alice,game1,GameStatus.PLAYING,9);
  playedBy(bob,game1,GameStatus.PLAYING,8);
  playedBy(charlie,game1,GameStatus.COMPLETED,5);
  playedBy(alice,game2,GameStatus.PLAN_TO_PLAY,8);
  playedBy(bob,game2,GameStatus.PLAYING,9);
  var result=call(alice,"GET",DISCOVER,null);ok(result);
  var items=json.readTree(result.body).get("items");
  assertEquals(bob.getId().longValue(),items.get(0).get("id").asLong());
  assertEquals(1,items.get(0).get("common").asInt());
  assertEquals(1,items.get(0).get("similar").asInt());
  assertEquals(1,items.get(0).get("together").asInt());
  assertEquals(game1.getRawgId().longValue(),items.get(0).get("rawgId").asLong());
  var playing=call(alice,"GET",DISCOVER+"?filter=PLAYING",null);ok(playing);
  assertEquals(1,json.readTree(playing.body).get("items").size());
  var my=lists.findByUserAndGame(alice,game1).orElseThrow();
  my.setHidden(true);lists.saveAndFlush(my);
  assertEquals(0,json.readTree(call(alice,"GET",DISCOVER+"?filter=COMMON",null).body).get("items").size());
  assertFalse(call(bob,"GET",DISCOVER+"?filter=COMMON",null).body.contains(alice.getName()));
 }
 @Test void discoveryProtectsNetworkAndSupportsSearch() throws Exception {
  followForGame(alice,charlie);followForGame(charlie,bob);
  var result=call(alice,"GET",DISCOVER+"?filter=NETWORK",null);ok(result);
  var item=json.readTree(result.body).get("items").get(0);
  assertEquals(bob.getName(),item.get("name").asString());
  assertEquals(charlie.getName(),item.get("via").get(0).get("name").asString());
  assertTrue(json.readTree(call(alice,"GET",DISCOVER+"?q="+charlie.getName(),null).body)
      .get("items").get(0).get("following").asBoolean());
  followForGame(alice,bob);
  assertEquals(0,json.readTree(call(alice,"GET",DISCOVER+"?filter=NETWORK",null).body).get("items").size());
  ok(call(bob,"PUT","/safety/blocks/"+alice.getId(),null));
  for(var pair:List.of(List.of(bob,alice),List.of(alice,bob))){
   var search=call(pair.get(0),"GET",DISCOVER+"?q="+pair.get(1).getName(),null);ok(search);
   assertEquals(0,json.readTree(search.body).get("items").size());
  }
 }
 @Test void discoveryPaginatesNewProfilesWithoutRepeats() throws Exception {
  for(int i=0;i<15;i++) user();
  var disabled=user();disabled.setEnabled(false);users.saveAndFlush(disabled);
  var result=call(alice,"GET",DISCOVER,null);ok(result);
  var first=json.readTree(result.body);
  assertEquals(12,first.get("items").size());
  assertFalse(result.body.contains(disabled.getName()));
  var second=call(alice,"GET",DISCOVER+"?cursor="+first.get("next").asString(),null);ok(second);
  assertTrue(json.readTree(second.body).get("items").size()>=3);
  for(var x:first.get("items"))assertFalse(second.body.contains(x.get("name").asString()));
  assertEquals(400,call(alice,"GET",DISCOVER+"?cursor=nope",null).status);
 }

 @Test void recapUsesOnlyOwnVisibleHistoryAndLastRating() throws Exception {
  ok(add(alice,game1,false));ok(add(alice,game2,false));ok(add(bob,game2,false));
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"score",7)));
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game1.getRawgId(),"score",9,"status","PLATINUM")));
  ok(call(alice,"POST","/my-games",Map.of("rawgId",game2.getRawgId(),"isHidden",true)));
  ok(call(alice,"POST",FEED+"/posts",Map.of("text","privileged text")));
  db.update("UPDATE tb_activities SET timestamp=timestamp '2024-02-10 12:00' WHERE user_id IN (?,?)",alice.getId(),bob.getId());
  db.update("UPDATE tb_activities SET timestamp=timestamp '2023-07-10 12:00' WHERE user_id=? AND type='POST'",alice.getId());
  var access=call(alice,"GET","/recap",null);ok(access);
  assertTrue(access.body.contains("2024") && access.body.contains("2023"));
  var result=call(alice,"GET","/recap/2024",null);ok(result);
  var story=json.readTree(result.body);
  for(String field:List.of("games","reviewed","completed","platinum","days","rated"))
    assertEquals(1,story.get(field).asInt(),field);
  assertEquals(9,story.get("average").asInt());
  assertEquals(1,story.get("months").get(1).asInt());
  assertEquals(0,story.get("posts").asInt());
  assertFalse(result.body.contains("Uma review"));
  var prior=call(alice,"GET","/recap/2023",null);ok(prior);
  assertEquals(1,json.readTree(prior.body).get("posts").asInt());
  assertFalse(prior.body.contains("privileged text"));
  assertEquals(0,json.readTree(call(charlie,"GET","/recap/2024",null).body).get("days").asInt());
 }
 @Test void recapPreviewIsAccountBoundAndExcludesFutureEvents() throws Exception {
  alice.setEmail("recap-test@example.test");users.saveAndFlush(alice);
  var year=java.time.LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")).getYear();
  var path="/recap/"+year+"?preview=true";
  assertEquals(403,call(bob,"GET",path,null).status);
  assertEquals(403,call(alice,"GET","/recap/"+(year+1),null).status);
  ok(add(alice,game1,false));
  ok(call(alice,"POST",FEED+"/posts",Map.of("text","future")));
  db.update("UPDATE tb_activities SET timestamp=? WHERE user_id=? AND type='POST'",java.time.LocalDateTime.now().plusHours(2),alice.getId());
  var result=call(alice,"GET",path,null);ok(result);
  var data=json.readTree(result.body);
  assertTrue(data.get("preview").asBoolean());
  assertEquals(1,data.get("games").asInt());
  assertEquals(0,data.get("posts").asInt());
 }

 @Test void explicitContentFollowsViewerAndNeverDeletesHistory() throws Exception {
  ok(add(alice,game1,true));
  followForGame(bob,alice);
  var post=call(alice,"POST",FEED+"/posts",Map.of("text","Restricted post","sensitive",true));
  ok(post);
  long id=game1.getRawgId();
  String list="/community/users/"+alice.getId()+"/list";
  String moderation="/safety/moderation/games/"+id;
  assertEquals(403,call(bob,"PUT",moderation,Map.of("rating","STANDARD")).status);
  db.update("INSERT INTO tb_content_ratings(rawg_id,detected) VALUES (?,'EXPLICIT')",id);
  for(User viewer:List.of(alice,bob)) {
   assertEquals(403,call(viewer,"GET","/games/"+id+"/hub",null).status);
   var hidden=call(viewer,"GET",list,null);ok(hidden);assertEquals("[]",hidden.body);
   var feed=call(viewer,"GET",FEED,null);ok(feed);
   assertFalse(feed.body.contains("Restricted post"));
   assertFalse(feed.body.contains("Uma review de teste"));
  }
  assertEquals(404,call(bob,"POST",FEED+"/"+post.body+"/like",null).status);
  ok(call(bob,"PUT","/safety/content",Map.of("showExplicit",true)));
  assertTrue(call(bob,"GET",list,null).body.contains("Uma review de teste"));
  assertTrue(call(bob,"GET",FEED,null).body.contains("Restricted post"));
  assertEquals("[]",call(alice,"GET","/my-games",null).body);
  ok(call(bob,"POST",FEED+"/"+post.body+"/like",null));
  assertEquals("[]",call(alice,"GET","/notifications",null).body);
  ok(call(bob,"PUT","/safety/content",Map.of("showExplicit",false)));
  assertEquals("[]",call(bob,"GET",list,null).body);
  assertTrue(lists.findByUserAndGame(alice,game1).isPresent());
 }

 @Test void calendarSharesRawgDataButNotViewerPreference() throws Exception {
  var month=java.time.YearMonth.now().toString();
  long id=game1.getRawgId();
  var page=new com.caiotcruz.mygamelist.dto.RawgReleases(2,List.of(
    new com.caiotcruz.mygamelist.dto.RawgReleases.Game(id,"Creampie Girls",month+"-01",false,"secret-cover",null),
    new com.caiotcruz.mygamelist.dto.RawgReleases.Game(game2.getRawgId(),"Until Dawn",month+"-02",false,null,null)));
  org.mockito.Mockito.when(platformCatalog.releases(org.mockito.Mockito.any(),org.mockito.Mockito.any(),
    org.mockito.Mockito.any(),org.mockito.Mockito.any(),org.mockito.Mockito.anyInt(),org.mockito.Mockito.anyInt())).thenReturn(page);
  var url="/games/releases?month="+month;
  ok(call(alice,"PUT","/safety/content",Map.of("showExplicit",true)));
  var open=call(alice,"GET",url,null);ok(open);assertTrue(open.body.contains("secret-cover"));
  var safe=call(bob,"GET",url,null);ok(safe);assertTrue(safe.body.contains("Until Dawn"));
  assertFalse(safe.body.contains("secret-cover"));
  db.update("UPDATE tb_content_ratings SET manual='STANDARD' WHERE rawg_id=?",id);
  assertTrue(call(bob,"GET",url,null).body.contains("secret-cover"));
 }

 @org.springframework.beans.factory.annotation.Autowired
 com.caiotcruz.mygamelist.service.ContentPolicy contentPolicy;

 @Test void existingLibraryAndCustomCoversAreProtectedAfterBackfill() throws Exception {
  game1.setDescription("A hentai game");
  game1.setCoverUrl("https://example.org/sensitive-cover.jpg");
  games.saveAndFlush(game1);
  ok(add(alice,game1,false));
  var created=call(alice,"POST","/lists?game="+game1.getRawgId(),form(true,0));ok(created);
  String path="/lists/"+created.body;
  contentPolicy.run(null);
  contentPolicy.run(null);
  var detail=call(bob,"GET",path,null);ok(detail);
  assertFalse(detail.body.contains("sensitive-cover"));
  assertFalse(call(bob,"GET","/lists?profile="+alice.getId(),null).body.contains("sensitive-cover"));
  ok(call(bob,"PUT","/safety/content",Map.of("showExplicit",true)));
  assertTrue(call(bob,"GET",path,null).body.contains("sensitive-cover"));
  assertEquals("[]",call(alice,"GET","/my-games",null).body);
 }

 @Test void filteredSearchCanContinueAndLegacyClientsStillGetAnArray() throws Exception {
  var raw=new ArrayList<com.caiotcruz.mygamelist.dto.GameResultDTO>();
  for(long id=100;id<116;id++) raw.add(new com.caiotcruz.mygamelist.dto.GameResultDTO(id,"Creampie Girls",null,null,null));
  org.mockito.Mockito.when(platformCatalog.searchGames(org.mockito.Mockito.any(),org.mockito.Mockito.eq("search"),
      org.mockito.Mockito.eq(16),org.mockito.Mockito.eq(1))).thenReturn(new com.caiotcruz.mygamelist.dto.RawgSearchResponse(25,raw));
  String url="/games/search?query=search";
  assertEquals("[]",call(alice,"GET",url,null).body);
  var response=call(bob,"GET",url+"&paged=true",null);ok(response);
  var result=json.readTree(response.body);
  assertTrue(result.get("more").asBoolean());
  assertEquals(0,result.get("items").size());
 }

 @Test void onlyOwnerManagesAdminsAndRevocationIsImmediate() throws Exception {
  User initial=user();
  db.update("UPDATE tb_users SET id=900000001 WHERE id=?",initial.getId());
  User owner=users.findById(900000001L).orElseThrow();
  assertEquals(403,call(owner,"POST","/account/deletion/request",Map.of()).status);
  String team="/safety/moderation/team";
  var promote=Map.of("expected","USER","role","ADMIN");
  var grant=Map.of("expected","USER","role","MODERATOR");
  assertEquals(403,call(alice,"PUT",team+"/"+bob.getId(),promote).status);
  ok(call(owner,"PUT",team+"/"+alice.getId(),promote));
  assertEquals(403,call(alice,"PUT",team+"/"+bob.getId(),promote).status);
  assertEquals(403,call(alice,"PUT",team+"/"+owner.getId(),grant).status);
  ok(call(alice,"PUT",team+"/"+bob.getId(),grant));
  assertEquals(403,call(bob,"GET",team,null).status);
  ok(call(bob,"GET","/safety/moderation/reports",null));
  ok(call(alice,"PUT",team+"/"+bob.getId(),Map.of("expected","MODERATOR","role","USER")));
  assertEquals(403,call(bob,"GET","/safety/moderation/reports",null).status);
  assertTrue(call(owner,"GET",team+"/log",null).body.contains(bob.getName()));
  assertTrue(call(owner,"GET",team+"?id="+alice.getId(),null).body.contains("ADMIN"));
 }

 @Test void reportConflictsHistoryAndRecusal() throws Exception {
  var admin=user();
  db.update("INSERT INTO tb_staff(user_id,role) VALUES (?,'MODERATOR'),(?,'ADMIN'),(?,'MODERATOR'),(?,'MODERATOR')",
      charlie.getId(),admin.getId(),alice.getId(),bob.getId());
  var submitted=call(alice,"POST","/safety/reports",Map.of("targetType","USER","targetId",bob.getId(),"reason","SPAM","details","private context"));
  ok(submitted);
  long id=json.readTree(submitted.body).get("id").asLong();
  String queue="/safety/moderation/reports",url=queue+"/"+id;
  var page=call(charlie,"GET",queue+"?number="+id+"&status=OPEN&type=USER&reason=SPAM",null);ok(page);
  assertTrue(page.body.contains(bob.getName()));assertFalse(page.body.contains("private context"));
  assertFalse(page.body.contains(alice.getName()));
  assertEquals(404,call(bob,"GET",url,null).status);
  var tracked=call(alice,"GET",url,null);ok(tracked);
  assertTrue(json.readTree(tracked.body).get("submitted_by_me").asBoolean());
  assertEquals(404,call(alice,"PUT",url,Map.of("status","REVIEWING","revision",0,"note","Self")).status);
  var claim=Map.of("status","REVIEWING","revision",0,"note","Iniciada");
  var results=parallel(List.of(()->call(charlie,"PUT",url,claim),()->call(admin,"PUT",url,claim)));
  assertEquals(1,results.stream().filter(x->x.status==409).count());
  assertEquals(1,results.stream().filter(x->x.status==200).count());
  ok(call(admin,"PUT",url,Map.of("status","RESOLVED","revision",1,"note","Concluída")));
  var reopen=Map.of("status","OPEN","revision",2,"note","Novo contexto");
  assertEquals(400,call(charlie,"PUT",url,reopen).status);
  ok(call(admin,"PUT",url,reopen));
  var detail=call(charlie,"GET",url,null);ok(detail);
  assertEquals(3,json.readTree(detail.body).get("history").size());
  assertTrue(detail.body.contains("private context"));
  assertFalse(call(alice,"GET",url,null).body.contains("Novo contexto"));
 }

 private static final String SANCTIONS="/safety/moderation/sanctions";
 private void grantAdmin(User u){
  db.update("INSERT INTO tb_staff(user_id,role) VALUES (?,'ADMIN')",u.getId());
 }
 private Map<String,Object> suspension(){
  return Map.of("kind","SUSPEND","days",7,"reason","Spam repetido","note","Somente equipe","expectedLastId",0);
 }
 @Test void suspensionLocksSessionsAndExpiresWithoutRestoringOldToken() throws Exception {
  grantAdmin(alice);
  bob.setPassword(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("TesteSenha123"));
  users.saveAndFlush(bob);
  String url=SANCTIONS+"/"+bob.getId();
  var credential=Map.of("email",bob.getEmail(),"password","TesteSenha123");
  ok(call(bob,"POST","/auth/login",credential));
  ok(call(alice,"POST",url,suspension()));
  assertEquals(401,call(bob,"GET","/safety/me",null).status);
  var denied=call(bob,"POST","/auth/login",credential);
  assertEquals(403,denied.status,denied.body);
  assertTrue(denied.body.contains("ACCOUNT_SUSPENDED") && denied.body.contains("Spam repetido"));
  assertFalse(denied.body.contains("Somente equipe"));
  var wrong=call(bob,"POST","/auth/login",Map.of("email",bob.getEmail(),"password","invalidPass"));
  assertFalse(wrong.body.contains("Spam repetido"));
  assertEquals(409,call(alice,"PUT","/safety/moderation/team/"+bob.getId(),Map.of("expected","USER","role","MODERATOR")).status);
  db.update("UPDATE tb_sanctions SET started_at=now()-interval '8 days',ends_at=now()-interval '1 day' WHERE user_id=?",bob.getId());
  db.update("UPDATE tb_users SET suspended_until=now()-interval '1 day' WHERE id=?",bob.getId());
  ok(call(bob,"POST","/auth/login",credential));
  assertEquals(401,call(bob,"GET","/safety/me",null).status);
  assertTrue(call(alice,"GET",SANCTIONS+"?filter=EXPIRED&userId="+bob.getId(),null).body.contains("EXPIRED"));
 }
 @Test void bansAreAuditableAndRevocationIsSpecific() throws Exception {
  grantAdmin(alice);
  String url=SANCTIONS+"/"+bob.getId();
  db.update("INSERT INTO tb_staff(user_id,role) VALUES (?,'MODERATOR')",charlie.getId());
  assertEquals(403,call(charlie,"GET",SANCTIONS,null).status);
  assertEquals(403,call(charlie,"POST",url,suspension()).status);
  assertEquals(403,call(alice,"POST",SANCTIONS+"/"+charlie.getId(),suspension()).status);
  assertEquals(403,call(alice,"POST",SANCTIONS+"/"+alice.getId(),suspension()).status);
  var ban=Map.of("kind","BAN","note","Caso confirmado","reason","Assédio","expectedLastId",0);
  var attempts=parallel(List.of(()->call(alice,"POST",url,ban),()->call(alice,"POST",url,ban)));
  assertEquals(1,attempts.stream().filter(a->a.status==409).count());
  assertEquals(1,attempts.stream().filter(a->a.status==200).count());
  assertEquals(401,call(bob,"GET","/safety/me",null).status);
  var state=call(alice,"GET",url,null);ok(state);
  long sid=json.readTree(state.body).get("activeId").asLong();
  assertTrue(json.readTree(state.body).get("banned").asBoolean());
  String revoke=url+"/"+sid+"/revoke";
  ok(call(alice,"POST",revoke,Map.of("note","Recurso aceito")));
  assertEquals(409,call(alice,"POST",revoke,Map.of("note","Repetida")).status);
  assertEquals(401,call(bob,"GET","/safety/me",null).status);
  ok(call(users.findById(bob.getId()).orElseThrow(),"GET","/safety/me",null));
  assertTrue(call(alice,"GET",SANCTIONS+"?filter=REVOKED&userId="+bob.getId(),null).body.contains("Recurso aceito"));
 }
 @Test void sanctionAndReportShareARevisionAndTransaction() throws Exception {
  grantAdmin(alice);
  var created=call(charlie,"POST","/safety/reports",Map.of("targetType","USER","targetId",bob.getId(),"reason","SPAM","details",""));
  long id=json.readTree(created.body).get("id").asLong();
  String path="/safety/moderation/reports/"+id;
  ok(call(alice,"PUT",path,Map.of("status","REVIEWING","revision",0,"note","Análise")));
  var payload=new HashMap<>(suspension());payload.put("reportId",id);payload.put("revision",0);
  assertEquals(409,call(alice,"POST",SANCTIONS+"/"+bob.getId(),payload).status);
  ok(call(bob,"GET","/safety/me",null));
  payload.put("revision",1);
  assertEquals(404,call(alice,"POST",SANCTIONS+"/"+charlie.getId(),payload).status);
  ok(call(alice,"POST",SANCTIONS+"/"+bob.getId(),payload));
  assertTrue(call(alice,"GET",path,null).body.contains("RESOLVED"));
  assertEquals(id,db.queryForObject("SELECT report_id FROM tb_sanctions WHERE user_id=?",Long.class,bob.getId()));
 }

 @Test void staffCanTrackTheirOwnReportsForPostsGameUpdatesAndMessages() throws Exception {
  grantAdmin(alice);
  var post=call(bob,"POST",FEED+"/posts",Map.of("text","Post livre"));ok(post);
  ok(add(bob,game1,false));
  long update=db.queryForObject("SELECT max(id) FROM tb_activities WHERE user_id=? AND game_id=?",Long.class,bob.getId(),game1.getId());
  ok(call(alice,"PUT","/safety/preferences",Map.of("messagePolicy","EVERYONE")));
  ok(call(bob,"POST","/messages/conversations/"+alice.getId(),Map.of("content","Mensagem teste")));
  long message=db.queryForObject("SELECT max(id) FROM tb_messages WHERE sender_id=?",Long.class,bob.getId());
  String queue="/safety/moderation/reports";
  for(var target:List.of(Map.entry("ACTIVITY",Long.parseLong(post.body)),Map.entry("ACTIVITY",update),Map.entry("MESSAGE",message))){
   var form=Map.of("targetType",target.getKey(),"targetId",target.getValue(),"reason","SPAM","details","Teste");
   var receipt=call(alice,"POST","/safety/reports",form);ok(receipt);
   long id=json.readTree(receipt.body).get("id").asLong();
   var page=call(alice,"GET",queue+"?status=OPEN&number="+id,null);ok(page);
   var body=json.readTree(page.body);
   assertEquals(1,body.get("counts").get("OPEN").asInt());
   assertTrue(body.get("items").get(0).get("submitted_by_me").asBoolean());
   assertEquals(id,body.get("items").get(0).get("id").asLong());
   ok(call(alice,"GET",queue+"/"+id,null));
   assertEquals(403,call(charlie,"GET",queue+"/"+id,null).status);
  }
  grantAdmin(bob);
  var hidden=call(bob,"GET",queue+"?number="+json.readTree(call(alice,"GET",queue+"?status=OPEN",null).body).get("items").get(0).get("id").asLong(),null);
  ok(hidden);assertEquals(0,json.readTree(hidden.body).get("total").asInt());
 }

 @Autowired com.caiotcruz.mygamelist.infra.messaging.OutboxCrypto outboxCrypto;
 String deletionCode(User user)throws Exception{
  ok(call(user,"POST","/account/deletion/request",Map.of()));
  var encrypted=db.queryForObject("SELECT body FROM mail_outbox WHERE account_id=?",String.class,user.getId());
  var pattern=java.util.regex.Pattern.compile("[0-9]{8}").matcher(outboxCrypto.decrypt(encrypted));
  assertTrue(pattern.find());return pattern.group();
 }
 Result confirmDeletion(User user,String code)throws Exception{
  return call(user,"POST","/account/deletion/confirm",Map.of("confirmation","EXCLUIR","code",code));
 }
 @Test void deletionRequiresCurrentCodeAndLimitsAttempts()throws Exception{
  var code=deletionCode(alice);
  assertEquals(429,call(alice,"POST","/account/deletion/request",Map.of()).status);
  assertEquals(400,confirmDeletion(bob,code).status);
  assertEquals(400,call(alice,"POST","/account/deletion/confirm",Map.of("confirmation","delete","code",code)).status);
  for(int i=0;i<5;i++)assertEquals(400,confirmDeletion(alice,code.equals("00000000")?"11111111":"00000000").status);
  assertEquals(400,confirmDeletion(alice,code).status);
  assertTrue(users.existsById(alice.getId()));
  var expired=deletionCode(bob);
  db.update("UPDATE tb_account_deletion SET expires_at=now() WHERE user_id=?",bob.getId());
  assertEquals(400,confirmDeletion(bob,expired).status);
 }
 @Test void permanentDeletionIsScopedAndOldTokenCannotAccessRecreatedAccount()throws Exception{
  ok(add(alice,game1,false));ok(add(bob,game1,false));
  ok(call(alice,"POST","/lists?game="+game1.getRawgId(),form(false,0)));
  ok(call(alice,"POST","/safety/reports",Map.of("targetType","USER","targetId",bob.getId(),"reason","SPAM","details","private")));
  for(var u:List.of(alice,bob))ok(call(u,"PUT","/safety/preferences",Map.of("messagePolicy","EVERYONE")));
  ok(call(alice,"POST","/messages/conversations/"+bob.getId(),Map.of("content","Remove this")));
  ok(call(bob,"POST","/messages/conversations/"+alice.getId(),Map.of("content","Keep this")));
  var chat=db.queryForObject("SELECT id FROM tb_conversations WHERE user_a_id=? OR user_b_id=?",Long.class,alice.getId(),alice.getId());
  ok(call(charlie,"POST","/safety/reports",Map.of("targetType","USER","targetId",bob.getId(),"reason","SPAM","details","")));
  db.update("UPDATE tb_content_reports SET reviewer_id=?,status='REVIEWING' WHERE reporter_id=?",alice.getId(),charlie.getId());
  ok(confirmDeletion(alice,deletionCode(alice)));
  assertEquals(1,db.queryForObject("SELECT count(*) FROM tb_content_reports WHERE reporter_id=? AND status='OPEN' AND reviewer_id IS NULL",Integer.class,charlie.getId()));
  assertFalse(users.existsById(alice.getId()));assertTrue(lists.findByUserId(alice.getId()).isEmpty());
  assertEquals(1,lists.findByUserId(bob.getId()).size());
  assertEquals(0,db.queryForObject("SELECT count(*) FROM mail_outbox WHERE account_id=?",Integer.class,alice.getId()));
  assertEquals(1,db.queryForObject("SELECT count(*) FROM tb_content_reports WHERE reporter_id IS NULL AND details='' AND reported_user_id=?",Integer.class,bob.getId()));
  String archive="/messages/conversations/-"+chat;
  var history=call(bob,"GET",archive,null);ok(history);
  assertTrue(history.body.contains("Keep this"));assertFalse(history.body.contains("Remove this"));
  assertEquals(404,call(charlie,"GET",archive,null).status);
  var replacement=user();replacement.setEmail(alice.getEmail());users.saveAndFlush(replacement);
  assertTrue(call(alice,"GET","/safety/me",null).status>=400);
  ok(call(replacement,"GET","/safety/me",null));
 }

 @Test void existingAccountsNeverInheritAnotherAcceptance()throws Exception{
  var path="/account/legal";
  String current=com.caiotcruz.mygamelist.service.LegalTerms.VERSION;
  assertNull(users.findById(alice.getId()).orElseThrow().getLegalVersion());
  assertEquals(400,call(alice,"POST",path,Map.of("acceptedVersion","old")).status);
  ok(call(alice,"POST",path,Map.of("acceptedVersion",current)));
  var receipt=call(alice,"GET",path,null);ok(receipt);
  assertTrue(receipt.body.contains(current));
  assertFalse(call(bob,"GET",path,null).body.contains(current));
  assertNull(users.findById(bob.getId()).orElseThrow().getLegalVersion());
 }

 @Test void emailRegistrationNeedsAnExplicitCurrentEdition()throws Exception{
  String email=UUID.randomUUID()+"@example.test";
  var form=new HashMap<String,String>();
  form.put("name","Legal"+alice.getId());form.put("password","Example!123456");form.put("email",email);
  assertEquals(400,call(alice,"POST","/auth/register",form).status);
  assertNull(users.findByEmail(email));
  var version=com.caiotcruz.mygamelist.service.LegalTerms.VERSION;
  form.put("acceptedVersion",version);
  ok(call(alice,"POST","/auth/register",form));
  assertEquals(version,users.findByEmail(email).getLegalVersion());
  assertNotNull(users.findByEmail(email).getLegalAcceptedAt());
 }

 String photo(int width)throws Exception{
  var image=new java.awt.image.BufferedImage(width,320,java.awt.image.BufferedImage.TYPE_INT_RGB);
  var bytes=new java.io.ByteArrayOutputStream();
  javax.imageio.ImageIO.write(image,"jpeg",bytes);
  // Insert a JPEG comment. It must be absent from the served version.
  byte[] original=bytes.toByteArray();
  bytes.reset();
  bytes.write(original,0,2);
  bytes.write(new byte[]{-1,-2,0,9});
  bytes.write("private".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
  bytes.write(original,2,original.length-2);
  return "data:image/jpeg;base64,"+Base64.getEncoder().encodeToString(bytes.toByteArray());
 }
 String avatarPath(User u){
  return "/users/avatars/"+users.findById(u.getId()).orElseThrow().getProfilePicture().substring(7);
 }
 @Test void photoIsReencodedProtectedAndRevocable()throws Exception{
  String data=photo(320);
  ok(call(alice,"PUT","/users/me",Map.of("profilePicture",data)));
  String path=avatarPath(alice);
  var get=HttpRequest.newBuilder(URI.create("http://localhost:"+env.getProperty("local.server.port")+path));
  var anon=http.send(get.GET().build(),HttpResponse.BodyHandlers.discarding());
  assertEquals(401,anon.statusCode());
  var response=http.send(get.header("Authorization","Bearer "+tokens.generateToken(bob)).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
  assertEquals(200,response.statusCode());
  assertEquals("image/jpeg",response.headers().firstValue("Content-Type").orElseThrow());
  assertEquals(320,javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(response.body())).getWidth());
  assertFalse(new String(response.body(),java.nio.charset.StandardCharsets.ISO_8859_1).contains("private"));
  assertEquals(400,call(bob,"PUT","/users/me",Map.of("profilePicture","avatar:"+path.substring(path.lastIndexOf('/')+1))).status);
  assertNull(users.findById(bob.getId()).orElseThrow().getProfilePicture());
  ok(call(alice,"PUT","/safety/blocks/"+bob.getId(),null));
  assertEquals(404,call(bob,"GET",path,null).status);
  ok(call(alice,"PUT","/users/me",Map.of("bio","Update")));
  assertEquals(path,avatarPath(alice));
  ok(call(alice,"PUT","/users/me",Map.of("profilePicture",data)));
  assertEquals(404,call(alice,"GET",path,null).status);
  path=avatarPath(alice);
  ok(call(alice,"PUT","/users/me",Map.of("profilePicture","")));
  assertEquals(404,call(alice,"GET",path,null).status);
  ok(call(alice,"PUT","/users/me",Map.of("profilePicture",data)));
  path=avatarPath(alice);
  ok(confirmDeletion(alice,deletionCode(alice)));
  assertEquals(404,call(charlie,"GET",path,null).status);
 }
 @Test void invalidImageRollsBackProfileChanges()throws Exception{
  ok(call(alice,"PUT","/users/me",Map.of("profilePicture",photo(320),"bio","Original")));
  var path=avatarPath(alice);
  for(String bad:List.of("https://example.test/a","data:image/svg+xml;base64,PHN2Zy8+",
    "data:image/jpeg;base64,PHN2Zy8+","data:image/jpeg;base64,/9j/2Q==",photo(321),
    "data:image/jpeg;base64,"+"A".repeat(175000))){
    assertEquals(400,call(alice,"PUT","/users/me",Map.of("profilePicture",bad,"bio","Wrong")).status);
    assertEquals(path,avatarPath(alice));
    assertEquals("Original",users.findById(alice.getId()).orElseThrow().getBio());
  }
 }
}
