package com.caiotcruz.mygamelist.service;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@lombok.RequiredArgsConstructor
public class GameFriends {
    private final com.caiotcruz.mygamelist.service.ContentPolicy content;
    private final JdbcTemplate db;
    private final CommunitySafety safety;
    private static final int PAGE_SIZE = 6;

    public enum Scope { AUTO, FRIENDS, FOLLOWING }
    public record Player(long id, String name, String avatar, String status,
                         Integer score, String platform, boolean mutual) {}
    public record Group(int total, int rated, BigDecimal average) {}
    public record Page(Scope scope, Group friends, Group following, List<Player> players, boolean more) {}
    private record Counts(Group friends, Group following) {}

    // Both queries use the same visibility rules and snapshot. Only the page loads avatars.
    private static final String VISIBLE = """
        WITH visible AS (
          SELECT e.user_id, e.status, e.platform, e.updated_at,
                 CASE WHEN e.score BETWEEN 1 AND 10 THEN e.score END AS rating,
                 EXISTS (SELECT 1 FROM tb_follows r
                         WHERE r.follower_id=e.user_id AND r.followed_id=f.follower_id) AS mutual
          FROM tb_games g
          JOIN tb_user_game_list e ON e.game_id=g.id
          JOIN tb_users u ON u.id=e.user_id AND u.enabled
          JOIN tb_follows f ON f.followed_id=e.user_id
          WHERE g.rawg_id=? AND f.follower_id=? AND f.follower_id<>e.user_id
            AND NOT e.is_hidden AND e.status IN ('PLAYING','COMPLETED','PLATINUM','ON_HOLD','DROPPED')
            AND NOT EXISTS (SELECT 1 FROM tb_user_blocks b
                WHERE (b.blocker_id=f.follower_id AND b.blocked_id=e.user_id)
                   OR (b.blocker_id=e.user_id AND b.blocked_id=f.follower_id))
        )
        """;

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Page find(long rawgId, Scope requested, int page) {
        if (rawgId<=0 || page<0 || page>100000 || requested==null) throw new IllegalArgumentException();
        content.requireAllowed(rawgId);
        long viewer = safety.me().getId();
        var counts = db.queryForObject(VISIBLE + """
            SELECT count(*) FILTER (WHERE mutual), count(rating) FILTER (WHERE mutual),
                   round(avg(rating) FILTER (WHERE mutual),1),
                   count(*), count(rating), round(avg(rating),1)
            FROM visible
            """, (rs,n) -> new Counts(
                new Group(rs.getInt(1),rs.getInt(2),rs.getBigDecimal(3)),
                new Group(rs.getInt(4),rs.getInt(5),rs.getBigDecimal(6))), rawgId,viewer);
        Scope scope = requested == Scope.AUTO
            ? (counts.friends.total()>0 ? Scope.FRIENDS : Scope.FOLLOWING) : requested;
        boolean friendsOnly = scope==Scope.FRIENDS;
        int total = (friendsOnly ? counts.friends : counts.following).total();
        int offset = page * PAGE_SIZE;
        List<Player> players = offset>=total ? List.of() : db.query(VISIBLE + """
            SELECT u.id,u.name,u.profile_picture,v.status,v.rating,v.platform,v.mutual
            FROM visible v JOIN tb_users u ON u.id=v.user_id
            WHERE v.mutual OR NOT ?
            ORDER BY (v.status='PLAYING') DESC, v.updated_at DESC NULLS LAST, u.id
            LIMIT ? OFFSET ?
            """, (rs,n) -> new Player(rs.getLong(1),rs.getString(2),rs.getString(3),
                rs.getString(4),rs.getObject(5,Integer.class),rs.getString(6),rs.getBoolean(7)),
                rawgId,viewer,friendsOnly,PAGE_SIZE,offset);
        return new Page(scope,counts.friends,counts.following,players,offset+players.size()<total);
    }
}
