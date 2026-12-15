package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.GameDetailsDTO;
import com.caiotcruz.mygamelist.dto.GamePlatformOptionsDTO;
import com.caiotcruz.mygamelist.model.enums.GamePlatform;
import java.util.*;
import static com.caiotcruz.mygamelist.model.enums.GamePlatform.*;

public final class GamePlatformAvailability {
    private GamePlatformAvailability() {}

    // Exact, reviewed exceptions only. Revisit when new ports are released.
    private static final Set<String> NINTENDO_TITLES = Set.of(
        "the-legend-of-zelda", "the-legend-of-zelda-breath-of-the-wild",
        "the-legend-of-zelda-tears-of-the-kingdom", "the-legend-of-zelda-ocarina-of-time",
        "the-legend-of-zelda-majora-s-mask", "the-legend-of-zelda-echoes-of-wisdom",
        "the-legend-of-zelda-link-s-awakening", "the-legend-of-zelda-skyward-sword",
        "the-legend-of-zelda-the-wind-waker", "the-legend-of-zelda-twilight-princess",
        "the-legend-of-zelda-a-link-to-the-past", "super-mario-odyssey", "super-mario-bros-wonder"
    );
    private static final Set<String> GTA_VI_TITLES = Set.of(
        "grand-theft-auto-vi", "grand-theft-auto-6", "gta-vi", "gta-6"
    );

    public static GamePlatformOptionsDTO from(GameDetailsDTO game) {
        String title = key(game.name());
        if (NINTENDO_TITLES.contains(title)) return new GamePlatformOptionsDTO(true,List.of(NINTENDO));
        if (GTA_VI_TITLES.contains(title)) return new GamePlatformOptionsDTO(true,List.of(PLAYSTATION,XBOX));

        // Prefer the actual machines over broad or stale parent families.
        var available = families(game.platforms(), false);
        var parents = families(game.parentPlatforms(), true);
        if (available.isEmpty() || (available.equals(EnumSet.of(OTHER)) && !parents.isEmpty()))
            available = parents;

        var stores = EnumSet.noneOf(GamePlatform.class);
        if (game.stores()!=null) for (var entry:game.stores()) {
            if (entry==null || entry.store()==null) continue;
            var item=entry.store();
            var store=store(key(item.slug()));
            if (store==null) store=store(key(item.name()));
            if (store==null && item.id()!=null) store=store(key(RawgStoreCatalog.nameFor(item.id())));
            if (store!=null) stores.add(store);
        }
        if (available.isEmpty()) {
            available.addAll(stores);
            if (!Collections.disjoint(stores,EnumSet.of(STEAM,GOG,EPIC_GAMES,BATTLE_NET))) available.add(PC);
        } else if (available.contains(PC)) {
            stores.retainAll(EnumSet.of(STEAM,GOG,EPIC_GAMES,BATTLE_NET));
            available.addAll(stores);
        }
        return available.isEmpty() ? new GamePlatformOptionsDTO(false,List.of(GamePlatform.values()))
                                   : new GamePlatformOptionsDTO(true,List.copyOf(available));
    }

    private static EnumSet<GamePlatform> families(List<GameDetailsDTO.PlatformEntry> entries,boolean parent) {
        var result=EnumSet.noneOf(GamePlatform.class);
        if (entries==null) return result;
        for (var entry:entries) {
            if (entry==null || entry.platform()==null) continue;
            var item=entry.platform();
            var family=family(key(item.slug()));
            if (family==null) family=family(key(item.name()));
            if (family==null && item.id()!=null) {
                // RAWG parent IDs and device IDs are different namespaces.
                String id=item.id().toString();
                family=parent ? switch(id) {
                    case "1","5","6" -> PC;
                    case "2" -> PLAYSTATION;
                    case "3" -> XBOX;
                    case "4","8" -> MOBILE;
                    case "7" -> NINTENDO;
                    default -> OTHER;
                } : switch(id) {
                    case "4","5","6" -> PC;
                    case "7","8","9","10","11","13","24","26","43","49","79","83","105" -> NINTENDO;
                    case "18","187","16","15","27","19","17" -> PLAYSTATION;
                    case "1","186","14","80" -> XBOX;
                    case "3","21" -> MOBILE;
                    default -> OTHER;
                };
            }
            if (family!=null) result.add(family);
            else if (!key(item.name()).isEmpty() || !key(item.slug()).isEmpty()) result.add(OTHER);
        }
        return result;
    }

    private static GamePlatform family(String slug) {
        if (slug.startsWith("nintendo") || Set.of("switch","switch-2","wii","wii-u","gamecube","nes","snes",
            "game-boy","game-boy-color","game-boy-advance","3ds","ds","n64").contains(slug)) return NINTENDO;
        if (slug.startsWith("playstation") || slug.matches("ps-?[1-5]|ps-vita|psp")) return PLAYSTATION;
        if (slug.startsWith("xbox")) return XBOX;
        if (Set.of("pc","windows","mac","macos","mac-os","linux","apple-macintosh").contains(slug)) return PC;
        if (Set.of("ios","android","iphone","ipad").contains(slug)) return MOBILE;
        return null;
    }
    private static GamePlatform store(String slug) {
        return switch(slug) {
            case "steam" -> STEAM;
            case "gog","gog-com" -> GOG;
            case "epic-games","epic-games-store" -> EPIC_GAMES;
            case "battle-net","battlenet" -> BATTLE_NET;
            case "nintendo","nintendo-store","nintendo-eshop" -> NINTENDO;
            case "playstation-store" -> PLAYSTATION;
            case "xbox-store","xbox-360-store" -> XBOX;
            case "app-store","google-play","apple-appstore" -> MOBILE;
            default -> null;
        };
    }
    private static String key(String value) {
        return value==null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");
    }
}
