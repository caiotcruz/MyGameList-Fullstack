package com.caiotcruz.mygamelist.steam;

import com.caiotcruz.mygamelist.model.User;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/steam")
@lombok.RequiredArgsConstructor
class SteamController {
    private final JdbcTemplate db;
    private final SteamApi api;
    private final SteamSync sync;
    private final JsonMapper json = JsonMapper.builder().build();

    record Status(boolean enabled,String steamId,String state,int total,int processed,int added,
                  int unmatched,int unavailable,boolean shareProgress,int reused,String lastSync) {}

    @GetMapping
    Status status(@AuthenticationPrincipal User user) {
        return db.query("""
            SELECT *, CASE WHEN state='RUNNING' AND heartbeat < now()-interval '5 minutes'
                THEN 'INTERRUPTED' ELSE state END effective FROM tb_steam_link WHERE user_id=?
            """,(r,n)->new Status(api.enabled(),r.getString("steam_id"),r.getString("effective"),
                r.getInt("total"),r.getInt("processed"),r.getInt("added"),r.getInt("unmatched"),
                r.getInt("unavailable"),r.getBoolean("share_progress"),r.getInt("reused"),r.getTimestamp("finished_at")==null?null:
                r.getTimestamp("finished_at").toInstant().toString()),user.getId())
            .stream().findFirst().orElse(new Status(api.enabled(),null,"IDLE",0,0,0,0,0,false,0,null));
    }

    @PostMapping("/link")
    Map<String,String> start(@AuthenticationPrincipal User user) {
        if (!api.enabled()) throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        UUID challenge=UUID.randomUUID();
        if(db.update("""
            INSERT INTO tb_steam_link (user_id,challenge,expires_at) VALUES (?,?,now()+interval '10 minutes')
            ON CONFLICT(user_id) DO UPDATE SET challenge=excluded.challenge,expires_at=excluded.expires_at
            WHERE tb_steam_link.steam_id IS NULL
            """,user.getId(),challenge)!=1) throw new ResponseStatusException(CONFLICT);
        return Map.of("url",api.authorize(challenge));
    }

    @PostMapping("/confirm")
    @ResponseStatus(NO_CONTENT)
    void confirm(@AuthenticationPrincipal User user,@RequestBody Map<String,String> fields) {
        UUID state;
        try { state=UUID.fromString(fields.getOrDefault("state","")); }
        catch(RuntimeException e){throw new ResponseStatusException(BAD_REQUEST);}
        if(fields.values().stream().anyMatch(Objects::isNull) || db.update("""
            UPDATE tb_steam_link SET expires_at=NULL WHERE user_id=? AND challenge=?
            AND steam_id IS NULL AND expires_at>now()
            """,user.getId(),state)!=1) throw new ResponseStatusException(BAD_REQUEST);
        String steam;
        try {steam=api.verify(state,fields);}
        catch(SteamApi.Failure err){throw new ResponseStatusException(BAD_GATEWAY);}
        if(steam==null) throw new ResponseStatusException(BAD_REQUEST);
        try {
            if(db.update("UPDATE tb_steam_link SET steam_id=?,challenge=NULL WHERE user_id=? AND challenge=?",
                steam,user.getId(),state)!=1) throw new ResponseStatusException(CONFLICT);
        } catch(org.springframework.dao.DuplicateKeyException e){throw new ResponseStatusException(CONFLICT);}
    }

    @DeleteMapping
    @ResponseStatus(NO_CONTENT)
    void unlink(@AuthenticationPrincipal User user) {
        db.update("DELETE FROM tb_steam_link WHERE user_id=?",user.getId());
    }

    @PostMapping("/sync")
    @ResponseStatus(ACCEPTED)
    void run(@AuthenticationPrincipal User user,@RequestParam(defaultValue="false") boolean full) {
        if (!api.enabled()) throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        sync.start(user.getId(),full);
    }

