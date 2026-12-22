package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.service.SanctionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/safety/moderation/sanctions")
@lombok.RequiredArgsConstructor
public class SanctionController {
    private final SanctionService sanctions;

    @GetMapping
    public SanctionService.Page history(@RequestParam(defaultValue="ACTIVE") SanctionService.Filter filter,
            @RequestParam(required=false) @Positive Long userId,@RequestParam(defaultValue="0") int page) {
        return sanctions.list(filter,userId,page);
    }

    @GetMapping("/{id}")
    public SanctionService.Account account(@PathVariable @Positive long id) {
        return sanctions.account(id);
    }

    @PostMapping("/{id}")
    public void apply(@PathVariable @Positive long id,@Valid @RequestBody SanctionService.Apply form) {
        sanctions.apply(id,form);
    }

    @PostMapping("/{id}/{sanction}/revoke")
    public void revoke(@PathVariable @Positive long id,@PathVariable @Positive long sanction,
            @Valid @RequestBody SanctionService.Revoke form) {
        sanctions.revoke(id,sanction,form);
    }
}
