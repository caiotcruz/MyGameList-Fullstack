package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.service.PeopleDiscovery;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@lombok.RequiredArgsConstructor
public class DiscoveryController {
    private final PeopleDiscovery discovery;

    @GetMapping("/community/discover")
    public ResponseEntity<PeopleDiscovery.Page> discover(
            @RequestParam(defaultValue="FOR_YOU") PeopleDiscovery.Filter filter,
            @RequestParam(defaultValue="") String q,
            @RequestParam(defaultValue="") String cursor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(discovery.discover(filter,q,cursor));
    }
}
