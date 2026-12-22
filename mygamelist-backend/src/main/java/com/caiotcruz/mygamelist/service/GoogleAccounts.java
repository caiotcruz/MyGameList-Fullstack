package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.LoginResponseDTO;
import com.caiotcruz.mygamelist.dto.TextLimits;
import com.caiotcruz.mygamelist.infra.security.*;
import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.repository.UserRepository;
import java.util.UUID;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@lombok.RequiredArgsConstructor
public class GoogleAccounts {
    public record Result(String step, LoginResponseDTO session) {}
    private final UserRepository users;
    private final GoogleIdentity google;
    private final TokenService tokens;
    private final PasswordWork passwords;
    private final AuthenticationManager manager;
    private final UserLocks locks;
    private final RateLimits limits;

    @Transactional
    public Result login(GoogleIdentity.Identity id, String name, String password, String acceptedVersion) {
        User user = users.findByGoogleSubject(id.subject());
        if (user != null) {
            locks.lock(user.getId());
            if (!id.subject().equals(user.getGoogleSubject()) || !id.email().equals(user.getEmail()))
                throw unavailable();
            checkActive(user);
        } else {
            user = users.findByEmail(id.email());
            if (user != null) {
                checkActive(user);
                if (user.getGoogleSubject() != null) throw unavailable();
                if (password == null) return new Result("LINK", null);
                limits.check("auth_account_login", id.email(), 15, 900);
                if (!RequestLimits.validPassword(password, false)) throw unavailable();
                locks.lock(user.getId());
                checkActive(user);
                if (user.getGoogleSubject() != null || !id.email().equals(user.getEmail())) throw unavailable();
                var auth = passwords.authenticate(manager, id.email(), password);
                if (!(auth.getPrincipal() instanceof User owner) || !user.getId().equals(owner.getId()))
                    throw unavailable();
            } else {
                if (!id.authoritative()) throw new SecurityRejection(409, "VERIFY_FIRST",
                        "Para este endereço, cadastre-se por e-mail, confirme o código e depois vincule o Google.", 0);
                if (name == null) return new Result("CREATE", null);
                name = name.strip();
                if (name.length() < 2 || name.length() > TextLimits.NAME || users.existsByName(name))
                    throw new SecurityRejection(409, "NAME_INVALID", "Escolha outro nome de usuário com pelo menos 2 caracteres.", 0);
                limits.check("registration_global", "all", 30, 3600);
                user = new User();
                LegalTerms.accept(user,acceptedVersion);
                user.setEmail(id.email());
                user.setName(name);
                user.setEnabled(true);
                // No reusable local credential. The normal reset flow can set one later.
                user.setPassword(passwords.encode(UUID.randomUUID().toString()));
            }
            user.setGoogleSubject(id.subject());
            users.saveAndFlush(user);
        }
        // Losing a concurrent exchange rolls the entire transaction back.
        google.consume(id);
        return new Result("DONE", new LoginResponseDTO(tokens.generateToken(user), user.getId(), user.getName()));
    }

    private void checkActive(User user) {
        if (!user.isEnabled() || !user.isAccountNonLocked() || !user.isAccountNonExpired()) throw unavailable();
    }

    private SecurityRejection unavailable() {
        return new SecurityRejection(403, "GOOGLE_ACCOUNT", "Não foi possível vincular esta conta. Confira seu acesso por e-mail.", 0);
    }
}
