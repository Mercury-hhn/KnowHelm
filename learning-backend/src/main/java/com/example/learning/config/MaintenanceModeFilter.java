package com.example.learning.config;

import com.example.learning.common.exception.DatabaseAvailability;
import com.example.learning.modules.admin.service.AdminSettingsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class MaintenanceModeFilter extends OncePerRequestFilter {
    private final AdminSettingsService settingsService;

    public MaintenanceModeFilter(AdminSettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (isExempt(request)) {
            filterChain.doFilter(request, response);
            return;
        }
        boolean maintenanceMode;
        try {
            maintenanceMode = settingsService.isMaintenanceMode();
        } catch (RuntimeException ex) {
            if (!DatabaseAvailability.isConnectionUnavailable(ex)) {
                throw ex;
            }
            // Do not dispatch to /error: an unavailable settings store is not
            // an authentication failure and must not let the business handler run.
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":503,\"msg\":\"服务暂不可用，请稍后重试\"}");
            return;
        }
        if (!maintenanceMode || isAdmin()) {
            filterChain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":503,\"msg\":\"系统维护中，请稍后再试\"}");
    }

    private boolean isExempt(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator/") || path.startsWith("/api/auth/") || path.startsWith("/swagger-ui/")
            || path.startsWith("/v3/api-docs") || path.equals("/error") || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    private boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
    }
}
