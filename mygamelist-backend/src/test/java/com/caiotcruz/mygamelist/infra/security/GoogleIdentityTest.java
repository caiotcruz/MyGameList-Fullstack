package com.caiotcruz.mygamelist.infra.security;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoogleIdentityTest {
    final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    final GoogleIdentity google = new GoogleIdentity("client", redis);
    final String nonce = UUID.randomUUID().toString();

    Jwt.Builder token() {
        return Jwt.withTokenValue("fixture").header("alg","RS256").subject("123")
            .claim("iss","https://accounts.google.com").claim("aud",java.util.List.of("client"))
            .claim("email_verified",true).claim("email","Example@Gmail.com").claim("nonce",nonce)
            .issuedAt(Instant.now().minusSeconds(10)).expiresAt(Instant.now().plusSeconds(60));
    }

    @Test void validatesIdentityAndConsumesChallengeOnlyOnce() {
        when(redis.hasKey(anyString())).thenReturn(true);
        when(redis.delete(anyString())).thenReturn(true,false);
        var id = google.claims(token().build());
        assertEquals("example@gmail.com",id.email());
        assertTrue(id.authoritative());
        google.consume(id);
        assertThrows(SecurityRejection.class,()->google.consume(id));
    }

    @Test void rejectsInvalidClaims() {
        when(redis.hasKey(anyString())).thenReturn(true);
        for (Jwt jwt : java.util.List.of(token().claim("aud",java.util.List.of("other")).build(),
                token().claim("iss","https://example.org").build(), token().claim("azp","other").build(),
                token().claim("email_verified",false).build(),token().expiresAt(Instant.now().minusSeconds(2)).build()))
            assertThrows(SecurityRejection.class,()->google.claims(jwt));
    }

    @Test void rejectsMissingChallengeOrMalformedToken() {
        assertThrows(SecurityRejection.class,()->google.claims(token().build()));
        assertThrows(SecurityRejection.class,()->google.verify("not-a-token"));
    }

    @Test void verifiesRealSignatureWithSimulatedGoogleKeys() throws Exception {
        var key = new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID("local").generate();
        var client = new org.springframework.web.client.RestTemplate();
        var server = org.springframework.test.web.client.MockRestServiceServer.bindTo(client).build();
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers
                .requestTo("https://www.googleapis.com/oauth2/v3/certs"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        new com.nimbusds.jose.jwk.JWKSet(key.toPublicJWK()).toString(),
                        org.springframework.http.MediaType.APPLICATION_JSON));
        var verifier = new GoogleIdentity("client",redis,client);
        when(redis.hasKey(anyString())).thenReturn(true);
        var claims = new com.nimbusds.jwt.JWTClaimsSet.Builder().issuer("https://accounts.google.com")
                .audience("client").subject("123").claim("nonce",nonce)
                .claim("email","example@gmail.com").claim("email_verified",true)
                .issueTime(new java.util.Date()).expirationTime(java.util.Date.from(Instant.now().plusSeconds(300))).build();
        var jwt = new com.nimbusds.jwt.SignedJWT(new com.nimbusds.jose.JWSHeader.Builder(
                com.nimbusds.jose.JWSAlgorithm.RS256).keyID("local").build(),claims);
        jwt.sign(new com.nimbusds.jose.crypto.RSASSASigner(key));
        String valid = jwt.serialize();
        assertEquals("123",verifier.verify(valid).subject());
        int start = valid.lastIndexOf('.')+1;
        String altered = valid.substring(0,start) + (valid.charAt(start)=='A'?'B':'A') + valid.substring(start+1);
        assertThrows(SecurityRejection.class,()->verifier.verify(altered));
        server.verify();
    }

    @Test void disabledByDefault() {
        var disabled = new GoogleIdentity("",redis);
        assertTrue(disabled.start().clientId().isEmpty());
        assertThrows(SecurityRejection.class,()->disabled.verify("anything"));
        verifyNoInteractions(redis);
    }
}
