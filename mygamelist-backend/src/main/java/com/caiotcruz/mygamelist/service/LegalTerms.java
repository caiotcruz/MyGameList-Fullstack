package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.infra.security.SecurityRejection;
import java.time.Instant;

public final class LegalTerms {
    private LegalTerms() {}
    // One published edition pairs the Terms with its Privacy Notice.
    public static final String VERSION = "2026-12-22";

    public static void accept(User user, String version) {
        if (!VERSION.equals(version))
            throw new SecurityRejection(400,"LEGAL_VERSION",
                    "Confira a versão atual dos Termos e da Política de Privacidade e marque o aceite.",0);
        if (VERSION.equals(user.getLegalVersion()) && user.getLegalAcceptedAt()!=null) return;
        user.setLegalVersion(VERSION);
        user.setLegalAcceptedAt(Instant.now());
    }
}
