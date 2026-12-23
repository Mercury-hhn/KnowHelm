package com.example.learning.security;

import com.example.learning.common.exception.BizException;
import com.example.learning.config.RedisCacheConfig;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Real random-port HTTP boundary for an authentication-store outage.
 * TokenService is mocked here to isolate the servlet ERROR-dispatch contract;
 * owned Redis outage behavior is covered by the runtime probe.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.main.allow-bean-definition-overriding=false", "server.address=127.0.0.1"})
@ActiveProfiles("test")
@Import(JwtAuthenticationFailureHttpIntegrationTest.ProductionCacheConfiguration.class)
class JwtAuthenticationFailureHttpIntegrationTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class ProductionCacheConfiguration {
        @Bean
        CacheManager redisCacheManager(RedisConnectionFactory factory) {
            return new RedisCacheConfig().redisCacheManager(factory);
        }
    }

    @LocalServerPort
    private int port;

    @MockBean
    private TokenService tokenService;

    @MockBean
    private ChatModel chatModel;

    private final HttpClient client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();

    @Test
    void redisStoreFailureRemains503AtRealHttpBoundary() throws Exception {
        when(tokenService.parseAndValidate("synthetic-outage", TokenType.ACCESS))
            .thenThrow(new BizException(503, "unavailable"));

        HttpResponse<String> response = request("synthetic-outage");

        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE))
            .hasValueSatisfying(value -> assertThat(value).startsWith("application/json"));
        assertThat(response.body()).contains("\"code\":503");
        assertThat(response.body()).doesNotContain("Access Denied");
    }

    @Test
    void invalidTokenKeepsExistingUnauthorizedErrorDispatchContract() throws Exception {
        when(tokenService.parseAndValidate("synthetic-invalid", TokenType.ACCESS))
            .thenThrow(new BizException(401, "invalid"));

        HttpResponse<String> response = request("synthetic-invalid");

        // Existing servlet ERROR dispatch is intentionally retained for 401;
        // this test prevents the outage fix from changing that contract.
        assertThat(response.statusCode()).isEqualTo(403);
    }

    private HttpResponse<String> request(String token) throws Exception {
        return client.send(HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/dashboard/overview"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
    }
}
