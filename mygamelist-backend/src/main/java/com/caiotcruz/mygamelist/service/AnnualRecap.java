package com.caiotcruz.mygamelist.service;

import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AnnualRecap {
    private final JdbcTemplate db;
    private final CommunitySafety safety;
    private final String previewEmail;
    private static final ZoneId BRAZIL=ZoneId.of("America/Sao_Paulo");

    public AnnualRecap(JdbcTemplate db, CommunitySafety safety,
                       @Value("${RECAP_PREVIEW_EMAIL:}") String previewEmail) {
        this.db=db;
        this.safety=safety;
        this.previewEmail=previewEmail.strip();
    }

    public record Access(int current, boolean released, boolean preview, List<Integer> years) {}
    public record Pick(long rawgId, String title, String cover, int score) {}
    public record Stat(String label, int count) {}
    public record Story(int year, boolean preview, LocalDate through, String name,
                        int games, int completed, int platinum, int reviewed, int posts,
                        int days, int[] months, List<Pick> top, int rated, Double average,
                        List<Stat> genres, List<Stat> platforms) {}

    // Activity.timestamp is a LocalDateTime written in the server's local time.
    // Convert the Brazilian calendar boundaries to the same convention.
    static LocalDateTime boundary(int year) {
        return LocalDate.of(year,1,1).atStartOfDay(BRAZIL)
                .withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }
    static boolean released(LocalDate today) {
        return !today.isBefore(LocalDate.of(today.getYear(),12,10));
    }
    static void authorize(int year, boolean preview, LocalDate today, boolean allowed) {
        if(year<1 || year>today.getYear() || (preview && (year!=today.getYear() || !allowed))
                || (!preview && year==today.getYear() && !released(today)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Retrospectiva indisponível.");
    }
    private boolean canPreview(String email) {
        return !previewEmail.isBlank() && previewEmail.equalsIgnoreCase(email);
    }

    private static final String VISIBLE="""
        FROM tb_activities a
        LEFT JOIN tb_user_game_list e ON e.game_id=a.game_id AND e.user_id=a.user_id
        LEFT JOIN tb_games g ON g.id=a.game_id
        WHERE a.user_id=? AND NOT a.is_private
          AND ((SELECT show_explicit FROM tb_users WHERE id=a.user_id) OR (NOT a.sensitive AND NOT EXISTS (SELECT 1 FROM tb_games cg JOIN tb_content_ratings cr ON cr.rawg_id=cg.rawg_id WHERE cg.id=a.game_id AND coalesce(cr.manual,cr.detected)='EXPLICIT')))
          AND ((a.type='POST' AND a.game_id IS NULL) OR e.is_hidden=false)
        """;

    @Transactional(readOnly=true)
    public Access access() {
        var user=safety.me();
        var today=LocalDate.now(BRAZIL);
        int year=today.getYear();
        var archive=db.queryForList("""
            SELECT DISTINCT CAST(extract(year FROM ((a.timestamp AT TIME ZONE ?) AT TIME ZONE 'America/Sao_Paulo')) AS integer)
            """ + VISIBLE + " AND a.timestamp<? ORDER BY 1 DESC",Integer.class,
            ZoneId.systemDefault().getId(),user.getId(),boundary(year));
        var years=new ArrayList<Integer>();
        if(released(today)) years.add(year);
        years.addAll(archive);
        return new Access(year,released(today),canPreview(user.getEmail()),years);
    }

    @Transactional(readOnly=true)
    public Story story(int year, boolean preview) {
        var user=safety.me();
        var now=ZonedDateTime.now(BRAZIL);
        authorize(year,preview,now.toLocalDate(),canPreview(user.getEmail()));
        var through=year==now.getYear()?now.toLocalDate():LocalDate.of(year,12,31);
        var days=new HashSet<LocalDate>();
        var titles=new HashSet<Long>();
        var completed=new HashSet<Long>();
        var platinum=new HashSet<Long>();
        var reviewed=new HashSet<Long>();
        var scores=new HashMap<Long,Pick>();
        var genres=new HashMap<String,Integer>();
        var platforms=new HashMap<Long,String>();
        int[] months=new int[12];
        class Totals { int posts; }
        var totals=new Totals();
        db.query("""
            SELECT a.timestamp,a.type,a.game_id,a.platform,g.rawg_id,g.title,g.cover_url,g.genre_slugs,
                   CASE WHEN a.type IN ('CHANGED_STATUS','RATED') THEN a.detail END AS detail
            """ + VISIBLE + """
             AND a.timestamp>=? AND a.timestamp<? AND a.timestamp<=?
             ORDER BY a.timestamp,a.id
            """,(RowCallbackHandler) rs->{
                LocalDate day=rs.getObject("timestamp",LocalDateTime.class).atZone(ZoneId.systemDefault())
                        .withZoneSameInstant(BRAZIL).toLocalDate();
                if(days.add(day)) months[day.getMonthValue()-1]++;
                String type=rs.getString("type");
                if("POST".equals(type)){ totals.posts++; return; }
                long id=rs.getLong("game_id");
                if(titles.add(id)) {
                    for(String slug:new HashSet<>(GenreMetadata.split(rs.getString("genre_slugs"))))
                        genres.merge(slug,1,Integer::sum);
                }
                if(rs.getString("platform")!=null) platforms.put(id,rs.getString("platform"));
                String detail=rs.getString("detail");
                if("REVIEWED".equals(type)) reviewed.add(id);
                if("CHANGED_STATUS".equals(type)){
                    if("PLATINUM".equals(detail)) platinum.add(id);
                    if("COMPLETED".equals(detail)||"PLATINUM".equals(detail)) completed.add(id);
                }
                if("RATED".equals(type) && detail!=null && detail.matches("[1-9]|10"))
                    scores.put(id,new Pick(rs.getLong("rawg_id"),rs.getString("title"),
                            rs.getString("cover_url"),Integer.parseInt(detail)));
            },user.getId(),boundary(year),boundary(year+1),now.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime());
        var distribution=new HashMap<String,Integer>();
        platforms.values().forEach(p->distribution.merge(p,1,Integer::sum));
        var top=scores.values().stream().sorted(Comparator.comparingInt(Pick::score).reversed()
                .thenComparingLong(Pick::rawgId)).limit(3).toList();
        Double average=scores.isEmpty()?null:Math.round(scores.values().stream()
                .mapToInt(Pick::score).average().orElseThrow()*10)/10.0;
        return new Story(year,preview,through,user.getName(),titles.size(),completed.size(),platinum.size(),
                reviewed.size(),totals.posts,days.size(),months,top,scores.size(),average,
                leaders(genres),leaders(distribution));
    }

    private static List<Stat> leaders(Map<String,Integer> counts) {
        return counts.entrySet().stream().map(e->new Stat(e.getKey(),e.getValue()))
                .sorted(Comparator.comparingInt(Stat::count).reversed().thenComparing(Stat::label))
                .limit(3).toList();
    }
}
