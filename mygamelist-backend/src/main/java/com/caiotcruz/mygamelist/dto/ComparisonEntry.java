package com.caiotcruz.mygamelist.dto;

public record ComparisonEntry(Long ownerId, Long rawgId, String title, String coverUrl,
                              String genres, Integer score, boolean favorite) {}
