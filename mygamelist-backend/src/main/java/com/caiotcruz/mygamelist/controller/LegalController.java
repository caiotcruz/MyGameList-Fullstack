package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.repository.UserRepository;
import com.caiotcruz.mygamelist.service.LegalTerms;
import com.caiotcruz.mygamelist.service.UserLocks;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;

@RestController
@RequestMapping("/account/legal")
@lombok.RequiredArgsConstructor
public class LegalController {
    private final UserLocks locks;
    private final UserRepository users;
    public record Acceptance(String acceptedVersion) {}
    public record Receipt(String version, Instant acceptedAt) {
        static Receipt of(User user) {
            return new Receipt(user.getLegalVersion(),user.getLegalAcceptedAt());
        }
    }
    @GetMapping
    public Receipt status(@AuthenticationPrincipal User user) {
        return Receipt.of(user);
    }
    @PostMapping
    @Transactional
    public Receipt accept(@AuthenticationPrincipal User principal, @RequestBody Acceptance request) {
        locks.lock(principal.getId());
        User user=users.findById(principal.getId()).orElseThrow();
        LegalTerms.accept(user,request.acceptedVersion());
        return Receipt.of(user);
    }
}
