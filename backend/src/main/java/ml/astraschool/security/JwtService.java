package ml.astraschool.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private final SecretKey signingKey;
    private final Duration tokenLifetime;

    public JwtService(
            @Value("${app.security.jwt.secret}") String base64Secret,
            @Value("${app.security.jwt.access-token-minutes:15}") long accessTokenMinutes) {
        if (base64Secret == null || base64Secret.isBlank()) {
            throw new IllegalStateException("La variable JWT_SECRET doit être configurée.");
        }
        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(base64Secret);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("JWT_SECRET doit être une clé Base64 valide.", exception);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET doit contenir au moins 32 octets après décodage Base64.");
        }
        if (accessTokenMinutes < 1 || accessTokenMinutes > 120) {
            throw new IllegalStateException("La durée du jeton JWT doit être comprise entre 1 et 120 minutes.");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.tokenLifetime = Duration.ofMinutes(accessTokenMinutes);
    }

    public String generateAccessToken(SchoolUserDetails user) {
        Instant now = Instant.now();
        List<String> authorities = user.getAuthorities().stream()
                .map(authority -> authority.getAuthority()).toList();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("uid", user.getId().toString())
                .claim("authorities", authorities)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(tokenLifetime)))
                .signWith(signingKey)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(signingKey).build()
                .parseSignedClaims(token).getPayload();
    }

    public long getLifetimeSeconds() {
        return tokenLifetime.toSeconds();
    }
}
