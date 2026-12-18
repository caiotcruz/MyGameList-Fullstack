package com.caiotcruz.mygamelist.repository;

import com.caiotcruz.mygamelist.model.Notification;
import com.caiotcruz.mygamelist.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    java.util.Optional<Notification> findByIdAndUser(Long id, User user);
    
    List<Notification> findByUserOrderByCreatedAtDesc(User user);

    @org.springframework.data.jpa.repository.Query("""
        SELECT n FROM Notification n LEFT JOIN n.activity a
        WHERE n.user = :user AND (a IS NULL OR (a.privateEntry = false AND ((a.type = 'POST' AND a.game IS NULL) OR EXISTS (
            SELECT e.id FROM UserGameList e WHERE e.user.id=a.user.id AND e.game.id=a.game.id AND e.hidden=false
        )))) ORDER BY n.createdAt DESC
        """)
    List<Notification> findVisibleByUser(@org.springframework.data.repository.query.Param("user") User user);

    long countByUserAndIsReadFalse(User user);
}
