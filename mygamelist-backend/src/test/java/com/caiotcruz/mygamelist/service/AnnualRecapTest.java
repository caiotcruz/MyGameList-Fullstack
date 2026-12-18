package com.caiotcruz.mygamelist.service;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class AnnualRecapTest {
    @Test void opensOnDecemberTenAndRemainsAvailableNextYear(){
        var eve=LocalDate.of(2026,12,9);
        assertThrows(ResponseStatusException.class,()->AnnualRecap.authorize(2026,false,eve,true));
        AnnualRecap.authorize(2026,false,eve.plusDays(1),false);
        AnnualRecap.authorize(2026,false,LocalDate.of(2027,1,1),false);
    }
    @Test void previewRequiresPermissionAndIsOnlyForCurrentYear(){
        var date=LocalDate.of(2026,6,1);
        AnnualRecap.authorize(2026,true,date,true);
        assertThrows(ResponseStatusException.class,()->AnnualRecap.authorize(2026,true,date,false));
        assertThrows(ResponseStatusException.class,()->AnnualRecap.authorize(2027,true,date,true));
        assertThrows(ResponseStatusException.class,()->AnnualRecap.authorize(2025,true,date,true));
        assertThrows(ResponseStatusException.class,()->AnnualRecap.authorize(2027,false,date,true));
    }
}
