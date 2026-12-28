package com.caiotcruz.mygamelist.model;

import com.caiotcruz.mygamelist.model.enums.ActivityType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Entity
@Table(name = "tb_activities")
public class Activity {
    @Column(nullable=false, columnDefinition="boolean default false")
    private boolean sensitive;

    @Column(name = "is_private", nullable = false)
    private boolean privateEntry = false;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private com.caiotcruz.mygamelist.model.enums.GamePlatform platform;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne
    @JoinColumn(name = "game_id")
    private Game game;

    @Column(name = "custom_list_id")
    private Long customListId;

    @Column(name = "group_id")
    private String groupId;

    @Enumerated(EnumType.STRING)
    private ActivityType type;

    @Column(columnDefinition = "TEXT")
    private String detail; 

    private LocalDateTime timestamp = LocalDateTime.now();

    @Column(name = "is_spoiler", nullable = false)
    private boolean isSpoiler = false;

    @OneToMany(mappedBy = "activity", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnoreProperties("activity") 
    private List<ActivityLike> likes = new ArrayList<>();

    @OneToMany(mappedBy = "activity", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonIgnoreProperties("activity")
    private List<Comment> comments = new ArrayList<>();

}
