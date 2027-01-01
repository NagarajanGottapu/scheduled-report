package com.growfin.scheduledreport.security;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.entity.AppUser;
import com.growfin.scheduledreport.entity.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationMinutes;

    public JwtService(AppProperties appProperties) {
        String secret = appProperties.jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("APP_JWT_SECRET must be at least 32 bytes long");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMinutes = appProperties.jwt().expirationMinutes();
    }

    public String generateToken(AppUser user) {
        Instant now = Instant.now();
        Instant exp = now.plus(expirationMinutes, ChronoUnit.MINUTES);
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("uid", user.getId())
                .claim("role", user.getRole().name())
                .claim("name", user.getDisplayName())
                .claim("tz", user.getTimezone())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
    }

    public AuthUserPrincipal parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        Long uid = claims.get("uid", Long.class);
        String username = claims.getSubject();
        String roleStr = claims.get("role", String.class);
        String displayName = claims.get("name", String.class);
        String tz = claims.get("tz", String.class);

        return new AuthUserPrincipal(
                uid,
                username,
                displayName == null ? username : displayName,
                UserRole.valueOf(roleStr),
                tz == null ? "Asia/Kolkata" : tz
        );
    }

    public long getExpirationSeconds() {
        return expirationMinutes * 60;
    }
}
