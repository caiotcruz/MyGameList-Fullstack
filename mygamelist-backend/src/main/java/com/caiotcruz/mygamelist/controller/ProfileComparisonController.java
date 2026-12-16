package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.service.ProfileComparison;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@lombok.RequiredArgsConstructor
public class ProfileComparisonController {
    private final ProfileComparison comparison;

    @GetMapping("/users/{id}/comparison")
    public ResponseEntity<ProfileComparison.Result> compare(@PathVariable Long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(comparison.compare(id));
    }
}
