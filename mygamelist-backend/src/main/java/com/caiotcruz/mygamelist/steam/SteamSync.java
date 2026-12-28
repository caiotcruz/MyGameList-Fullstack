package com.caiotcruz.mygamelist.steam;

import com.caiotcruz.mygamelist.client.RawgClient;
import com.caiotcruz.mygamelist.model.Game;
import com.caiotcruz.mygamelist.service.*;
import com.caiotcruz.mygamelist.infra.security.RateLimits;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import tools.jackson.databind.json.JsonMapper;

@lombok.extern.slf4j.Slf4j
@Service
@lombok.RequiredArgsConstructor
class SteamSync {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final SteamApi api;
    private final RawgClient catalog;
    private final GameService games;
    private final UserGameListService lists;
    private final RateLimits limits;
    private final UserLocks locks;
    @Value("${api.rawg.key}") private String key;
    private final JsonMapper json=JsonMapper.builder().build();
    private final ExecutorService workers=new ThreadPoolExecutor(0,2,30,TimeUnit.SECONDS,
        new SynchronousQueue<>(),r->{Thread t=new Thread(r,"steam-manual");t.setDaemon(true);return t;});

    @jakarta.annotation.PreDestroy
    void stop(){workers.shutdownNow();}

    void start(long owner,boolean full){
        UUID run=UUID.randomUUID();
        String steam=claim(owner,run,full);
        try {
            workers.execute(new DelegatingSecurityContextRunnable(()->process(owner,steam,run)));
        } catch(RejectedExecutionException e){
            finish(run,"BUSY");
            throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        }
    }

    String claim(long owner,UUID run,boolean full){
        var ids=db.query("""
            UPDATE tb_steam_link SET state='RUNNING',run_id=?,heartbeat=now(),
              full_scan=CASE WHEN NOT ? AND state NOT IN ('DONE','IDLE') AND started_at>now()-interval '24 hours'
                            THEN full_scan ELSE ? END,
              started_at=CASE WHEN NOT ? AND state NOT IN ('DONE','IDLE') AND started_at>now()-interval '24 hours'
                              THEN started_at ELSE now() END,
              reused=0,total=0,processed=0,added=0,unmatched=0,unavailable=0
            WHERE user_id=? AND steam_id IS NOT NULL AND (heartbeat IS NULL OR heartbeat<now()-interval '60 seconds')
              AND (state<>'RUNNING' OR heartbeat<now()-interval '5 minutes') RETURNING steam_id
            """,(r,n)->r.getString(1),run,full,full,full,owner);
        if(ids.isEmpty())throw new ResponseStatusException(CONFLICT);
        return ids.get(0);
    }

    private void finish(UUID run,String result) {
        db.update("UPDATE tb_steam_link SET state=?,run_id=NULL WHERE run_id=?",result,run);
    }

    void pause(long millis) throws InterruptedException { Thread.sleep(millis); }

    private record Saved(Long rawg,String title,Long minutes,boolean current,boolean unavailable,boolean reusable) {}

    private Game resolve(SteamApi.Owned item,Saved previous){
        try {
            Long id=previous==null?null:previous.rawg();
            if(id==null)id=match(item);
            return id==null?null:games.getGameContent(id);
        } catch(ResponseStatusException ex){
            if(ex.getStatusCode().value()!=403 && ex.getStatusCode().value()!=404)throw ex;
            return null;
        } catch(feign.FeignException ex){
            if(ex.status()!=404 && ex.status()!=400)throw ex;
            return null;
        }
    }

    private static void report(UUID run,String stage,long app,RuntimeException ex){
        // Exception messages and request URLs may include credentials.
        int status=ex instanceof SteamApi.Failure f?f.status:
            ex instanceof feign.FeignException f?f.status():0;
        Throwable root=org.springframework.core.NestedExceptionUtils.getMostSpecificCause(ex);
        log.warn("Steam sync run={} stage={} app={} type={} status={} sqlState={}",run,stage,app,
            root.getClass().getSimpleName(),status,root instanceof java.sql.SQLException e?e.getSQLState():"-");
    }

