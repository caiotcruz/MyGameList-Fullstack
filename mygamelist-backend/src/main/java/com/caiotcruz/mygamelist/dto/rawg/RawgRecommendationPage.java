package com.caiotcruz.mygamelist.dto.rawg;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.caiotcruz.mygamelist.dto.CatalogGame;
import java.util.List;
public record RawgRecommendationPage(List<Candidate> results) {
    public record Candidate(Long id, String name, @JsonProperty("background_image") String cover,
        Double rating, @JsonProperty("ratings_count") Integer ratingsCount, List<RawgGenre> genres,
        java.util.List<CatalogGame.Tag> tags, @JsonProperty("esrb_rating") CatalogGame.Tag esrb) implements CatalogGame {
    public Candidate(Long id, String name, String cover,
        Double rating, Integer ratingsCount, List<RawgGenre> genres) {
        this(id, name, cover, rating, ratingsCount, genres, null, null);
    }
}
}
