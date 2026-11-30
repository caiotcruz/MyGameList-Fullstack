package com.caiotcruz.mygamelist.dto;

import com.caiotcruz.mygamelist.model.enums.GameStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record AddGameDTO(
    @NotNull @jakarta.validation.constraints.Positive Long rawgId,
    GameStatus status,
    @Min(0) @Max(10) Integer score,
    @jakarta.validation.constraints.Size(max = TextLimits.REVIEW) String review,
    Boolean isFavorite,
    Boolean isSpoiler,
    Boolean isHidden,
    com.caiotcruz.mygamelist.model.enums.GamePlatform platform,
    Boolean updatePlatform
) {
    public AddGameDTO(Long rawgId, GameStatus status, Integer score, String review, Boolean isFavorite, Boolean isSpoiler) {
        this(rawgId, status, score, review, isFavorite, isSpoiler, null, null, false);
    }
}
