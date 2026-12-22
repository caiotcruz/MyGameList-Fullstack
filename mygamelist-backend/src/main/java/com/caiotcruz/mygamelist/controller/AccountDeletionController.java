package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.service.AccountDeletion;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/account/deletion")
@lombok.RequiredArgsConstructor
public class AccountDeletionController {
    private final AccountDeletion deletion;
    public record Confirmation(@NotNull @Pattern(regexp="[0-9]{8}") String code,
                               @NotNull @Pattern(regexp="EXCLUIR") String confirmation) {}

    @PostMapping("/request")
    @ResponseStatus(ACCEPTED)
    public void request() { deletion.request(); }

    @PostMapping("/confirm")
    @ResponseStatus(NO_CONTENT)
    public void confirm(@RequestBody @Valid Confirmation body) {
        if (!deletion.confirm(body.code()))
            throw new ResponseStatusException(BAD_REQUEST,"Código inválido, expirado ou sem tentativas. Solicite outro código.");
    }
}
