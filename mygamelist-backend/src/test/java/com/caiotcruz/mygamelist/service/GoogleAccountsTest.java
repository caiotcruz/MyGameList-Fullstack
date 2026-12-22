package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.infra.security.*;
import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoogleAccountsTest {
    final UserRepository users = mock(UserRepository.class);
    final TokenService tokens = mock(TokenService.class);
    final PasswordWork passwords = mock(PasswordWork.class);
    final GoogleIdentity google = mock(GoogleIdentity.class);
    final AuthenticationManager manager = mock(AuthenticationManager.class);
    final GoogleAccounts accounts = new GoogleAccounts(users,google,tokens,passwords,manager,
            mock(UserLocks.class),mock(RateLimits.class));
    final GoogleIdentity.Identity id = new GoogleIdentity.Identity("subject","test@gmail.com",true,"nonce");

    User local() {
        var user = new User();
        user.setId(42L);
        user.setEnabled(true);
        user.setName("Player");
        user.setEmail(id.email());
        when(users.findByEmail(id.email())).thenReturn(user);
        return user;
    }

    @Test void registrationRequiresChosenName() {
        assertEquals("CREATE",accounts.login(id,null,null,null).step());
        verifyNoInteractions(tokens);
        when(passwords.encode(anyString())).thenReturn("hash");
        assertThrows(SecurityRejection.class,()->accounts.login(id,"Player",null,null));
        verify(users,never()).saveAndFlush(any());
        var result = accounts.login(id,"  Player  ",null,LegalTerms.VERSION);
        assertEquals("Player",result.session().name());
        verify(users).saveAndFlush(argThat(u -> u.isEnabled() && LegalTerms.VERSION.equals(u.getLegalVersion()) && u.getLegalAcceptedAt()!=null && "subject".equals(u.getGoogleSubject())
                && "hash".equals(u.getPassword()) && id.email().equals(u.getEmail())));
        verify(google).consume(id);
    }

    @Test void externalEmailRequiresLocalVerification() {
        var other = new GoogleIdentity.Identity("sub","test@example.org",false,"nonce");
        assertThrows(SecurityRejection.class,()->accounts.login(other,"Player",null,null));
        verifyNoInteractions(tokens);
    }

    @Test void emailMatchAndWrongPasswordNeverLink() {
        var user = local();
        assertEquals("LINK",accounts.login(id,"Player",null,null).step());
        when(passwords.authenticate(manager,id.email(),"bad")).thenThrow(new BadCredentialsException("bad"));
        assertThrows(BadCredentialsException.class,()->accounts.login(id,null,"bad",null));
        assertNull(user.getGoogleSubject());
        verifyNoInteractions(tokens);
    }

    @Test void passwordProofLinksExistingProfile() {
        var user = local();
        when(passwords.authenticate(manager,id.email(),"proof"))
                .thenReturn(new UsernamePasswordAuthenticationToken(user,null,user.getAuthorities()));
        assertEquals(42L,accounts.login(id,null,"proof",null).session().userId());
        assertEquals(id.subject(),user.getGoogleSubject());
        verify(google).consume(id);
    }

    @Test void returningUserCannotBeRenamedAndDisabledUserCannotLogin() {
        var user = local();
        user.setGoogleSubject(id.subject());
        when(users.findByGoogleSubject(id.subject())).thenReturn(user);
        assertEquals("Player",accounts.login(id,"Other",null,null).session().name());
        user.setEnabled(false);
        assertThrows(SecurityRejection.class,()->accounts.login(id,null,null,null));
        verify(tokens,times(1)).generateToken(user);
        verifyNoInteractions(passwords);
    }

    @Test void differentSubjectCannotReplaceBinding() {
        local().setGoogleSubject("other");
        assertThrows(SecurityRejection.class,()->accounts.login(id,null,"proof",null));
        verifyNoInteractions(tokens,passwords);
    }
}
