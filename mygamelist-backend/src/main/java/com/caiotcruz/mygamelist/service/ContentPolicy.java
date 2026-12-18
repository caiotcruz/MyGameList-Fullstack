package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.CatalogGame;
import com.caiotcruz.mygamelist.service.ContentClassifier.Rating;
import java.util.*;
import java.util.function.Function;
import org.springframework.boot.*;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
@Order(2)
public class ContentPolicy implements ApplicationRunner {
    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate named;
    public ContentPolicy(JdbcTemplate db) {
        this.db=db;
        this.named=new NamedParameterJdbcTemplate(db);
    }

    // Rich detail responses and sparse search results can arrive in either order.
    private static final String SAVE="""
        INSERT INTO tb_content_ratings AS r(rawg_id,detected) VALUES (?,?)
        ON CONFLICT(rawg_id) DO UPDATE SET detected=excluded.detected
        WHERE array_position(ARRAY['UNKNOWN','STANDARD','MATURE','EXPLICIT'],r.detected::text)
            < array_position(ARRAY['UNKNOWN','STANDARD','MATURE','EXPLICIT'],excluded.detected::text)
        """;

    public void run(ApplicationArguments args) {
        long last=0;
        while(true) {
            var chunk=db.query("""
                SELECT g.rawg_id,g.title,g.description FROM tb_games g
                LEFT JOIN tb_content_ratings r ON r.rawg_id=g.rawg_id
                WHERE r.rawg_id IS NULL AND g.rawg_id>? ORDER BY g.rawg_id LIMIT 250
                """,(rs,n)->new Object[]{rs.getLong(1),
                    ContentClassifier.classify(rs.getString(2),rs.getString(3),null,null).name()},last);
            if(chunk.isEmpty()) return;
            db.batchUpdate(SAVE,chunk);
            last=(Long)chunk.get(chunk.size()-1)[0];
        }
    }

    public boolean enabled() {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        return auth!=null && auth.isAuthenticated() && Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM tb_users WHERE email=? AND show_explicit)",Boolean.class,auth.getName()));
    }

    public void preference(long viewer,boolean show) {
        db.update("UPDATE tb_users SET show_explicit=? WHERE id=?",show,viewer);
    }

    public void moderate(long id,Rating rating,long actor) {
        db.update("""
            INSERT INTO tb_content_ratings(rawg_id,detected,manual,reviewed_by,reviewed_at)
            VALUES (?,'UNKNOWN',?,?,now()) ON CONFLICT(rawg_id) DO UPDATE SET
            manual=excluded.manual, reviewed_by=excluded.reviewed_by, reviewed_at=excluded.reviewed_at
            """,id,rating==Rating.UNKNOWN?null:rating.name(),actor);
    }

    public void requireAllowed(long id) {
        if(Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM tb_content_ratings WHERE rawg_id=?
            AND coalesce(manual,detected)='EXPLICIT')
            """,Boolean.class,id)) && !enabled())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Conteúdo restrito pelas preferências de exibição.");
    }

    public <T> List<T> visible(List<T> items,Function<T,Long> key) {
        if(items.isEmpty() || enabled()) return items;
        var ids=items.stream().map(key).filter(Objects::nonNull).distinct().toList();
        if(ids.isEmpty()) return items;
        var hidden=new HashSet<>(named.queryForList("""
            SELECT rawg_id FROM tb_content_ratings WHERE rawg_id IN (:ids)
            AND coalesce(manual,detected)='EXPLICIT'
            """,Map.of("ids",ids),Long.class));
        return items.stream().filter(item->!hidden.contains(key.apply(item))).toList();
    }

    public <T extends CatalogGame> List<T> catalog(List<T> items) {
        var valid=items.stream().filter(g->g!=null && g.id()!=null && g.id()>0).toList();
        var ratings=new TreeMap<Long,Rating>();
        for(var g:valid) ratings.merge(g.id(),ContentClassifier.classify(g),(a,b)->a.compareTo(b)>0?a:b);
        if(!ratings.isEmpty()) {
            var existing=named.query("SELECT rawg_id,detected FROM tb_content_ratings WHERE rawg_id IN (:ids)",
                Map.of("ids",ratings.keySet()),(rs,n)->Map.entry(rs.getLong(1),Rating.valueOf(rs.getString(2))));
            for(var entry:existing)
                if(entry.getValue().compareTo(ratings.get(entry.getKey()))>=0) ratings.remove(entry.getKey());
            if(!ratings.isEmpty()) db.batchUpdate(SAVE,ratings.entrySet().stream()
                .map(e->new Object[]{e.getKey(),e.getValue().name()}).toList());
        }
        return visible(valid,CatalogGame::id);
    }
}
