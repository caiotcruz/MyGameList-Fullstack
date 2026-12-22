package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.infra.security.SecurityRejection;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LegalTermsTest {
    @Test void rejectsUnknownEditionsAndPreservesFirstAcceptance() {
        var user=new User();
        assertThrows(SecurityRejection.class,()->LegalTerms.accept(user,null));
        assertThrows(SecurityRejection.class,()->LegalTerms.accept(user,"2025-01-01"));
        assertNull(user.getLegalAcceptedAt());
        LegalTerms.accept(user,LegalTerms.VERSION);
        var first=user.getLegalAcceptedAt();
        assertNotNull(first);
        LegalTerms.accept(user,LegalTerms.VERSION);
        assertEquals(first,user.getLegalAcceptedAt());
    }
}
