package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.service.AnnualRecap;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/recap")
@lombok.RequiredArgsConstructor
public class RecapController {
    private final AnnualRecap recap;

    @GetMapping
    public ResponseEntity<AnnualRecap.Access> access(){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(recap.access());
    }

    @GetMapping("/{year}")
    public ResponseEntity<AnnualRecap.Story> story(@PathVariable int year,
            @RequestParam(defaultValue="false") boolean preview){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(recap.story(year,preview));
    }
}
