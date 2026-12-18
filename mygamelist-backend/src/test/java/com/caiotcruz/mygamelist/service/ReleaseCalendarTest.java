package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.client.RawgClient;
import com.caiotcruz.mygamelist.dto.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReleaseCalendarTest {
    private final RawgClient rawg=mock(RawgClient.class);
    private final GameService games=new GameService(null,null,rawg,null,null,null,null,null,ContentFixture.open());
    private final ReleaseCalendar calendar=new ReleaseCalendar(rawg,games,"test");
    private final YearMonth month=YearMonth.now(ZoneId.of("America/Sao_Paulo")).plusMonths(1);

    @Test void forwardsEntireMonthAndDropsUnknownDatesDuplicatesAndOutliers() throws Exception {
        var data=JsonMapper.builder().build().readValue("""
            {"count":50,"next":"not-for-the-browser","results":[
             {"id":8,"name":"B","released":"%s","parent_platforms":[{"platform":{"name":"PC"}}]},
             {"id":9,"name":"A","released":"%s","background_image":"cover"},
             {"id":8,"name":"B","released":"%s"},
             {"id":10,"name":"C","released":"%s","tba":true},
             {"id":11,"name":"D","released":"%s"},
             {"id":12,"name":"E","released":null},
             {"id":13,"name":"F","released":"invalid"}]}
            """.formatted(month.atEndOfMonth(),month.atDay(1),month.atEndOfMonth(),
                    month.atDay(2),month.minusMonths(1).atDay(1)),RawgReleases.class);
        when(rawg.releases("test",month.atDay(1)+","+month.atEndOfMonth(),null,"-added",40,1)).thenReturn(data);
        var page=calendar.list(month.toString(),null,null,1);
        assertTrue(page.more());
        assertEquals(List.of(9L,8L),page.items().stream().map(ReleaseCalendar.Release::id).toList());
        assertEquals("cover",page.items().get(0).cover());
        assertEquals(List.of("PC"),page.items().get(1).platforms());
    }

    @Test void specificDayUsesItsOwnQueryAndResolvedConsole() {
        when(rawg.parentPlatforms(null,100)).thenReturn(new RawgParentPlatforms(
                List.of(new RawgParentPlatforms.Parent(87,"nintendo"))));
        var date=month.atDay(3);
        when(rawg.releases("test",date+","+date,"87","-added",40,2))
                .thenReturn(new RawgReleases(40,List.of()));
        assertFalse(calendar.list(month.toString(),3,"NINTENDO",2).more());
    }

    @Test void rejectsInvalidRequestsLocally() {
        assertThrows(IllegalArgumentException.class,()->calendar.list(month.toString(),32,null,1));
        assertThrows(IllegalArgumentException.class,()->calendar.list(month.toString(),1,"INVALID",1));
        assertThrows(IllegalArgumentException.class,()->calendar.list(month.toString(),1,null,101));
        assertThrows(IllegalArgumentException.class,()->calendar.list(month.plusYears(3).toString(),1,null,1));
        verifyNoInteractions(rawg);
    }
}
