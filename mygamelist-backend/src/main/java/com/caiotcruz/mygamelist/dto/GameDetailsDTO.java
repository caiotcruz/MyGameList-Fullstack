package com.caiotcruz.mygamelist.dto;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.caiotcruz.mygamelist.dto.CatalogGame;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
@JsonIgnoreProperties(ignoreUnknown=true)
public record GameDetailsDTO(Long id,String name,
 @JsonProperty("description_raw") String description,
 @JsonProperty("background_image") String backgroundImage,
 String released,Integer metacritic,
 List<com.caiotcruz.mygamelist.dto.rawg.RawgGenre> genres,
 List<PlatformEntry> platforms,
 @JsonProperty("parent_platforms") List<PlatformEntry> parentPlatforms,
 List<StoreEntry> stores,
        java.util.List<CatalogGame.Tag> tags, @JsonProperty("esrb_rating") CatalogGame.Tag esrb) implements CatalogGame {
    public GameDetailsDTO(Long id,String name,
 String description,
 String backgroundImage,
 String released,Integer metacritic,
 List<com.caiotcruz.mygamelist.dto.rawg.RawgGenre> genres,
 List<PlatformEntry> platforms,
 List<PlatformEntry> parentPlatforms,
 List<StoreEntry> stores) {
        this(id, name, description, backgroundImage, released, metacritic, genres, platforms, parentPlatforms, stores, null, null);
    }

 public GameDetailsDTO(Long id,String name,String description,String image,String released,Integer metacritic){this(id,name,description,image,released,metacritic,null,null,null,null);}
 public GameDetailsDTO(Long id,String name,String description,String image,String released,Integer metacritic,List<com.caiotcruz.mygamelist.dto.rawg.RawgGenre> genres){this(id,name,description,image,released,metacritic,genres,null,null,null);}
 @JsonIgnoreProperties(ignoreUnknown=true) public record PlatformEntry(CatalogItem platform) {}
 @JsonIgnoreProperties(ignoreUnknown=true) public record StoreEntry(CatalogItem store) {}
 @JsonIgnoreProperties(ignoreUnknown=true) public record CatalogItem(Long id,String slug,String name) {}
}
