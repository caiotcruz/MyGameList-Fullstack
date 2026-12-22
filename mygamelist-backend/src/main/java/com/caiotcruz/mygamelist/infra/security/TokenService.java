package com.caiotcruz.mygamelist.infra.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTCreationException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.caiotcruz.mygamelist.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class TokenService {

    @Value("${api.security.token.secret}")
    private String secret;

    @jakarta.annotation.PostConstruct
    void validateSecret(){if(secret==null || secret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<32)
        throw new IllegalStateException("JWT_SECRET must contain at least 32 bytes");}

    public String generateToken(User user) {
        // Both password and Google sign-in arrive here after proof of identity.
        if (user.isRestricted()) {
            String message = user.isBanned() ? "Conta banida por tempo indeterminado." :
                    "Conta suspensa até " + java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
                            .withZone(java.time.ZoneId.of("America/Sao_Paulo")).format(user.getSuspendedUntil())
                            + " (horário de Brasília).";
            throw new SecurityRejection(403, user.isBanned() ? "ACCOUNT_BANNED" : "ACCOUNT_SUSPENDED",
                    message + " Motivo: " + user.getRestrictionReason(), 0);
        }
        try {
            Algorithm algorithm = Algorithm.HMAC256(secret);
            return JWT.create()
                    .withIssuer("mygamelist") 
                    .withSubject(user.getEmail())
                    .withClaim("uid", user.getId())
                    .withClaim("version", user.getTokenVersion()) 
                    .withExpiresAt(genExpirationDate()) 
                    .sign(algorithm); 
        } catch (JWTCreationException exception) {
            throw new RuntimeException("Erro ao gerar token JWT", exception);
        }
    }

    public String validateToken(String token) {
        try {
            Algorithm algorithm = Algorithm.HMAC256(secret);
            return JWT.require(algorithm)
                    .withIssuer("mygamelist")
                    .build()
                    .verify(token)
                    .getSubject();
        } catch (JWTVerificationException exception) {

            return "";
        }
    }

    public boolean matchesVersion(String token, User user) {
        try {
            var verified = JWT.require(Algorithm.HMAC256(secret))
                    .withIssuer("mygamelist").build().verify(token);
            Long id = verified.getClaim("uid").asLong();
            Integer version = verified.getClaim("version").asInt();
            return id != null && id.equals(user.getId()) && version != null && version == user.getTokenVersion();
        } catch (JWTVerificationException ex) {
            return false;
        }
    }

    private Instant genExpirationDate() {
        return Instant.now().plus(2, java.time.temporal.ChronoUnit.HOURS);
    }
}