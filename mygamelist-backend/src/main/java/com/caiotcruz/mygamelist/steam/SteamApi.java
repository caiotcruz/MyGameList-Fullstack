package com.caiotcruz.mygamelist.steam;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class SteamApi {
    static final String ENDPOINT = "https://steamcommunity.com/openid/login";
    static final String NS = "http://specs.openid.net/auth/2.0";
    // The claimed identifier is signed data, never a destination for an HTTP call.
    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile(
        "https?://steamcommunity[.]com/openid/id/[0-9]{17}");
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper mapper = JsonMapper.builder().build();
    @Value("${STEAM_API_KEY:}") private String key;
    @Value("${app.frontend-url}") private String front;

    boolean enabled() { return key != null && !key.isBlank(); }
    private String origin() { return front.replaceFirst("/+$",""); }
    private String callback(UUID state) { return origin()+"/steam?state="+state; }

    private static String encode(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
    private static String form(Map<String,String> values) {
        return values.entrySet().stream().map(e -> encode(e.getKey())+"="+encode(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    String authorize(UUID state) {
        String select=NS+"/identifier_select";
        return ENDPOINT+"?"+form(Map.of("openid.ns",NS,"openid.mode","checkid_setup",
            "openid.identity",select,"openid.claimed_id",select,
            "openid.realm",origin()+"/","openid.return_to",callback(state)));
    }

    static boolean valid(Map<String,String> m,String expected,Instant now) {
        String id=m.getOrDefault("openid.claimed_id","");
        if (!NS.equals(m.get("openid.ns")) || !"id_res".equals(m.get("openid.mode"))
            || !ENDPOINT.equals(m.get("openid.op_endpoint")) || !expected.equals(m.get("openid.return_to"))
            || !id.equals(m.get("openid.identity")) || !ID.matcher(id).matches()) return false;
        var signed=Arrays.asList(m.getOrDefault("openid.signed","").split(","));
        if (!signed.containsAll(List.of("op_endpoint","identity","claimed_id","return_to","assoc_handle","response_nonce"))) return false;
        String nonce=m.getOrDefault("openid.response_nonce","");
        if(nonce.length()<20 || nonce.length()>255) return false;
        try {
            Instant issued=Instant.parse(nonce.substring(0,20));
            return issued.isAfter(now.minusSeconds(600)) && issued.isBefore(now.plusSeconds(60));
        } catch(java.time.format.DateTimeParseException e){ return false; }
    }

    String verify(UUID state,Map<String,String> fields) {
        if (!valid(fields,callback(state),Instant.now())) return null;
        Map<String,String> check=new HashMap<>();
        for(String name:List.of("ns","op_endpoint","claimed_id","identity","return_to","response_nonce",
                "assoc_handle","signed","sig","invalidate_handle")) {
            String k="openid."+name;
            if(fields.containsKey(k)) check.put(k,fields.get(k));
        }
        check.put("openid.mode","check_authentication");
        String body=request(HttpRequest.newBuilder(URI.create(ENDPOINT))
            .header("Content-Type","application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form(check))));
        return body.lines().anyMatch("is_valid:true"::equals) ?
            fields.get("openid.claimed_id").substring(fields.get("openid.claimed_id").lastIndexOf('/')+1) : null;
    }

    static class Failure extends RuntimeException {
        final int status;
        Failure(int status){this.status=status;}
        Failure(int status,Throwable cause){super(cause);this.status=status;}
    }

    private String request(HttpRequest.Builder builder) {
        try {
            var response=client.send(builder.timeout(Duration.ofSeconds(18)).build(),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()!=200) throw new Failure(response.statusCode());
            return response.body();
        } catch(InterruptedException e){
            Thread.currentThread().interrupt();
            throw new Failure(503);
        } catch(java.net.http.HttpTimeoutException e){throw new Failure(504,e);}
        catch(java.io.IOException e){throw new Failure(503,e);}
    }

    private JsonNode get(String path,String id,String extra) {
        URI uri=URI.create("https://api.steampowered.com/"+path+"/v1/?key="+encode(key.trim())+"&steamid="+id+extra);
        return mapper.readTree(request(HttpRequest.newBuilder(uri).GET()));
    }

    record Owned(long app,String title,Long minutes) {}
    record Badge(String name,boolean unlocked) {}

    List<Owned> library(String id) {
        return parseGames(get("IPlayerService/GetOwnedGames",id,"&include_appinfo=1&include_played_free_games=1").path("response"));
    }

    static List<Owned> parseGames(JsonNode response) {
        var games=new LinkedHashMap<Long,Owned>();
        if (!response.path("game_count").isIntegralNumber()) throw new Failure(403);
        if(response.path("games").isArray()) for(var game:response.path("games")){
            long app=game.path("appid").asLong(0);
            String title=game.path("name").asString("");
            long mins=game.path("playtime_forever").asLong(-1);
            if(app>0) games.put(app,new Owned(app,title.isBlank()?"Steam #"+app:title,mins<0?null:mins));
        }
        if(games.size()!=response.path("game_count").asInt(-1)) throw new Failure(206);
        return List.copyOf(games.values());
    }

    List<Badge> achievements(String id,long app) {
        JsonNode stats=get("ISteamUserStats/GetPlayerAchievements",id,"&appid="+app+"&l=brazilian").path("playerstats");
        if(!id.equals(stats.path("steamID").asString("")) || !stats.path("success").asBoolean(false)
            || !stats.path("achievements").isArray()) return null;
        List<Badge> badges=new ArrayList<>();
        for(var a:stats.path("achievements")){
            String name=a.path("name").asString("");
            badges.add(new Badge(name.isBlank()?a.path("apiname").asString(""):name,
                a.path("achieved").isIntegralNumber() && a.path("achieved").asInt()==1));
        }
        return badges;
    }

    static boolean perfect(List<Badge> badges) {
        return badges!=null && !badges.isEmpty() && badges.stream().allMatch(Badge::unlocked);
    }
}