    void process(long owner,String steam,UUID run){
        String stage="library";
        long app=0;
        try {
            limits.check("steam_calls","global",90000,86400);
            var owned=api.library(steam);
            stage="resume";
            Map<Long,Saved> known=new HashMap<>();
            db.query("""
                SELECT g.app_id,g.rawg_id,g.title,g.minutes,g.synced_at>=l.started_at,g.achievements IS NULL,
                    NOT l.full_scan AND g.minutes IS NOT NULL
                    AND g.synced_at>now()-CASE WHEN g.achievements IS NULL OR g.rawg_id IS NULL
                        THEN interval '24 hours' ELSE interval '7 days' END
                    AND (g.rawg_id IS NULL OR EXISTS(
                        SELECT 1 FROM tb_user_game_list e JOIN tb_games game ON game.id=e.game_id
                        WHERE e.user_id=g.user_id AND game.rawg_id=g.rawg_id))
                FROM tb_steam_game g JOIN tb_steam_link l USING(user_id)
                WHERE g.user_id=? AND l.run_id=?
                """,(org.springframework.jdbc.core.RowCallbackHandler)r->known.put(r.getLong(1),
                    new Saved(r.getObject(2,Long.class),r.getString(3),r.getObject(4,Long.class),
                        r.getBoolean(5),r.getBoolean(6),r.getBoolean(7))),owner,run);
            var pending=new ArrayList<SteamApi.Owned>();
            int unmatched=0,unavailable=0;
            for(var item:owned){
                var prev=known.get(item.app());
                if(prev==null || (!prev.current() && !prev.reusable()) || !Objects.equals(item.minutes(),prev.minutes())
                        || !item.title().equals(prev.title()))pending.add(item);
                else {
                    if(prev.rawg()==null)unmatched++;
                    if(prev.unavailable())unavailable++;
                }
            }
            if(db.update("""
                UPDATE tb_steam_link SET total=?,processed=?,reused=?,unmatched=?,unavailable=?,heartbeat=now()
                WHERE run_id=? AND user_id=?
                """,owned.size(),owned.size()-pending.size(),owned.size()-pending.size(),unmatched,unavailable,run,owner)==0)return;
            int consecutive=0,failed=0;
            for(var item:pending){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                app=item.app();
                stage="check";
                if(!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM tb_steam_link WHERE run_id=?)",Boolean.class,run)))return;
                limits.check("steam_calls","global",90000,86400);
                try {
                    stage="achievements";
                    List<SteamApi.Badge> badges=null;
                    try { badges=api.achievements(steam,app); }
                    catch(SteamApi.Failure e){if(e.status!=400 && e.status!=403 && e.status!=404)throw e;}
                    stage="catalog";
                    Game game=resolve(item,known.get(app));
                    stage="save";
                    if(!save(owner,run,item,badges,game))return;
                    consecutive=0;
                } catch(RuntimeException ex){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                    if(ex instanceof SteamApi.Failure e && (e.status==429 || e.status==401))throw ex;
                    if(ex instanceof com.caiotcruz.mygamelist.infra.security.SecurityRejection)throw ex;
                    report(run,stage,app,ex);
                    if(ex instanceof feign.FeignException e && (e.status()==429 || e.status()==401 || e.status()==403)){
                        finish(run,"CATALOG");return;
                    }
                    failed++;
                    if(++consecutive>=4 || failed>=20){
                        finish(run,switch(stage){
                            case "catalog" -> "CATALOG";
                            case "save" -> "STORAGE";
                            default -> "STEAM_DOWN";
                        });
                        return;
                    }
                    if(db.update("UPDATE tb_steam_link SET heartbeat=now() WHERE run_id=?",run)==0)return;
                    pause(500L << (consecutive-1));
                    continue;
                }
                pause(250);
            }
            if(failed>0){finish(run,"PARTIAL");return;}
            stage="finalize";
            // Resumed rows can belong to older run IDs. Prune only against a complete library.
            String ids=owned.stream().map(g->Long.toString(g.app()))
                .collect(java.util.stream.Collectors.joining(",","{","}"));
            tx.executeWithoutResult(t->{
                if(db.update("""
                    UPDATE tb_steam_link SET state='DONE',finished_at=now(),run_id=NULL
                    WHERE user_id=? AND run_id=?
                    """,owner,run)==1)
                    db.update("DELETE FROM tb_steam_game WHERE user_id=? AND NOT (app_id=ANY(?::bigint[]))",owner,ids);
            });
        } catch(InterruptedException e){
            Thread.currentThread().interrupt();
            finish(run,"INTERRUPTED");
        } catch(SteamApi.Failure e){
            report(run,stage,app,e);
            finish(run,switch(e.status){
                case 403 -> "PRIVATE"; case 401 -> "KEY"; case 429 -> "LIMIT";
                case 206 -> "INCOMPLETE"; default -> "STEAM_DOWN";
            });
        } catch(com.caiotcruz.mygamelist.infra.security.SecurityRejection e){
            report(run,stage,app,e);
            finish(run,e.status==429?"LIMIT":"BUSY");
        } catch(RuntimeException e){
            report(run,stage,app,e);
            finish(run,e instanceof org.springframework.dao.DataAccessException?"STORAGE":"ERROR");
        }
    }

