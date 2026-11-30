package com.caiotcruz.mygamelist.dto;
import java.util.List;
@com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
public record RawgParentPlatforms(List<Parent> results) {
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public record Parent(Integer id,String slug) {}
}
