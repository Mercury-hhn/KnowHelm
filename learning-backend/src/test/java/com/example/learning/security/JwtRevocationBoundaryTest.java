package com.example.learning.security;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Direct servlet boundary tests with mocked token store; no runtime outage simulation. */
class JwtRevocationBoundaryTest {
    private final TokenService tokens = mock(TokenService.class);
    private final AdminUserStatusService status = mock(AdminUserStatusService.class);
    private final FilterChain chain = mock(FilterChain.class);
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(mock(JwtUtil.class), tokens, status);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletResponse request() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer access");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    @Test
    void validationStoreFailureReturnsReal503AndStopsDownstream() throws Exception {
        when(tokens.parseAndValidate("access", TokenType.ACCESS)).thenThrow(new BizException(503, "unavailable"));
        assertThat(request().getStatus()).isEqualTo(503);
        assertThat(request().getErrorMessage()).isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verifyNoInteractions(chain, status);
    }

    @Test
    void laterBlacklistReadFailureAlsoReturnsReal503WithoutContinuing() throws Exception {
        Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("1");
        when(claims.get("role", String.class)).thenReturn("STUDENT");
        when(tokens.parseAndValidate("access", TokenType.ACCESS)).thenReturn(claims);
        when(status.isEnabled(1L)).thenReturn(true);
        when(tokens.isBlacklisted("access")).thenThrow(new BizException(503, "unavailable"));
        MockHttpServletResponse response = request();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getErrorMessage()).isNull();
        assertThat(response.getContentAsString()).contains("\"code\":503");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verifyNoInteractions(chain);
    }

    @Test
    void revokedOrInvalidTokenStillReturns401AndStopsDownstream() throws Exception {
        for (String message : new String[]{"令牌已被吊销", "令牌已过期，请重新登录"}) {
            doThrow(new BizException(401, message)).when(tokens).parseAndValidate("access", TokenType.ACCESS);
            assertThat(request().getStatus()).isEqualTo(401);
        }
        verifyNoInteractions(chain, status);
    }
}