    // A title search only supplies candidates. Only the official store app id can confirm a match.
    static boolean matches(String url,long app){
        if(url==null)return false;
        try {
            URI u=URI.create(url);
            return "store.steampowered.com".equalsIgnoreCase(u.getHost())
                && ("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme()))
                && u.getPath().matches("/app/"+app+"(/.*)?");
        } catch(IllegalArgumentException e){return false;}
    }

    private Long match(SteamApi.Owned item){
        var candidates=catalog.searchGames(key,item.title(),3,1);
        if(candidates==null || candidates.results()==null)return null;
        for(var result:candidates.results()){
            if(result.id()==null)continue;
            com.caiotcruz.mygamelist.dto.rawg.RawgStoresResponse stores;
            try { stores=catalog.getStores(key,result.id()); }
            catch(feign.FeignException e){ if(e.status()==404)continue; throw e; }
            if(stores!=null && stores.results()!=null && stores.results().stream()
                .anyMatch(store->matches(store.url(),item.app())))return result.id();
        }
        return null;
    }

    boolean save(long owner,UUID run,SteamApi.Owned item,List<SteamApi.Badge> badges,Game game){
        return Boolean.TRUE.equals(tx.execute(t->{
            locks.lock(owner);
            if(db.update("UPDATE tb_steam_link SET heartbeat=now() WHERE user_id=? AND run_id=?",owner,run)==0)return false;
            boolean added=game!=null && lists.importSteam(owner,game,SteamApi.perfect(badges));
            db.update("""
                INSERT INTO tb_steam_game(user_id,app_id,title,rawg_id,minutes,achievements,seen)
                VALUES(?,?,?,?,?,?,?) ON CONFLICT(user_id,app_id) DO UPDATE SET
                  title=excluded.title,rawg_id=excluded.rawg_id,minutes=excluded.minutes,
                  achievements=excluded.achievements,seen=excluded.seen,synced_at=now()
                """,owner,item.app(),item.title(),game==null?null:game.getRawgId(),item.minutes(),
                badges==null?null:json.writeValueAsString(badges),run);
            db.update("""
                UPDATE tb_steam_link SET processed=processed+1,added=added+?,
                  unmatched=unmatched+?,unavailable=unavailable+? WHERE run_id=?
                """,added?1:0,game==null?1:0,badges==null?1:0,run);
            return true;
        }));
    }
}
