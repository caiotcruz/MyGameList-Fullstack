package com.caiotcruz.mygamelist.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.caiotcruz.mygamelist.dto.CatalogGame;

public record GameResultDTO(Long id,
    String name,
    @JsonProperty("background_image") String  backgroundImage, 
    Double rating,
    String released,
        java.util.List<CatalogGame.Tag> tags, @JsonProperty("esrb_rating") CatalogGame.Tag esrb) implements CatalogGame {
    public GameResultDTO(Long id,
    String name,
    String  backgroundImage, 
    Double rating,
    String released) {
        this(id, name, backgroundImage, rating, released, null, null);
    }
}