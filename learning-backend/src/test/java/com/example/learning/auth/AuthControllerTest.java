package com.example.learning.auth;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.auth.otp.OtpStore;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for authentication endpoints.
 */
public class AuthControllerTest extends AbstractIntegrationTest {

    @Autowired
    private OtpStore otpStore;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void sendOtp() throws Exception {
        String payload = "{\"channel\":\"email\",\"receiver\":\"test@example.com\"}";
        mockMvc.perform(post("/api/auth/otp/send").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk());
    }

    @Test
    void loginReturnsPendingRoleThenSelectsRole() throws Exception {
        String receiver = "new-user-" + System.currentTimeMillis() + "@example.com";
        otpStore.save("email", receiver, "123456", Duration.ofMinutes(10));
        String payload = "{\"channel\":\"email\",\"receiver\":\"%s\",\"code\":\"123456\"}".formatted(receiver);
        MvcResult result = mockMvc.perform(post("/api/auth/otp/login").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
            .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
            .andExpect(jsonPath("$.data.role").value("PENDING"))
            .andExpect(jsonPath("$.data.rolePending").value(true))
            .andReturn();

        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        String accessToken = node.path("accessToken").asText();
        String refreshToken = node.path("refreshToken").asText();
        assertThat(accessToken).isNotBlank();
        assertThat(refreshToken).isNotBlank();
        assertThat(node.path("expiresAt").asLong()).isGreaterThan(Instant.now().toEpochMilli());
        assertThat(node.path("refreshExpiresAt").asLong()).isGreaterThan(node.path("expiresAt").asLong());

        mockMvc.perform(post("/api/auth/role")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"STUDENT\"}")
                .header("Authorization", "Bearer " + accessToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.role").value("STUDENT"));

        String refreshPayload = objectMapper.writeValueAsString(new com.example.learning.auth.dto.TokenRefreshRequest(refreshToken));
        MvcResult refreshResult = mockMvc.perform(post("/api/auth/token/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(refreshPayload))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode refreshedNode = objectMapper.readTree(refreshResult.getResponse().getContentAsString()).path("data");
        assertThat(refreshedNode.path("accessToken").asText()).isNotEqualTo(accessToken);
    }

    @Test
    void passwordLoginSucceedsForAdmin() throws Exception {
        String username = "admin_test_" + System.currentTimeMillis();
        String password = "Admin#12345";
        User user = new User();
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setRole("ADMIN");
        user.setNickname("集成测试管理员");
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);
        try {
            String payload = "{\"account\":\"" + username + "\",\"password\":\"" + password + "\"}";
            mockMvc.perform(post("/api/auth/password/login").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.data.role").value("ADMIN"))
                .andExpect(jsonPath("$.data.rolePending").value(false));
        } finally {
            userMapper.deleteById(user.getId());
        }
    }

    @Test
    void updateProfileChangesNickname() throws Exception {
        String receiver = "profile-" + System.currentTimeMillis() + "@example.com";
        otpStore.save("email", receiver, "654321", Duration.ofMinutes(10));
        String loginPayload = "{\"channel\":\"email\",\"receiver\":\"%s\",\"code\":\"654321\"}".formatted(receiver);
        MvcResult result = mockMvc.perform(post("/api/auth/otp/login").contentType(MediaType.APPLICATION_JSON).content(loginPayload))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        String accessToken = node.path("accessToken").asText();
        String updatedAccessToken = accessToken;
        if ("PENDING".equalsIgnoreCase(node.path("role").asText())) {
            MvcResult roleResult = mockMvc.perform(post("/api/auth/role")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"role\":\"STUDENT\"}")
                    .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andReturn();
            JsonNode roleNode = objectMapper.readTree(roleResult.getResponse().getContentAsString()).path("data");
            updatedAccessToken = roleNode.path("accessToken").asText(accessToken);
        }

        mockMvc.perform(put("/api/auth/profile")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"昵称测试\"}")
                .header("Authorization", "Bearer " + updatedAccessToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nickname").value("昵称测试"));
    }

    @Test
    void logoutRevokesAccessToken() throws Exception {
        String receiver = "logout-" + System.currentTimeMillis() + "@example.com";
        otpStore.save("email", receiver, "111222", Duration.ofMinutes(10));
        String loginPayload = "{\"channel\":\"email\",\"receiver\":\"%s\",\"code\":\"111222\"}".formatted(receiver);
        MvcResult result = mockMvc.perform(post("/api/auth/otp/login").contentType(MediaType.APPLICATION_JSON).content(loginPayload))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        String accessToken = node.path("accessToken").asText();
        String refreshToken = node.path("refreshToken").asText();

        mockMvc.perform(post("/api/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new com.example.learning.auth.dto.LogoutRequest(refreshToken)))
                .header("Authorization", "Bearer " + accessToken))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/profile").header("Authorization", "Bearer " + accessToken))
            .andExpect(status().isUnauthorized());
    }
}

