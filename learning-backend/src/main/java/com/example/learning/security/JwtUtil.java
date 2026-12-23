package com.example.learning.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * JWT 工具：统一生成/解析 Token，并对密钥进行封装。
 */
@Component
public class JwtUtil {

    private static final int MIN_HMAC_KEY_BYTES = 32;

    private static final Pattern BASE64_PATTERN = Pattern.compile("^[A-Za-z0-9+/]+={0,2}$");

    /**
     * 默认访问令牌的过期时间。
     */
    private final long defaultExpireMinutes;

    private final Key key;

    public JwtUtil(@Value("${jwt.secret}") String secret,
                   @Value("${jwt.expireMinutes}") long expireMinutes) {
        this.key = Keys.hmacShaKeyFor(resolveKeyBytes(secret));
        this.defaultExpireMinutes = expireMinutes;
    }

    /**
     * 生成使用默认过期时间的 JWT。
     */
    public String generateToken(String subject, Map<String, Object> claims) {
        return generateToken(subject, claims, Duration.ofMinutes(defaultExpireMinutes));
    }

    /**
     * 生成指定过期时间的 JWT。
     */
    public String generateToken(String subject, Map<String, Object> claims, long expireMinutes) {
        return generateToken(subject, claims, Duration.ofMinutes(expireMinutes));
    }

    public String generateToken(String subject, Map<String, Object> claims, Duration ttl) {
        Instant now = Instant.now();
        return Jwts.builder()
            .setSubject(subject)
            .setIssuedAt(Date.from(now))
            .setExpiration(Date.from(now.plus(ttl)))
            .addClaims(claims)
            .signWith(key, SignatureAlgorithm.HS256)
            .compact();
    }

    public Claims parseToken(String token) {
        return Jwts.parserBuilder()
            .setSigningKey(key)
            .build()
            .parseClaimsJws(token)
            .getBody();
    }

    public Duration getTimeToExpire(Claims claims) {
        Instant expiration = claims.getExpiration().toInstant();
        Instant now = Instant.now();
        if (expiration.isBefore(now)) {
            return Duration.ZERO;
        }
        return Duration.between(now, expiration);
    }

    private byte[] resolveKeyBytes(String secret) {
        String normalizedSecret = normalizeSecret(secret);
        byte[] decodedBytes = tryDecodeBase64(normalizedSecret);
        if (decodedBytes != null && decodedBytes.length >= MIN_HMAC_KEY_BYTES) {
            return decodedBytes;
        }

        byte[] rawBytes = normalizedSecret.getBytes(StandardCharsets.UTF_8);
        if (rawBytes.length >= MIN_HMAC_KEY_BYTES) {
            return rawBytes;
        }

        if (decodedBytes != null) {
            throw new IllegalArgumentException(
                "Configured jwt.secret is too weak: provide at least 32 raw bytes or a Base64 value "
                    + "that decodes to at least 32 bytes. Current raw length="
                    + rawBytes.length
                    + ", decoded length="
                    + decodedBytes.length
                    + "."
            );
        }

        throw new IllegalArgumentException(
            "Configured jwt.secret is too weak: provide at least 32 raw bytes or a Base64 value "
                + "that decodes to at least 32 bytes. Current raw length="
                + rawBytes.length
                + "."
        );
    }

    private String normalizeSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("Configured jwt.secret must not be blank");
        }
        return secret.trim();
    }

    private byte[] tryDecodeBase64(String secret) {
        if (secret.length() % 4 != 0 || !BASE64_PATTERN.matcher(secret).matches()) {
            return null;
        }

        try {
            byte[] decoded = Decoders.BASE64.decode(secret);
            String canonical = Base64.getEncoder().encodeToString(decoded);
            if (!canonical.equals(secret)) {
                return null;
            }
            return decoded;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
