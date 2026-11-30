package com.caiotcruz.mygamelist.dto;

import java.util.List;
import java.util.Map;

public record GameHubDTO(
    Long gameId,
    Long externalId,
    String title,
    String coverUrl,
    Integer metacritic,

    long totalPlayers,
    long playingCount,
    long completedCount,
    long platinumCount,
    long droppedCount,
    Double communityScore,
    Map<Integer, Long> scoreDistribution,

    String userStatus,
    Integer userScore,
    boolean isFavorite,
    String myReview,
    boolean myReviewSpoiler,
    boolean myHidden,
    com.caiotcruz.mygamelist.model.enums.GamePlatform myPlatform,

    List<GamePlatformCountDTO> platformCounts,
    List<GameReviewDTO> latestReviews
) {}
