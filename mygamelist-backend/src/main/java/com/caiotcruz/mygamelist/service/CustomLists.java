package com.caiotcruz.mygamelist.service;

import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@Service
@lombok.RequiredArgsConstructor
@Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class CustomLists {
    private final JdbcTemplate db;
    private final CommunitySafety safety;
    private final UserLocks locks;
    private final GameService games;
    private final com.caiotcruz.mygamelist.repository.ActivityRepository activities;

    public record Share(@NotNull @PositiveOrZero Long revision,@NotNull @Size(max=5000) String text,
                        boolean spoiler,boolean sensitive) {}

    @Transactional
    public long share(long id,Share form) {
        var owner=safety.me();
        locks.lock(owner.getId());
        var info=access(id,owner.getId(),true,true);
        check(info,form.revision());
        if(!info.published())throw missing();
        if(Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM tb_activities WHERE custom_list_id=? AND NOT is_private)
            """,Boolean.class,id)))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Esta lista já está no feed.");
        var post=new com.caiotcruz.mygamelist.model.Activity();
        post.setUser(owner);
        post.setType(com.caiotcruz.mygamelist.model.enums.ActivityType.POST);
        post.setGroupId(UUID.randomUUID().toString());
        post.setCustomListId(id);
        post.setDetail(form.text().isBlank()?info.title():form.text().strip());
        post.setSpoiler(form.spoiler());
        post.setSensitive(form.sensitive());
        return activities.save(post).getId();
    }

    private void retireShare(long id) {
        db.update("UPDATE tb_activities SET is_private=true,detail=NULL WHERE custom_list_id=? AND NOT is_private",id);
    }

    public record Form(@NotBlank @Size(max=100) String title, @NotNull @Size(max=1500) String description,
                       @NotNull Boolean published, @NotNull @PositiveOrZero Long revision) {}
    public record Order(@NotNull @Size(max=200) List<@NotNull @Positive Long> ids,
                        @NotNull @PositiveOrZero Long revision) {}
    public record Comment(@NotBlank @Size(max=2000) String body) {}
    public record Card(long id, String title, boolean published, int total, List<String> covers, boolean containsGame) {}
    public record Item(long rawgId, String title, String coverUrl, boolean hidden) {}
    public record Note(long id, long userId, String name, String body) {}
    public record Header(long id, long ownerId, String name, String title, String description,
                         boolean published, long revision, boolean mine) {}
    public record Detail(Header info, List<Item> items, long likes, boolean liked, List<Note> comments) {}

    private static final String ITEMS = """
        FROM tb_custom_lists l JOIN tb_custom_entries e ON e.list_id=l.id
        JOIN tb_games g ON g.id=e.game_id
        LEFT JOIN tb_user_game_list u ON u.game_id=g.id AND u.user_id=l.owner_id
        """;

    public List<Card> cards(Long profile, Long game) {
        long me = safety.me().getId();
        long owner = profile == null ? me : profile;
        safety.requireVisible(me,owner);
        return db.query("""
            SELECT l.id,l.title,l.published,v.total,v.covers,v.included
            FROM tb_custom_lists l JOIN tb_users a ON a.id=l.owner_id AND a.enabled
            CROSS JOIN LATERAL (
                SELECT count(*) AS total, (array_agg(g.cover_url ORDER BY e.position)
                    FILTER (WHERE g.cover_url IS NOT NULL))[1:4] AS covers,
                    bool_or(g.rawg_id=?) AS included
                FROM tb_custom_entries e JOIN tb_games g ON g.id=e.game_id
                LEFT JOIN tb_user_game_list u ON u.game_id=g.id AND u.user_id=l.owner_id
                WHERE e.list_id=l.id AND (? OR NOT coalesce(u.is_hidden,e.withheld))
                 AND ((SELECT show_explicit FROM tb_users WHERE id=?) OR NOT EXISTS (SELECT 1 FROM tb_content_ratings cr WHERE cr.rawg_id=g.rawg_id AND coalesce(cr.manual,cr.detected)='EXPLICIT'))
            ) v
            WHERE l.owner_id=? AND (l.published OR ?) ORDER BY l.updated_at DESC,l.id DESC
            """, (rs,n) -> {
                var array=rs.getArray("covers");
                return new Card(rs.getLong("id"),rs.getString("title"),rs.getBoolean("published"),
                        rs.getInt("total"),array==null ? List.of() : Arrays.asList((String[])array.getArray()),
                        rs.getBoolean("included"));
            }, game,me==owner,me,owner,me==owner);
    }

    private Header access(long id,long me,boolean edit,boolean write) {
        String sql = """
            SELECT l.*,a.name FROM tb_custom_lists l JOIN tb_users a ON a.id=l.owner_id AND a.enabled
            WHERE l.id=? AND (l.owner_id=? OR (l.published AND NOT ?))
            """;
        var rows=db.query(sql+(write?" FOR UPDATE OF l":""),(rs,n)->new Header(id,rs.getLong("owner_id"),
                rs.getString("name"),rs.getString("title"),rs.getString("description"),
                rs.getBoolean("published"),rs.getLong("revision"),rs.getLong("owner_id")==me),id,me,edit);
        if(rows.isEmpty()) throw missing();
        var info=rows.get(0);
        if(!info.mine()) safety.requireVisible(me,info.ownerId());
        return info;
    }

    // Exclude reactions from users blocked by either the viewer or the list owner.
    private static final String VISIBLE = """
        AND NOT EXISTS (SELECT 1 FROM tb_user_blocks b
            WHERE (b.blocker_id=s.user_id AND b.blocked_id IN (?,?))
               OR (b.blocked_id=s.user_id AND b.blocker_id IN (?,?)))
        """;

    public Detail detail(long id) {
        long me=safety.me().getId();
        var info=access(id,me,false,false);
        var items=db.query("SELECT g.rawg_id,g.title,g.cover_url,coalesce(u.is_hidden,e.withheld) AS hidden "
            +ITEMS+" WHERE l.id=? AND (? OR NOT coalesce(u.is_hidden,e.withheld)) AND ((SELECT show_explicit FROM tb_users WHERE id=?) OR NOT EXISTS (SELECT 1 FROM tb_content_ratings cr WHERE cr.rawg_id=g.rawg_id AND coalesce(cr.manual,cr.detected)='EXPLICIT')) ORDER BY e.position",
            (rs,n)->new Item(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getBoolean(4)),id,info.mine(),me);
        Object[] args={id,me,info.ownerId(),me,info.ownerId()};
        long likes=db.queryForObject("SELECT count(*) FROM tb_custom_likes s WHERE s.list_id=? "+VISIBLE,Long.class,args);
        boolean liked=db.queryForObject("SELECT exists(SELECT 1 FROM tb_custom_likes WHERE list_id=? AND user_id=?)",
                Boolean.class,id,me);
        return new Detail(info,items,likes,liked,notes(info,me,Long.MAX_VALUE));
    }

    private List<Note> notes(Header info,long me,long before) {
        return db.query("""
            SELECT s.id,s.user_id,u.name,s.body FROM tb_custom_comments s JOIN tb_users u ON u.id=s.user_id
            WHERE s.list_id=? AND s.id<?
            """+VISIBLE+" ORDER BY s.id DESC LIMIT 20",
            (rs,n)->new Note(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getString(4)),
            info.id(),before,me,info.ownerId(),me,info.ownerId());
    }

    public List<Note> older(long id,long before) {
        long me=safety.me().getId();
        return notes(access(id,me,false,false),me,before);
    }

    private ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,"Lista ou conteúdo indisponível.");
    }

    private void check(Header info,long revision) {
        if(info.revision()!=revision) throw new ResponseStatusException(HttpStatus.CONFLICT,
            "Esta lista mudou em outra janela. Atualize a página antes de continuar.");
    }

    private void touch(long id) {
        db.update("UPDATE tb_custom_lists SET revision=revision+1,updated_at=now() WHERE id=?",id);
    }

    @Transactional
    public long create(Form form,Long game) {
        long me=safety.me().getId();
        locks.lock(me);
        if(db.queryForObject("SELECT count(*) FROM tb_custom_lists WHERE owner_id=?",Integer.class,me)>=50)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Você já tem 50 listas.");
        long id=db.queryForObject("""
            INSERT INTO tb_custom_lists(owner_id,title,description,published) VALUES(?,?,?,?) RETURNING id
            """,Long.class,me,form.title().strip(),form.description().strip(),form.published());
        if(game!=null) append(id,game);
        return id;
    }

    @Transactional
    public void edit(long id,Form form) {
        check(access(id,safety.me().getId(),true,true),form.revision());
        if(!form.published())retireShare(id);
        db.update("""
            UPDATE tb_custom_lists SET title=?,description=?,published=?,revision=revision+1,updated_at=now()
            WHERE id=?
            """,form.title().strip(),form.description().strip(),form.published(),id);
    }

    @Transactional
    public void delete(long id,long revision) {
        check(access(id,safety.me().getId(),true,true),revision);
        retireShare(id);
        db.update("DELETE FROM tb_custom_lists WHERE id=?",id);
    }

    @Transactional
    public void add(long id,long rawg) {
        long me=safety.me().getId();
        locks.lock(me);
        access(id,me,true,true);
        append(id,rawg);
    }

    private void append(long id,long rawg) {
        if(rawg<=0) throw new IllegalArgumentException();
        if(db.queryForObject("SELECT count(*) FROM tb_custom_entries WHERE list_id=?",Integer.class,id)>=200)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Limite de 200 jogos por lista.");
        var game=games.getGameContent(rawg);
        int added=db.update("""
            INSERT INTO tb_custom_entries(list_id,game_id,position)
            SELECT ?,?,coalesce(max(position),-1)+1 FROM tb_custom_entries WHERE list_id=?
            ON CONFLICT(list_id,game_id) DO NOTHING
            """,id,game.getId(),id);
        if(added==0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Este jogo já está na lista.");
        touch(id);
    }

    @Transactional
    public void remove(long id,long rawg) {
        access(id,safety.me().getId(),true,true);
        int removed=db.update("""
            DELETE FROM tb_custom_entries e USING tb_games g
            WHERE e.game_id=g.id AND g.rawg_id=? AND e.list_id=?
            """,rawg,id);
        if(removed==0) throw missing();
        touch(id);
    }

    @Transactional
    public void reorder(long id,Order order) {
        check(access(id,safety.me().getId(),true,true),order.revision());
        // Move only visible items, retaining protected entries in their original positions.
        var slots=db.query("""
            SELECT g.rawg_id,e.position FROM tb_custom_entries e JOIN tb_games g ON g.id=e.game_id
            WHERE e.list_id=? AND ((SELECT show_explicit FROM tb_users WHERE id=?) OR NOT EXISTS (
                SELECT 1 FROM tb_content_ratings cr WHERE cr.rawg_id=g.rawg_id AND coalesce(cr.manual,cr.detected)='EXPLICIT'))
            ORDER BY e.position
            """,(rs,n)->Map.entry(rs.getLong(1),rs.getInt(2)),id,safety.me().getId());
        var existing=slots.stream().map(Map.Entry::getKey).toList();
        if(existing.size()!=order.ids().size() || !new HashSet<>(existing).equals(new HashSet<>(order.ids())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"A ordem deve incluir cada jogo uma vez.");
        List<Object[]> changes=new ArrayList<>();
        for(int i=0;i<order.ids().size();i++) changes.add(new Object[]{slots.get(i).getValue(),id,order.ids().get(i)});
        if(!changes.isEmpty()) db.batchUpdate("""
            UPDATE tb_custom_entries e SET position=? FROM tb_games g
            WHERE e.list_id=? AND e.game_id=g.id AND g.rawg_id=?
            """,changes);
        touch(id);
    }

    @Transactional
    public void like(long id,boolean liked) {
        long me=safety.me().getId();
        var info=access(id,me,false,true);
        if(info.mine()) throw new IllegalArgumentException();
        if(liked) db.update("INSERT INTO tb_custom_likes VALUES(?,?) ON CONFLICT DO NOTHING",id,me);
        else db.update("DELETE FROM tb_custom_likes WHERE list_id=? AND user_id=?",id,me);
    }

    @Transactional
    public void comment(long id,Comment comment) {
        long me=safety.me().getId();
        if(!access(id,me,false,true).published()) throw missing();
        db.update("INSERT INTO tb_custom_comments(list_id,user_id,body) VALUES(?,?,?)",id,me,comment.body().strip());
    }

    @Transactional
    public void deleteComment(long id,long comment) {
        long me=safety.me().getId();
        var info=access(id,me,false,true);
        if(db.update("DELETE FROM tb_custom_comments WHERE id=? AND list_id=? AND (user_id=? OR ?)",
                comment,id,me,info.mine())==0) throw missing();
    }
}
