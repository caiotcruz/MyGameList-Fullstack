package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.dto.*;
import com.caiotcruz.mygamelist.infra.security.GoogleIdentity;
import com.caiotcruz.mygamelist.service.GoogleAccounts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth/google")
public class GoogleAuthController {
    public record Request(@NotBlank @Size(max=8192) String credential,
                          @Size(max=TextLimits.NAME) String name,
                          @Size(max=72) String password, String acceptedVersion) {}

    private final GoogleIdentity google;
    private final GoogleAccounts accounts;

    public GoogleAuthController(GoogleIdentity google, GoogleAccounts accounts) {
        this.google = google;
        this.accounts = accounts;
    }

    @PostMapping("/start")
    public ResponseEntity<GoogleIdentity.Challenge> start() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(google.start());
    }

    @PostMapping
    public ResponseEntity<GoogleAccounts.Result> login(@RequestBody @Valid Request request) {
        var identity = google.verify(request.credential());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(accounts.login(identity, request.name(), request.password(), request.acceptedVersion()));
    }
}
