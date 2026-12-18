package com.caiotcruz.mygamelist.dto.rawg;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.caiotcruz.mygamelist.dto.CatalogGame;

public record RawgGameSummaryDTO(Long id,
        String name,
        @JsonProperty("background_image") String backgroundImage,
        String released,
        Integer metacritic,
        java.util.List<CatalogGame.Tag> tags, @JsonProperty("esrb_rating") CatalogGame.Tag esrb) implements CatalogGame {
    public RawgGameSummaryDTO(Long id,
        String name,
        String backgroundImage,
        String released,
        Integer metacritic) {
        this(id, name, backgroundImage, released, metacritic, null, null);
    }
}