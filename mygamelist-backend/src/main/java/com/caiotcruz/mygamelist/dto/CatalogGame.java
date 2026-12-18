package com.caiotcruz.mygamelist.dto;

import java.util.List;

public interface CatalogGame {
    Long id();
    String name();
    List<Tag> tags();
    Tag esrb();
    default String description() { return null; }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown=true)
    record Tag(String slug, String name) {}
}
