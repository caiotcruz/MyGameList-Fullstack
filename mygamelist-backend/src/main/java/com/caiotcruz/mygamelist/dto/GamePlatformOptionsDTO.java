package com.caiotcruz.mygamelist.dto;
import java.util.List;
import com.caiotcruz.mygamelist.model.enums.GamePlatform;
public record GamePlatformOptionsDTO(boolean known,List<GamePlatform> platforms) {}
