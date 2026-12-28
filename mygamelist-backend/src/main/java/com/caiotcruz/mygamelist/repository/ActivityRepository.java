package com.caiotcruz.mygamelist.repository;

import com.caiotcruz.mygamelist.dto.TrendingGameDTO;
import com.caiotcruz.mygamelist.model.Activity;
import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.model.enums.ActivityType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ActivityRepository extends JpaRepository<Activity, Long> {
    
    interface FeedGroup {
        String getGroupKey();
        Long getAnchorId();
        String getListTitle();
    }

    @Query(value = """
        SELECT COALESCE(a.group_id, 'legacy-' || CAST(a.id AS text)) AS "groupKey",
               MAX(a.id) AS "anchorId", MAX(shared.title) AS "listTitle"
        FROM tb_activities a
        LEFT JOIN tb_custom_lists shared ON shared.id=a.custom_list_id AND shared.owner_id=a.user_id AND shared.published
        WHERE (a.user_id = :userId OR a.user_id IN (
            SELECT f.followed_id FROM tb_follows f WHERE f.follower_id = :userId
        ))
        AND a.is_private = false
        AND (a.custom_list_id IS NULL OR EXISTS (SELECT 1 FROM tb_custom_lists l
             WHERE l.id=a.custom_list_id AND l.owner_id=a.user_id AND l.published))
        AND ((SELECT show_explicit FROM tb_users WHERE id=:userId) OR (NOT a.sensitive AND NOT EXISTS (SELECT 1 FROM tb_games cg JOIN tb_content_ratings cr ON cr.rawg_id=cg.rawg_id WHERE cg.id=a.game_id AND coalesce(cr.manual,cr.detected)='EXPLICIT')))
        AND ((a.type='POST' AND a.game_id IS NULL) OR EXISTS (SELECT 1 FROM tb_user_game_list e WHERE e.user_id=a.user_id AND e.game_id=a.game_id AND e.is_hidden=false))
        AND NOT EXISTS(SELECT 1 FROM tb_user_blocks b WHERE (b.blocker_id=:userId AND b.blocked_id=a.user_id) OR (b.blocked_id=:userId AND b.blocker_id=a.user_id))
        AND (:scope='ALL' OR (:scope='MINE' AND a.user_id=:userId)
             OR (:scope='FOLLOWING' AND a.user_id<>:userId)
             OR (:scope='FRIENDS' AND a.user_id<>:userId AND EXISTS (
                  SELECT 1 FROM tb_follows r WHERE r.follower_id=a.user_id AND r.followed_id=:userId)))
        GROUP BY COALESCE(a.group_id, 'legacy-' || CAST(a.id AS text))
        HAVING MAX(a.id) < :beforeId
           AND (:kind='ALL' OR BOOL_OR(a.type=:kind))
           AND (:hideSpoilers=false OR NOT BOOL_OR(a.is_spoiler))
        ORDER BY MAX(a.id) DESC
        LIMIT :limit
        """, nativeQuery = true)
    List<FeedGroup> findFeedGroups(@Param("userId") Long userId,
                                  @Param("beforeId") long beforeId, @Param("limit") int limit,
                                  @Param("scope") String scope, @Param("kind") String kind,
                                  @Param("hideSpoilers") boolean hideSpoilers);

    @Query(value = """
        SELECT a.* FROM tb_activities a
        WHERE COALESCE(a.group_id, 'legacy-' || CAST(a.id AS text)) IN (:keys)
          AND (a.user_id = :userId OR a.user_id IN (
              SELECT f.followed_id FROM tb_follows f WHERE f.follower_id = :userId
          ))
        AND a.is_private = false
        AND (a.custom_list_id IS NULL OR EXISTS (SELECT 1 FROM tb_custom_lists l
             WHERE l.id=a.custom_list_id AND l.owner_id=a.user_id AND l.published))
        AND ((SELECT show_explicit FROM tb_users WHERE id=:userId) OR (NOT a.sensitive AND NOT EXISTS (SELECT 1 FROM tb_games cg JOIN tb_content_ratings cr ON cr.rawg_id=cg.rawg_id WHERE cg.id=a.game_id AND coalesce(cr.manual,cr.detected)='EXPLICIT')))
        AND ((a.type='POST' AND a.game_id IS NULL) OR EXISTS (SELECT 1 FROM tb_user_game_list e WHERE e.user_id=a.user_id AND e.game_id=a.game_id AND e.is_hidden=false))
        AND NOT EXISTS(SELECT 1 FROM tb_user_blocks b WHERE (b.blocker_id=:userId AND b.blocked_id=a.user_id) OR (b.blocked_id=:userId AND b.blocker_id=a.user_id))
        ORDER BY a.id DESC
        """, nativeQuery = true)
    List<Activity> findVisibleGroupEvents(@Param("userId") Long userId, @Param("keys") List<String> keys);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE Activity a SET a.privateEntry=true WHERE a.user.id=:userId AND a.game.id=:gameId")
    void makePrivate(@Param("userId") Long userId, @Param("gameId") Long gameId);

    @Query("""
      SELECT new com.caiotcruz.mygamelist.dto.TrendingGameDTO(
         a.game.id,
         a.game.rawgId,
         a.game.title,
         a.game.coverUrl,
         COUNT(CASE WHEN a.type = 'ADDED_TO_LIST' THEN 1 END)
         + (COUNT(CASE WHEN a.type = 'REVIEWED' THEN 1 END) * 2)
      )
      FROM Activity a
      WHERE a.type IN :types
         AND a.timestamp >= :startOfMonth
         AND a.privateEntry = false
         AND EXISTS (SELECT e.id FROM UserGameList e WHERE e.user.id=a.user.id AND e.game.id=a.game.id AND e.hidden=false)
      GROUP BY a.game.id, a.game.rawgId, a.game.title, a.game.coverUrl
      ORDER BY COUNT(CASE WHEN a.type = 'ADDED_TO_LIST' THEN 1 END) + (COUNT(CASE WHEN a.type = 'REVIEWED' THEN 1 END) * 2) DESC
   """)
   List<TrendingGameDTO> findTrendingGames(
         @Param("types") List<ActivityType> types,
         @Param("startOfMonth") LocalDateTime startOfMonth,
         Pageable pageable
   );
}
