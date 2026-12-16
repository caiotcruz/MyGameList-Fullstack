package com.caiotcruz.mygamelist.infra.security;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class GoogleIdentity {
    public record Challenge(String clientId, String nonce) {}
    public record Identity(String subject, String email, boolean authoritative, String nonce) {}

    private static final String PREFIX = "mgl:google:nonce:";
    private final String clientId;
    private final StringRedisTemplate redis;
    private final JwtDecoder decoder;

    @org.springframework.beans.factory.annotation.Autowired
    public GoogleIdentity(@Value("${GOOGLE_CLIENT_ID:}") String clientId, StringRedisTemplate redis) {
        this(clientId, redis, httpClient());
    }

    private static RestTemplate httpClient() {
        var http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(3000);
        http.setReadTimeout(4000);
        return new RestTemplate(http);
    }

    GoogleIdentity(String clientId, StringRedisTemplate redis, RestTemplate client) {
        this.clientId = clientId.trim();
        this.redis = redis;
        decoder = NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
                .restOperations(client).build();
    }

    public Challenge start() {
        if (clientId.isBlank()) return new Challenge("", "");
        String nonce = UUID.randomUUID().toString();
        redis.opsForValue().set(PREFIX + nonce, "1", Duration.ofMinutes(10));
        return new Challenge(clientId, nonce);
    }

    public Identity verify(String credential) {
        if (clientId.isBlank()) throw invalid();
        try {
            return claims(decoder.decode(credential));
        } catch (BadJwtException e) {
            throw invalid();
        } catch (JwtException e) {
            throw new SecurityRejection(503, "GOOGLE_BUSY", "Google indisponível. Tente novamente.", 5);
        }
    }

    Identity claims(Jwt jwt) {
        String issuer = jwt.getClaimAsString("iss");
        String email = RequestLimits.email(jwt.getClaimAsString("email"));
        String sub = jwt.getSubject();
        String nonce = jwt.getClaimAsString("nonce");
        String hd = jwt.getClaimAsString("hd");
        Instant now = Instant.now();
        if (!("https://accounts.google.com".equals(issuer) || "accounts.google.com".equals(issuer))
                || !List.of(clientId).equals(jwt.getAudience())
                || (jwt.hasClaim("azp") && !clientId.equals(jwt.getClaimAsString("azp")))
                || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(now)
                || jwt.getIssuedAt() == null || jwt.getIssuedAt().isAfter(now.plusSeconds(60))
                || !Boolean.TRUE.equals(jwt.getClaim("email_verified"))
                || email == null || email.length() > 254 || email.indexOf('@') < 1
                || sub == null || sub.isBlank() || sub.length() > 255
                || nonce == null || nonce.length() != 36) throw invalid();
        if (!Boolean.TRUE.equals(redis.hasKey(PREFIX + nonce))) throw invalid();
        return new Identity(sub, email, email.endsWith("@gmail.com") || (hd != null && !hd.isBlank()), nonce);
    }

    public void consume(Identity identity) {
        if (!Boolean.TRUE.equals(redis.delete(PREFIX + identity.nonce()))) throw invalid();
    }

    private SecurityRejection invalid() {
        return new SecurityRejection(401, "GOOGLE_INVALID", "Confirme novamente sua conta Google.", 0);
    }
}
