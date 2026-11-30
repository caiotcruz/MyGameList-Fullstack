package com.caiotcruz.mygamelist.dto;
import com.caiotcruz.mygamelist.model.enums.GamePlatform;
public record GamePlatformCountDTO(GamePlatform platform, long users) {}
