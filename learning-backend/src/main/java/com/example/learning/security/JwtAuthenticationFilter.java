package com.example.learning.security;
import lombok.Data;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminUserStatusService;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * JWT 认证过滤器：从请求头读取 Token 并构建安全上下文。
 */
@Slf4j
@Data
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final TokenService tokenService;
    private final AdminUserStatusService adminUserStatusService;

    public JwtAuthenticationFilter(JwtUtil jwtUtil,
                                   TokenService tokenService,
                                   AdminUserStatusService adminUserStatusService) {
        this.jwtUtil = jwtUtil;
        this.tokenService = tokenService;
        this.adminUserStatusService = adminUserStatusService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            try {
                Claims claims = tokenService.parseAndValidate(token, TokenType.ACCESS);
                String userId = claims.getSubject();
                String role = claims.get("role", String.class);
                if (!adminUserStatusService.isEnabled(Long.valueOf(userId))) {
                    deny(response, "Account disabled");
                    return;
                }
                if (tokenService.isBlacklisted(token)) {
                    deny(response, "Token revoked");
                    return;
                }
                List<SimpleGrantedAuthority> authorities = role == null
                    ? List.of()
                    : List.of(new SimpleGrantedAuthority(role));
                UserDetails userDetails = User.withUsername(userId)
                    .password("")
                    .authorities(authorities)
                    .build();
                UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (BizException ex) {
                if (ex.getCode() == 503) {
                    SecurityContextHolder.clearContext();
                    writeServiceUnavailable(response);
                    return;
                }
                String message = ex.getMessage();
                if (isRevokedTokenMessage(message)) {
                    log.debug("JWT validation failed: {}", message);
                } else {
                    log.warn("JWT validation failed: {}", message);
                }
                deny(response, ex.getMessage());
                return;
            } catch (Exception ex) {
                log.warn("JWT parse error", ex);
                deny(response, "Invalid token");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private void deny(HttpServletResponse response, String message) throws IOException {
        if (!response.isCommitted()) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, message);
        }
    }

    /**
     * Keep an authentication-store outage on the response that is already being
     * processed.  sendError would trigger the container's ERROR dispatch to
     * /error, where the normal authenticated-request rule can replace 503 with
     * the application's final 403 response.
     */
    private void writeServiceUnavailable(HttpServletResponse response) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":503,\"msg\":\"Authentication service temporarily unavailable\"}");
    }

    private boolean isRevokedTokenMessage(String message) {
        if (!StringUtils.hasText(message)) {
            return false;
        }
        String normalized = message.toLowerCase();
        return normalized.contains("吊销")
            || normalized.contains("revoked")
            || normalized.contains("已注销")
            || normalized.contains("被注销");
    }
}



