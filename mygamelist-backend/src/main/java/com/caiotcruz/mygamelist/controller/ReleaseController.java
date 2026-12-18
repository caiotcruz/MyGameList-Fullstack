package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.service.ReleaseCalendar;
import org.springframework.web.bind.annotation.*;

@RestController
@lombok.RequiredArgsConstructor
public class ReleaseController {
    private final ReleaseCalendar calendar;

    @GetMapping("/games/releases")
    public ReleaseCalendar.Page releases(@RequestParam(defaultValue="") String month,
            @RequestParam(required=false) Integer day,
            @RequestParam(required=false) String console,
            @RequestParam(defaultValue="1") int page) {
        return calendar.list(month,day,console,page);
    }
}
