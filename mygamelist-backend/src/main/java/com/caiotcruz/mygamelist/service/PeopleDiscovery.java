package com.caiotcruz.mygamelist.service;

import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@lombok.RequiredArgsConstructor
public class PeopleDiscovery {
    private final NamedParameterJdbcTemplate db;
    private final CommunitySafety safety;
    private static final int SIZE = 12;

    public enum Filter { FOR_YOU, PLAYING, COMMON, NETWORK }
    public record Connection(long id, String name) {}
    public record Person(long id, String name, String avatar, boolean rotating, int level,
                         boolean following, int common, int together, int similar,
                         String title, Long rawgId, int connections, List<Connection> via) {}
    public record Page(List<Person> items, String next) {}
    private record Row(Person person, long points) {}

    // Rank before fetching avatars. Only public games actually played count on either side.
    private static final String QUERY = """
        WITH hidden AS (
            SELECT blocked_id AS id FROM tb_user_blocks WHERE blocker_id=:me
            UNION SELECT blocker_id FROM tb_user_blocks WHERE blocked_id=:me
        ), following AS (
            SELECT DISTINCT f.followed_id AS id FROM tb_follows f
            JOIN tb_users u ON u.id=f.followed_id AND u.enabled
            WHERE f.follower_id=:me AND u.id NOT IN (SELECT id FROM hidden)
        ), candidates AS (
            SELECT u.id, f.id IS NOT NULL AS following
            FROM tb_users u LEFT JOIN following f ON f.id=u.id
            WHERE u.enabled AND u.id<>:me AND u.id NOT IN (SELECT id FROM hidden)
              AND ((:q='' AND f.id IS NULL) OR (:q<>'' AND strpos(lower(u.name),lower(:q))>0))
        ), pairs AS (
            SELECT other.user_id AS id, mine.game_id,
                   mine.status='PLAYING' AND other.status='PLAYING' AS together,
                   mine.score BETWEEN 1 AND 10 AND other.score BETWEEN 1 AND 10
                        AND abs(mine.score-other.score)<=1 AS close_match
            FROM tb_user_game_list mine
            JOIN tb_user_game_list other ON other.game_id=mine.game_id
            JOIN candidates c ON c.id=other.user_id
            WHERE mine.user_id=:me
              AND ((SELECT show_explicit FROM tb_users WHERE id=:me) OR (NOT EXISTS (SELECT 1 FROM tb_games cg JOIN tb_content_ratings cr ON cr.rawg_id=cg.rawg_id WHERE cg.id=mine.game_id AND coalesce(cr.manual,cr.detected)='EXPLICIT'))) AND NOT mine.is_hidden AND NOT other.is_hidden
              AND mine.status<>'PLAN_TO_PLAY' AND other.status<>'PLAN_TO_PLAY'
        ), games AS (
            SELECT id, count(*) AS shared, count(*) FILTER (WHERE together) AS playing,
                   count(*) FILTER (WHERE close_match) AS close_scores,
                   coalesce(min(game_id) FILTER (WHERE together),
                            min(game_id) FILTER (WHERE close_match),min(game_id)) AS sample
            FROM pairs GROUP BY id
        ), links AS (
            SELECT DISTINCT c.id, f.id AS via FROM following f
            JOIN tb_follows r ON r.follower_id=f.id
            JOIN candidates c ON c.id=r.followed_id AND c.id<>f.id
            WHERE NOT EXISTS (SELECT 1 FROM tb_user_blocks b
                WHERE (b.blocker_id=c.id AND b.blocked_id=f.id)
                   OR (b.blocker_id=f.id AND b.blocked_id=c.id))
        ), network AS (
            SELECT id,count(*) AS amount FROM links GROUP BY id
        ), stats AS (
            SELECT c.*,coalesce(shared,0) AS common_count,coalesce(playing,0) AS playing_count,
                   coalesce(close_scores,0) AS similar_count,coalesce(amount,0) AS connections,sample
            FROM candidates c LEFT JOIN games USING(id) LEFT JOIN network USING(id)
        ), ranked AS (
            SELECT *, CASE :mode
                WHEN 'PLAYING' THEN playing_count
                WHEN 'COMMON' THEN common_count
                WHEN 'NETWORK' THEN connections
                ELSE 6*least(playing_count,3)+2*least(common_count,10)
                     +3*least(similar_count,5)+4*least(connections,4) END AS points
            FROM stats
        ), page AS (
            SELECT * FROM ranked WHERE (:mode='FOR_YOU' OR points>0)
              AND (points,id)<(:points,:before)
            ORDER BY points DESC,id DESC LIMIT 13
        )
        SELECT p.*,u.name,u.level,u.rotating_avatar,u.profile_picture,g.title,g.rawg_id,
               v.ids,v.names
        FROM page p JOIN tb_users u ON u.id=p.id LEFT JOIN tb_games g ON g.id=p.sample
        LEFT JOIN LATERAL (
            SELECT array_agg(x.id ORDER BY x.id) ids,array_agg(x.name ORDER BY x.id) names
            FROM (SELECT m.id,m.name FROM links l JOIN tb_users m ON m.id=l.via
                  WHERE l.id=p.id ORDER BY m.id LIMIT 10) x
        ) v ON true
        ORDER BY points DESC,p.id DESC
        """;

    @Transactional(readOnly=true)
    public Page discover(Filter filter, String query, String cursor) {
        long me = safety.me().getId();
        if (query.length()>80 || query.indexOf(0)>=0) throw new IllegalArgumentException("Busca inválida.");
        long points=Long.MAX_VALUE, before=Long.MAX_VALUE;
        if (!cursor.isEmpty()) {
            if (!cursor.matches("[0-9]{1,18}:[0-9]{1,18}")) throw new IllegalArgumentException("Cursor inválido.");
            String[] parts=cursor.split(":");
            points=Long.parseLong(parts[0]);
            before=Long.parseLong(parts[1]);
        }
        var rows=db.query(QUERY, Map.of("me",me,"mode",filter.name(),"q",query.strip(),
                "points",points,"before",before), (rs,n)->{
            List<Connection> via=new ArrayList<>();
            if (rs.getArray("ids")!=null) {
                Long[] ids=(Long[])rs.getArray("ids").getArray();
                String[] names=(String[])rs.getArray("names").getArray();
                for(int i=0;i<ids.length;i++) via.add(new Connection(ids[i],names[i]));
            }
            return new Row(new Person(rs.getLong("id"),rs.getString("name"),rs.getString("profile_picture"),
                    rs.getBoolean("rotating_avatar"),rs.getInt("level"),rs.getBoolean("following"),
                    rs.getInt("common_count"),rs.getInt("playing_count"),rs.getInt("similar_count"),
                    rs.getString("title"),rs.getObject("rawg_id",Long.class),rs.getInt("connections"),via),
                    rs.getLong("points"));
        });
        String next=null;
        if(rows.size()>SIZE) {
            Row last=rows.get(SIZE-1);
            next=last.points()+":"+last.person().id();
        }
        return new Page(rows.stream().limit(SIZE).map(Row::person).toList(),next);
    }
}
