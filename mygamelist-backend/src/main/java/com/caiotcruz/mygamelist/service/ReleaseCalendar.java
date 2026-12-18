package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.client.RawgClient;
import com.caiotcruz.mygamelist.dto.GameSearchFilters;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReleaseCalendar {
    private static final int SIZE=40;
    private final RawgClient rawg;
    private final GameService games;
    private final String key;

    public ReleaseCalendar(RawgClient rawg, GameService games, @Value("${api.rawg.key}") String key) {
        this.rawg=rawg;
        this.games=games;
        this.key=key;
    }

    public record Release(long id,String title,String date,String cover,List<String> platforms) {}
    public record Page(List<Release> items, boolean more) {}

    public Page list(String month,Integer day,String console,int page) {
        var filter=new GameSearchFilters(null,null,null,console);
        YearMonth current=YearMonth.now(ZoneId.of("America/Sao_Paulo"));
        YearMonth selected;
        try { selected=YearMonth.parse(month); }
        catch (DateTimeException invalid) { throw new IllegalArgumentException("Mês inválido."); }
        if(selected.isBefore(current.minusMonths(24)) || selected.isAfter(current.plusMonths(24))
                || (day!=null && !selected.isValidDay(day)) || page<1 || page>100)
            throw new IllegalArgumentException("Período ou página inválidos.");

        LocalDate start=selected.atDay(day==null?1:day);
        LocalDate end=day==null?selected.atEndOfMonth():start;
        var data=rawg.releases(key,start+","+end,games.parentIds(filter),"-added",SIZE,page);
        if(data==null || data.results()==null)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Calendário indisponível.");
        var releases=new LinkedHashMap<Long,Release>();
        for(var game:games.catalog(data.results())) {
            if(game==null || game.id()==null || game.id()<=0 || game.name()==null || game.name().isBlank()
                    || game.released()==null || Boolean.TRUE.equals(game.tba())) continue;
            LocalDate date;
            try { date=LocalDate.parse(game.released()); }
            catch(DateTimeException invalid){continue;}
            if(date.isBefore(start)||date.isAfter(end))continue;
            var names=game.platforms()==null?List.<String>of():game.platforms().stream()
                    .filter(p->p!=null && p.platform()!=null).map(p->p.platform().name())
                    .filter(n->n!=null && !n.isBlank()).distinct().toList();
            releases.putIfAbsent(game.id(),new Release(game.id(),game.name(),date.toString(),game.cover(),names));
        }
        boolean more=page<100 && !data.results().isEmpty()
                && (data.count()==null?data.results().size()==SIZE:page*SIZE<data.count());
        return new Page(releases.values().stream().sorted(Comparator.comparing(Release::date)).toList(),more);
    }
}
