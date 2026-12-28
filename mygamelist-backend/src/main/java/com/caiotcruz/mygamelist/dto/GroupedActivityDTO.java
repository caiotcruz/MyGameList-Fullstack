package com.caiotcruz.mygamelist.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.caiotcruz.mygamelist.model.Activity;
import com.caiotcruz.mygamelist.model.enums.ActivityType;

public record GroupedActivityDTO(
        Long id,
        LocalDateTime timestamp,
        ActivityUserDTO user,
        ActivityGameDTO game,
        List<ActivityType> types,
        String statusDetail,
        Integer ratingValue,
        String reviewText,
        boolean reviewSpoiler,
        int likesCount,
        boolean likedByMe,
        List<CommentDTO> comments,
        com.caiotcruz.mygamelist.model.enums.GamePlatform platform, boolean sensitive, Long customListId, String customListTitle
) {
    public static GroupedActivityDTO from(List<Activity> group, Long currentUserId) {
        Activity primary = group.stream().max(java.util.Comparator.comparing(Activity::getId)).orElseThrow();

        List<ActivityType> types = group.stream().map(Activity::getType).toList();

        String statusDetail = group.stream()
                .filter(a -> a.getType() == ActivityType.CHANGED_STATUS)
                .map(Activity::getDetail).findFirst().orElse(null);

        Integer ratingValue = group.stream()
                .filter(a -> a.getType() == ActivityType.RATED)
                .map(a -> Integer.valueOf(a.getDetail())).findFirst().orElse(null);

        Activity reviewActivity = group.stream()
                .filter(a -> a.getType() == ActivityType.REVIEWED || a.getType() == ActivityType.POST)
                .findFirst().orElse(null);

        String reviewText = reviewActivity != null ? reviewActivity.getDetail() : null;
        boolean reviewSpoiler = reviewActivity != null && reviewActivity.isSpoiler();

        boolean likedByMe = primary.getLikes().stream()
                .anyMatch(l -> l.getUser().getId().equals(currentUserId));

        List<CommentDTO> comments = primary.getComments().stream()
                .map(CommentDTO::from).toList();

        return new GroupedActivityDTO(
                primary.getId(), primary.getTimestamp(),
                ActivityUserDTO.from(primary.getUser()), ActivityGameDTO.from(primary.getGame()),
                types, statusDetail, ratingValue, reviewText, reviewSpoiler,
                primary.getLikes().size(), likedByMe, comments, primary.getPlatform(), primary.isSensitive(), primary.getCustomListId(), null
        );
    }
}
