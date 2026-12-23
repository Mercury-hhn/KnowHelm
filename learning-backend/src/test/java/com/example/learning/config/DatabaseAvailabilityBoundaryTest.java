package com.example.learning.config;

import com.example.learning.common.exception.DatabaseAvailability;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.modules.admin.service.AdminSettingsService;
import jakarta.servlet.FilterChain;
import org.apache.ibatis.exceptions.PersistenceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.MyBatisSystemException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Unit/MockMvc error-dispatch boundaries; real outage proof lives in the owned runtime probe. */
class DatabaseAvailabilityBoundaryTest {
    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void nestedConnectionErrorsAreUnavailableButIntegrityAndUnknownErrorsAreNot() {
        assertThat(DatabaseAvailability.isConnectionUnavailable(outage())).isTrue();
        for (String state : List.of("08006", "57P01", "57P02", "57P03")) {
            assertThat(DatabaseAvailability.isConnectionUnavailable(new PersistenceException(new SQLException("synthetic", state))))
                .isTrue();
        }
        assertThat(DatabaseAvailability.isConnectionUnavailable(new DuplicateKeyException("synthetic", new SQLException("duplicate", "23505"))))
            .isFalse();
        assertThat(DatabaseAvailability.isConnectionUnavailable(new SQLException("syntax", "42601"))).isFalse();
        assertThat(DatabaseAvailability.isConnectionUnavailable(new IllegalStateException("unexpected"))).isFalse();
    }

    @Test
    void maintenanceReadFailureStopsChainWithoutErrorDispatchAndRecovers() throws Exception {
        AdminSettingsService settings = mock(AdminSettingsService.class);
        when(settings.isMaintenanceMode()).thenThrow(outage()).thenReturn(false);
        MaintenanceModeFilter filter = new MaintenanceModeFilter(settings);
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse failed = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("POST", "/api/calendar/events"), failed, chain);

        assertThat(failed.getStatus()).isEqualTo(503);
        assertThat(failed.getContentType()).startsWith("application/json");
        assertThat(failed.getContentAsString()).contains("\"code\":503");
        assertThat(failed.getErrorMessage()).isNull();
        verifyNoInteractions(chain);

        MockHttpServletRequest retry = new MockHttpServletRequest("GET", "/api/calendar/events");
        MockHttpServletResponse recovered = new MockHttpServletResponse();
        filter.doFilter(retry, recovered, chain);
        verify(chain).doFilter(retry, recovered);
    }

    @Test
    void authAndHealthExemptionsDoNotQuerySettings() throws Exception {
        AdminSettingsService settings = mock(AdminSettingsService.class);
        MaintenanceModeFilter filter = new MaintenanceModeFilter(settings);
        FilterChain chain = mock(FilterChain.class);
        for (String path : List.of("/api/auth/password/login", "/actuator/health")) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, chain);
            verify(chain).doFilter(request, response);
        }
        verifyNoInteractions(settings);
    }

    @Test
    void maintenancePolicyAndUnknownFailuresKeepTheirExistingBehavior() throws Exception {
        AdminSettingsService settings = mock(AdminSettingsService.class);
        when(settings.isMaintenanceMode()).thenReturn(true);
        MaintenanceModeFilter filter = new MaintenanceModeFilter(settings);
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse student = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/calendar/events"), student, chain);
        assertThat(student.getStatus()).isEqualTo(503);
        verifyNoInteractions(chain);

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("synthetic", null,
            List.of(new SimpleGrantedAuthority("ADMIN"))));
        MockHttpServletRequest admin = new MockHttpServletRequest("GET", "/api/admin/settings");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(admin, response, chain);
        verify(chain).doFilter(admin, response);
        when(settings.isMaintenanceMode()).thenThrow(new IllegalStateException("synthetic bug"));
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/api/admin/settings"), new MockHttpServletResponse(), chain))
            .isInstanceOf(IllegalStateException.class).hasMessage("synthetic bug");
    }

    @Test
    void mvcConnectionFailureReturns503AndDoesNotExposeDatabaseDetails() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new FailingController(outage()))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/synthetic-db-failure"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value(503))
            .andExpect(jsonPath("$.data").doesNotExist())
            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("internal connection details"))));
    }

    @Test
    void mvcIntegrityErrorIsNotMisreportedAsConnectionOutage() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new FailingController(new DuplicateKeyException("synthetic duplicate")))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/synthetic-db-failure"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500));
    }

    private static RuntimeException outage() {
        return new MyBatisSystemException(new PersistenceException(new CannotGetJdbcConnectionException(
            "internal connection details", new SQLTransientConnectionException("synthetic pool unavailable"))));
    }

    @RestController
    static class FailingController {
        private final RuntimeException failure;

        FailingController(RuntimeException failure) {
            this.failure = failure;
        }

        @GetMapping("/synthetic-db-failure")
        void fail() {
            throw failure;
        }
    }
}
