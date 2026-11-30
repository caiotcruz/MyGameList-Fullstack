package com.caiotcruz.mygamelist.dto;
import java.util.Set;
/** Validated upstream filters; scores refer to Metacritic, not community ratings. */
public record GameSearchFilters(String genre, Integer minMetacritic, String ordering, String console) {
    private static final Set<String> GENRES = Set.of("action","indie","adventure","role-playing-games-rpg","strategy","shooter","casual","simulation","puzzle","arcade","platformer","racing","sports","fighting","family","board-games","educational","card","massively-multiplayer");
    private static final Set<String> ORDERINGS = Set.of("", "-metacritic", "-released", "released", "name", "-added");
    public GameSearchFilters(String genre,Integer minMetacritic,String ordering){this(genre,minMetacritic,ordering,null);}
    public GameSearchFilters {
        console = console == null ? "" : console.trim();
        if(!Set.of("","PC","PLAYSTATION","XBOX","NINTENDO","MOBILE").contains(console))throw new IllegalArgumentException("Console / sistema inválido.");
        genre = genre == null ? "" : genre.trim();
        ordering = ordering == null ? "" : ordering.trim();
        if (!genre.isEmpty() && !GENRES.contains(genre)) throw new IllegalArgumentException("Gênero inválido.");
        if (minMetacritic != null && (minMetacritic < 0 || minMetacritic > 100)) throw new IllegalArgumentException("Nota Metacritic deve estar entre 0 e 100.");
        if (!ORDERINGS.contains(ordering)) throw new IllegalArgumentException("Ordenação inválida.");
    }
    public Set<String> parentSlugs(){
        return switch(console){
            case "PC" -> Set.of("pc");
            case "PLAYSTATION" -> Set.of("playstation");
            case "XBOX" -> Set.of("xbox");
            case "NINTENDO" -> Set.of("nintendo");
            case "MOBILE" -> Set.of("ios","android");
            default -> Set.of();
        };
    }
    public String metacriticRange() { return minMetacritic == null ? null : minMetacritic + ",100"; }
}