    @PutMapping("/visibility")
    @ResponseStatus(NO_CONTENT)
    void visibility(@AuthenticationPrincipal User user,@RequestParam boolean shared) {
        if(db.update("UPDATE tb_steam_link SET share_progress=? WHERE user_id=? AND steam_id IS NOT NULL",
                shared,user.getId())!=1)throw new ResponseStatusException(NOT_FOUND);
    }

    // Both reads enforce the same visibility rules. Never expose account identifiers.
    private static final String VISIBLE="""
        FROM tb_steam_game s
        JOIN tb_steam_link l ON l.user_id=s.user_id AND l.steam_id IS NOT NULL
        JOIN tb_users u ON u.id=s.user_id AND u.enabled
        JOIN tb_games g ON g.rawg_id=s.rawg_id
        JOIN tb_user_game_list e ON e.game_id=g.id AND e.user_id=s.user_id
        JOIN tb_users viewer ON viewer.id=?
        WHERE s.user_id=? AND (viewer.id=s.user_id OR
          (l.share_progress AND NOT e.is_hidden AND NOT EXISTS(
            SELECT 1 FROM tb_user_blocks b WHERE
            (b.blocker_id=viewer.id AND b.blocked_id=s.user_id) OR
            (b.blocked_id=viewer.id AND b.blocker_id=s.user_id))))
        AND (viewer.show_explicit OR NOT EXISTS(
            SELECT 1 FROM tb_content_ratings cr WHERE cr.rawg_id=s.rawg_id
            AND coalesce(cr.manual,cr.detected)='EXPLICIT'))
        """;

    @GetMapping("/profiles/{owner}")
    List<Long> available(@AuthenticationPrincipal User viewer,@PathVariable long owner){
        return db.queryForList("SELECT DISTINCT s.rawg_id "+VISIBLE,Long.class,viewer.getId(),owner);
    }

    record Progress(Long minutes,Object badges,String synced) {}

    @GetMapping("/profiles/{owner}/{rawg}")
    Progress progress(@AuthenticationPrincipal User viewer,@PathVariable long owner,@PathVariable long rawg){
        return db.query("SELECT s.minutes,s.achievements,s.synced_at "+VISIBLE+
            " AND s.rawg_id=? ORDER BY s.synced_at DESC,s.app_id LIMIT 1",
            (r,n)->new Progress(r.getObject(1,Long.class),r.getString(2)==null?null:json.readTree(r.getString(2)),
                r.getTimestamp(3).toInstant().toString()),viewer.getId(),owner,rawg)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }

    record Entry(long app,String title,Long rawg,Long minutes,Object badges,String synced) {}
    @GetMapping("/games")
    List<Entry> details(@AuthenticationPrincipal User user,
                        @RequestParam(required=false) Long rawg,
                        @RequestParam(required=false) Long app,
                        @RequestParam(defaultValue="") String q,
                        @RequestParam(defaultValue="0") int page) {
        if(page<0 || page>100000 || q.length()>150)throw new ResponseStatusException(BAD_REQUEST);
        // Only the authenticated owner can request these records. No user id from the client.
        return db.query("""
            SELECT app_id,title,rawg_id,synced_at,minutes,CASE WHEN ? THEN achievements END AS achievements
            FROM tb_steam_game WHERE user_id=? AND rawg_id IS NOT DISTINCT FROM coalesce(?,rawg_id)
            AND app_id=coalesce(?,app_id) AND strpos(lower(title),lower(?))>0
            ORDER BY lower(title),app_id LIMIT 21 OFFSET ?
            """,(r,n)->new Entry(r.getLong("app_id"),r.getString("title"),r.getObject("rawg_id",Long.class),
                app==null && rawg==null?null:r.getObject("minutes",Long.class),
                (app==null && rawg==null)||r.getString("achievements")==null?null:json.readTree(r.getString("achievements")),
                r.getTimestamp("synced_at").toInstant().toString()),app!=null || rawg!=null,user.getId(),rawg,app,q.trim(),page*20);
    }
}
