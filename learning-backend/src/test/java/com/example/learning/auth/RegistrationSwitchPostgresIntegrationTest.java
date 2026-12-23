package com.example.learning.auth;

import com.example.learning.auth.otp.InMemoryOtpStore;
import com.example.learning.auth.otp.MockOtpSender;
import com.example.learning.auth.otp.OtpSender;
import com.example.learning.auth.otp.OtpStore;
import com.example.learning.config.RedisCacheConfig;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP/PostgreSQL consumption; test-profile store/delivery, no SMTP or RedisOtpStore claim. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.main.allow-bean-definition-overriding=false", "server.address=127.0.0.1"})
@ActiveProfiles("test")
@Import(RegistrationSwitchPostgresIntegrationTest.ProductionCacheConfiguration.class)
class RegistrationSwitchPostgresIntegrationTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class ProductionCacheConfiguration {
        @Bean CacheManager redisCacheManager(RedisConnectionFactory factory) {
            return new RedisCacheConfig().redisCacheManager(factory);
        }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;
    @Autowired TokenService tokens;
    @Autowired OtpStore otpStore;
    @Autowired List<OtpSender> senders;
    // Unrelated AI dependency, matching the existing RANDOM_PORT integration fixture.
    @MockBean ChatModel chatModel;
    @LocalServerPort int port;
    @Value("${otp.ipRateLimitSeconds:0}") int ipRateLimitSeconds;
    private Instant lastIssuedAt;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Test
    void realOtpConsumptionHonorsLiveRegistrationSettingsAndAccountStatus() throws Exception {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("learning_core_20261030");
        assertThat(jdbc.queryForObject("SELECT inet_server_port()", Integer.class)).isEqualTo(55438);
        assertThat(otpStore).isInstanceOf(InMemoryOtpStore.class);
        assertThat(senders).hasSize(1).allMatch(sender -> sender instanceof MockOtpSender);
        String key = "be06_otp_" + UUID.randomUUID().toString().replace("-", "");
        String fresh = key + "_new@example.invalid";
        String blocked = key + "_blocked@example.invalid";
        String existing = key + "_existing@example.invalid";
        String disabled = key + "_disabled@example.invalid";
        List<Map<String, Object>> original = settingsRows();
        try {
            long adminId = fixtureUser(key + "_admin", "ADMIN", key + "_admin@example.invalid");
            long studentId = fixtureUser(key + "_student", "STUDENT", key + "_student@example.invalid");
            long existingId = fixtureUser(key + "_existing", "STUDENT", existing);
            long disabledId = fixtureUser(key + "_disabled", "STUDENT", disabled);
            String admin = token(adminId, "ADMIN");
            String student = token(studentId, "STUDENT");

            assertCode(request("GET", "/api/admin/settings", admin, null), 0);
            setRegistration(admin, true);
            List<Map<String, Object>> enabledSettings = settingsRows();
            assertCode(request("GET", "/api/admin/settings", student, null, 403), 403);
            assertCode(request("PUT", "/api/admin/settings", student, Map.of("allowRegistration", false), 403), 403);
            assertThat(settingsRows()).isEqualTo(enabledSettings);

            assertThat(count(fresh)).isZero();
            String firstCode = issue(fresh);
            JsonNode registered = login(fresh, firstCode);
            assertCode(registered, 0);
            // Current authoritative UserService policy is PENDING until onboarding.
            assertThat(registered.path("data").path("role").asText()).isEqualTo("PENDING");
            assertThat(registered.path("data").path("rolePending").asBoolean()).isTrue();
            assertThat(registered.path("data").path("accessToken").isTextual()).isTrue();
            assertThat(count(fresh)).isEqualTo(1);
            Map<String, Object> saved = jdbc.queryForMap("SELECT id, email, role FROM users WHERE email=?", fresh);
            assertThat(saved.get("email")).isEqualTo(fresh);
            assertThat(saved.get("role")).isEqualTo("PENDING");
            assertThat(otpStore.get("email", fresh).isEmpty()).isTrue();
            assertCode(login(fresh, firstCode), 400);
            assertThat(count(fresh)).isEqualTo(1);

            setRegistration(admin, false);
            assertThat(count(blocked)).isZero();
            String blockedCode = issue(blocked); // Delivery issuance remains permitted by the actual contract.
            JsonNode refused = login(blocked, blockedCode);
            assertCode(refused, 403);
            assertThat(refused.path("data").isNull()).isTrue();
            assertThat(count(blocked)).isZero();
            assertThat(otpStore.get("email", blocked).isEmpty()).isTrue();
            assertCode(login(blocked, blockedCode), 400);
            assertThat(count(blocked)).isZero();

            JsonNode existingLogin = login(existing, issue(existing));
            assertCode(existingLogin, 0);
            assertThat(existingLogin.path("data").path("role").asText()).isEqualTo("STUDENT");
            assertThat(count(existing)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT id FROM users WHERE email=?", Long.class, existing)).isEqualTo(existingId);

            assertCode(request("PUT", "/api/admin/users/" + disabledId + "/status", admin,
                Map.of("enabled", false)), 0);
            assertThat(jdbc.queryForObject("SELECT enabled FROM admin_user_status WHERE user_id=?", Boolean.class, disabledId)).isFalse();
            JsonNode disabledLogin = login(disabled, issue(disabled));
            assertCode(disabledLogin, 403);
            assertThat(disabledLogin.path("data").isNull()).isTrue();
            assertThat(count(disabled)).isEqualTo(1);
            assertThat(otpStore.get("email", disabled).isEmpty()).isTrue();
        } finally {
            // Restore exact prior settings even when an HTTP assertion fails; no prefix cleanup.
            try {
                restoreSettings(original);
                assertThat(settingsRows()).isEqualTo(original);
            } finally {
                for (String email : List.of(fresh, blocked, existing, disabled,
                    key + "_admin@example.invalid", key + "_student@example.invalid")) {
                    jdbc.update("DELETE FROM admin_user_status WHERE user_id IN (SELECT id FROM users WHERE email=?)", email);
                    jdbc.update("DELETE FROM users WHERE email=?", email);
                    assertThat(count(email)).isZero();
                }
            }
        }
    }

    private List<Map<String, Object>> settingsRows() {
        return jdbc.queryForList("SELECT * FROM admin_settings WHERE id=1");
    }

    private void restoreSettings(List<Map<String, Object>> original) {
        if (original.isEmpty()) {
            jdbc.update("DELETE FROM admin_settings WHERE id=1");
        } else {
            Map<String, Object> row = original.get(0);
            jdbc.update("""
                UPDATE admin_settings SET platform_name=?, description=?, contact_email=?,
                    allow_registration=?, enable_ai=?, maintenance_mode=?, updated_at=?, updated_by=? WHERE id=1
                """, row.get("platform_name"), row.get("description"), row.get("contact_email"),
                row.get("allow_registration"), row.get("enable_ai"), row.get("maintenance_mode"),
                row.get("updated_at"), row.get("updated_by"));
        }
    }

    private void setRegistration(String admin, boolean enabled) throws Exception {
        assertCode(request("PUT", "/api/admin/settings", admin, Map.of("allowRegistration", enabled)), 0);
        assertThat(jdbc.queryForObject("SELECT allow_registration FROM admin_settings WHERE id=1", Boolean.class)).isEqualTo(enabled);
        JsonNode read = request("GET", "/api/admin/settings", admin, null);
        assertCode(read, 0);
        assertThat(read.path("data").path("allowRegistration").asBoolean()).isEqualTo(enabled);
    }

    private String issue(String email) throws Exception {
        // Respect the real shared-IP issuance cooldown instead of disabling its policy.
        if (lastIssuedAt != null && ipRateLimitSeconds > 0) {
            // InMemoryOtpStore measures its cooldown with Instant, not the monotonic clock.
            Instant readyAt = lastIssuedAt.plusSeconds(ipRateLimitSeconds + 1L);
            while (Instant.now().isBefore(readyAt)) {
                Thread.sleep(Math.min(1000, Math.max(1, Duration.between(Instant.now(), readyAt).toMillis())));
            }
        }
        assertCode(request("POST", "/api/auth/otp/send", null, Map.of("channel", "email", "receiver", email)), 0);
        lastIssuedAt = Instant.now();
        // Never assert/print the optional's value: OTP stays only in this test process.
        return otpStore.get("email", email).orElseThrow(() -> new AssertionError("OTP was not issued"));
    }

    private JsonNode login(String email, String code) throws Exception {
        return request("POST", "/api/auth/otp/login", null, Map.of("channel", "email", "receiver", email, "code", code));
    }

    private JsonNode request(String method, String path, String bearer, Object body) throws Exception {
        return request(method, path, bearer, body, 200);
    }

    private JsonNode request(String method, String path, String bearer, Object body, int expectedHttp) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json");
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(expectedHttp);
        return mapper.readTree(response.body());
    }

    private void assertCode(JsonNode response, int expected) {
        // Do not include the whole response, which may contain issued access/refresh tokens.
        assertThat(response.path("code").asInt(-1)).isEqualTo(expected);
    }

    private long count(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM users WHERE email=?", Long.class, email);
    }

    private long fixtureUser(String username, String role, String email) {
        return jdbc.queryForObject("INSERT INTO users(username,email,role) VALUES(?,?,?) RETURNING id", Long.class, username, email, role);
    }

    private String token(long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        return tokens.generateTokenPair(user).accessToken();
    }
}
