package com.caiotcruz.mygamelist.repository;

import com.caiotcruz.mygamelist.model.Notification;
import com.caiotcruz.mygamelist.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    java.util.Optional<Notification> findByIdAndUser(Long id, User user);
    
    List<Notification> findByUserOrderByCreatedAtDesc(User user);

    @org.springframework.data.jpa.repository.Query(value="""
        SELECT n.* FROM tb_notifications n LEFT JOIN tb_activities a ON a.id=n.activity_id
        WHERE n.user_id=:#{#user.id} AND (a.id IS NULL OR
            (NOT a.is_private AND ((SELECT show_explicit FROM tb_users WHERE id=n.user_id) OR (NOT a.sensitive AND NOT EXISTS (SELECT 1 FROM tb_games cg JOIN tb_content_ratings cr ON cr.rawg_id=cg.rawg_id WHERE cg.id=a.game_id AND coalesce(cr.manual,cr.detected)='EXPLICIT')))
             AND ((a.type='POST' AND a.game_id IS NULL) OR EXISTS (
                 SELECT 1 FROM tb_user_game_list e WHERE e.user_id=a.user_id AND e.game_id=a.game_id AND NOT e.is_hidden
             )))) ORDER BY n.created_at DESC
        """,nativeQuery=true)
    List<Notification> findVisibleByUser(@org.springframework.data.repository.query.Param("user") User user);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(value="""
        UPDATE tb_notifications SET is_read=true
        WHERE user_id=:owner AND NOT is_read AND id<=:through
        """, nativeQuery=true)
    int markReadThrough(@org.springframework.data.repository.query.Param("owner") Long owner,
                        @org.springframework.data.repository.query.Param("through") Long through);

    long countByUserAndIsReadFalse(User user);
}
