package com.example.learning.auth;

import com.example.learning.audit.AuditService;
import com.example.learning.auth.controller.AuthController;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.security.LoginRateLimiter;
import com.example.learning.security.TokenService;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Standalone controller tests; no live HTTP, Redis or database. */
class AuthRevocationBoundaryTest {
    private final TokenService tokens = mock(TokenService.class);
    private final UserService users = mock(UserService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AuthController(
        mock(OtpService.class), users, tokens, mock(PasswordEncoder.class), mock(LoginRateLimiter.class),
        mock(AdminUserStatusService.class), mock(AuditService.class)))
        .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void accessLogoutReportsRevocationFailureInsteadOfSuccess() throws Exception {
        doThrow(new BizException(503, "revocation unavailable")).when(tokens).blacklist("access");
        mvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer access"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(503));
        verify(tokens).blacklist("access");
        verify(tokens, never()).generateTokenPair(any());
    }

    @Test
    void refreshOnlyLogoutReportsRevocationFailureInsteadOfSuccess() throws Exception {
        doThrow(new BizException(503, "revocation unavailable")).when(tokens).blacklist("refresh");
        mvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"refresh\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(503));
        verify(tokens).blacklist("refresh");
        verify(tokens, never()).generateTokenPair(any());
    }

    @Test
    void refreshRevocationFailureAfterAccessRevocationStillCannotReportSuccess() throws Exception {
        doThrow(new BizException(503, "revocation unavailable")).when(tokens).blacklist("refresh");
        mvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer access")
                .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"refresh\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(503));
        verify(tokens).blacklist("access");
        verify(tokens).blacklist("refresh");
    }

    @Test
    void invalidAndExpiredTokenLogoutRemainIdempotent() throws Exception {
        doThrow(new MalformedJwtException("invalid")).when(tokens).blacklist("invalid");
        doThrow(new ExpiredJwtException(null, null, "expired")).when(tokens).blacklist("expired");
        doThrow(new IllegalArgumentException("empty")).when(tokens).blacklist("");
        for (String token : new String[]{"invalid", "expired", ""}) {
            mvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        }
        mvc.perform(post("/api/auth/logout"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void roleSelectionStopsBeforeRoleMutationAndTokenMintWhenRevocationFails() throws Exception {
        doThrow(new BizException(503, "revocation unavailable")).when(tokens).blacklist("access");
        mvc.perform(post("/api/auth/role").header(HttpHeaders.AUTHORIZATION, "Bearer access")
                .principal(new UsernamePasswordAuthenticationToken(
                    org.springframework.security.core.userdetails.User.withUsername("1")
                        .password("").authorities("PENDING").build(), null))
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"STUDENT\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(503));
        verifyNoInteractions(users);
        verify(tokens, never()).generateTokenPair(any());
    }
}
