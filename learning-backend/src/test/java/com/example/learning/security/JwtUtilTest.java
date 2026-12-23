package com.example.learning.security;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {

    @Test
    void acceptsSecureBase64Secret() {
        String secret = Base64.getEncoder().encodeToString("12345678901234567890123456789012".getBytes());
        JwtUtil jwtUtil = new JwtUtil(secret, 60);

        String token = jwtUtil.generateToken("user-1", Map.of("role", "STUDENT"));
        Claims claims = jwtUtil.parseToken(token);

        assertThat(claims.getSubject()).isEqualTo("user-1");
        assertThat(claims.get("role", String.class)).isEqualTo("STUDENT");
    }

    @Test
    void acceptsSecurePlainTextSecret() {
        JwtUtil jwtUtil = new JwtUtil("plain-text-secret-with-at-least-32-bytes!!", 60);

        String token = jwtUtil.generateToken("user-2", Map.of("role", "TEACHER"));
        Claims claims = jwtUtil.parseToken(token);

        assertThat(claims.getSubject()).isEqualTo("user-2");
        assertThat(claims.get("role", String.class)).isEqualTo("TEACHER");
    }

    @Test
    void rejectsWeakSecretWithClearMessage() {
        assertThatThrownBy(() -> new JwtUtil("your_jwt_secret_base64_encoded", 60))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Configured jwt.secret is too weak")
            .hasMessageContaining("Current raw length=30");
    }
}
