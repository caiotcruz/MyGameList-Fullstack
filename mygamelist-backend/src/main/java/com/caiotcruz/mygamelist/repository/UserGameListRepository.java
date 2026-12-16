package com.caiotcruz.mygamelist.repository;

import com.caiotcruz.mygamelist.model.Game;
import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.model.UserGameList;
import com.caiotcruz.mygamelist.model.enums.GameStatus; 
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserGameListRepository extends JpaRepository<UserGameList, Long> {
    @Query("""
        select new com.caiotcruz.mygamelist.dto.ComparisonEntry(
            e.user.id, g.rawgId, g.title, g.coverUrl, g.genreSlugs, e.score, e.isFavorite)
        from UserGameList e join e.game g
        where e.user.id in (:viewer, :target) and e.hidden = false
          and e.status is not null and e.status <> com.caiotcruz.mygamelist.model.enums.GameStatus.PLAN_TO_PLAY
        """)
    List<com.caiotcruz.mygamelist.dto.ComparisonEntry> publicPlayedForComparison(
            @Param("viewer") Long viewer, @Param("target") Long target);
    
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
        UPDATE tb_custom_entries e SET withheld=true FROM tb_custom_lists l
        WHERE e.list_id=l.id AND l.owner_id=:owner AND e.game_id=:game
        """, nativeQuery=true)
    void preserveHiddenOnRemoval(@Param("owner") Long owner, @Param("game") Long game);

    interface PlatformCount {
        com.caiotcruz.mygamelist.model.enums.GamePlatform getPlatform();
        long getUsers();
    }
    @Query("SELECT e.platform AS platform, COUNT(e) AS users FROM UserGameList e WHERE e.game.id=:gameId AND e.hidden=false AND e.platform IS NOT NULL GROUP BY e.platform ORDER BY COUNT(e) DESC, e.platform")
    List<PlatformCount> countPublicPlatforms(@Param("gameId") Long gameId);

    Optional<UserGameList> findByUserAndGame(User user, Game game);
    List<UserGameList> findByUser(User user);
    List<UserGameList> findByUserId(Long userId);
    List<UserGameList> findByUserIdAndHiddenFalse(Long userId);
    @Query("select u from UserGameList u join fetch u.game where u.user.id=:userId")
    List<UserGameList> recommendationHistory(@Param("userId") Long userId);
    Optional<UserGameList> findByUserAndIsFavoriteTrue(User user);


    @Query("SELECT COUNT(ugl) FROM UserGameList ugl WHERE ugl.hidden = false AND ugl.game.id = :gameId")
    long countPlayersByGameId(@Param("gameId") Long gameId);

    @Query("SELECT COUNT(ugl) FROM UserGameList ugl WHERE ugl.hidden = false AND ugl.game.id = :gameId AND ugl.status = :status")
    long countByGameIdAndStatus(@Param("gameId") Long gameId, @Param("status") GameStatus status);

    @Query("SELECT AVG(ugl.score) FROM UserGameList ugl WHERE ugl.hidden = false AND ugl.game.id = :gameId AND ugl.score > 0")
    Double getAverageScoreByGameId(@Param("gameId") Long gameId);

    @Query("SELECT ugl.score, COUNT(ugl) FROM UserGameList ugl WHERE ugl.hidden = false AND ugl.game.id = :gameId AND ugl.score > 0 GROUP BY ugl.score")
    List<Object[]> getScoreDistributionByGameId(@Param("gameId") Long gameId);

    @Query("SELECT ugl FROM UserGameList ugl WHERE ugl.user.id = :userId AND ugl.game.id = :gameId")
    Optional<UserGameList> findByUserIdAndGameId(@Param("userId") Long userId, @Param("gameId") Long gameId);
    
   @Query("SELECT count(ugl) FROM UserGameList ugl WHERE ugl.hidden = false AND ugl.game.rawgId = :rawgId")
    long countPlayersByRawgId(@Param("rawgId") Long rawgId);

    @Query("SELECT ugl FROM UserGameList ugl WHERE ugl.hidden = false AND ugl.game.id = :gameId AND ugl.review IS NOT NULL AND LENGTH(ugl.review) > 0 ORDER BY ugl.updatedAt DESC")
    List<UserGameList> findReviewsByGameId(@Param("gameId") Long gameId, org.springframework.data.domain.Pageable page);
}
