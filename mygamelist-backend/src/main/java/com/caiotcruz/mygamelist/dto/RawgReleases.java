package com.caiotcruz.mygamelist.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.caiotcruz.mygamelist.dto.CatalogGame;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown=true)
public record RawgReleases(Integer count, List<Game> results) {
    @JsonIgnoreProperties(ignoreUnknown=true)
    public record Game(Long id, String name, String released, Boolean tba,
                       @JsonProperty("background_image") String cover,
                       @JsonProperty("parent_platforms") List<Parent> platforms,
        java.util.List<CatalogGame.Tag> tags, @JsonProperty("esrb_rating") CatalogGame.Tag esrb) implements CatalogGame {
    public Game(Long id, String name, String released, Boolean tba,
                       String cover,
                       List<Parent> platforms) {
        this(id, name, released, tba, cover, platforms, null, null);
    }
}
    @JsonIgnoreProperties(ignoreUnknown=true)
    public record Parent(Platform platform) {}
    @JsonIgnoreProperties(ignoreUnknown=true)
    public record Platform(String name) {}
}
