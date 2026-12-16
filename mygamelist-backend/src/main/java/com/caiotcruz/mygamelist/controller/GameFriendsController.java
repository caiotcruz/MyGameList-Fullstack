package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.service.GameFriends;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@lombok.RequiredArgsConstructor
public class GameFriendsController {
    private final GameFriends friends;

    @GetMapping("/games/{rawgId}/friends")
    public ResponseEntity<GameFriends.Page> players(@PathVariable long rawgId,
            @RequestParam(defaultValue="AUTO") GameFriends.Scope scope,
            @RequestParam(defaultValue="0") int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(friends.find(rawgId,scope,page));
    }
}
